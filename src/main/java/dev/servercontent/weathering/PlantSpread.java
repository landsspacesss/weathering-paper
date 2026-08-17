package dev.servercontent.weathering;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Biome;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** 植物扩散（对应原版 EcosystemEngine.applyVegetation）。按区块扩散本土植物、密度上限、荣枯替换。 */
public final class PlantSpread {

	private static final Set<Biome> SNOWY_BIOMES = Set.of(
		Biome.SNOWY_PLAINS, Biome.SNOWY_TAIGA, Biome.SNOWY_SLOPES, Biome.SNOWY_BEACH,
		Biome.ICE_SPIKES, Biome.FROZEN_PEAKS, Biome.GROVE,
		Biome.FROZEN_RIVER, Biome.FROZEN_OCEAN);

	private static final Set<Material> DOUBLE_PLANTS = Set.of(
		Material.SUNFLOWER, Material.LILAC, Material.ROSE_BUSH, Material.PEONY,
		Material.TALL_GRASS, Material.LARGE_FERN);

	/** 生长点可达性洪泛半径（密封房子内不长；与密闭空间 floodRadius 同量级）。 */
	private static final int REACH_RADIUS = 5;

	private PlantSpread() {
	}

	/** 一次扩散的结果：放置数、密度现状、密度目标（供腐化判断过密）。 */
	public record PlantResult(int changes, int existing, int densityTarget) {
	}

	/** 一个区块的一次植物扩散 pass。targetPattern 来自生态状态，archetype 供密度/本土/scale。 */
	public static PlantResult spread(World world, Chunk chunk, double transitionProgress, List<String> targetPattern,
	                                 Archetype archetype, double protectionHeat, Random rng, int maxBlocks) {
		List<String> pattern = targetPattern;
		if (pattern.isEmpty()) {
			return new PlantResult(0, 0, 0);
		}
		int used = 0;
		List<Material> targets = resolveTargets(world, chunk, pattern);
		if (!targets.isEmpty() && !archetype.nativePlants().isEmpty()) {
			targets.removeIf(m -> {
				String cat = PlantCategories.plantCategory(m);
				return PlantCategories.isSurfaceCategory(cat) && !archetype.nativePlants().contains(cat);
			});
		}
		if (targets.isEmpty()) {
			return new PlantResult(0, 0, 0); // 本地无本土种子
		}
		int existing = countFlora(world, chunk, pattern);
		double snowiness = snowinessScale(world, chunk, 1);
		double growthScale = archetype.scale().getOrDefault("growth", 1.0)
			* archetype.scale().getOrDefault("flora", 1.0);
		int densityTarget = (int) (transitionProgress * archetype.targetDensity() * 64.0 * snowiness * growthScale);
		int cx = chunk.getX() * 16;
		int cz = chunk.getZ() * 16;
		boolean overBudget = existing >= densityTarget;
		// 玩家活动值越高，植物扩散越少（活动区安全）
		// 玩家活动值越高，植物扩散越少（活动区安全）；满保护热量时不生长（玩家空地不长满草）
		int attempts = (int) Math.round(8 * (1.0 - Math.min(1.0, Math.max(0.0, protectionHeat))));
		for (int attempt = 0; attempt < attempts && used < maxBlocks; attempt++) {
			int x = cx + rng.nextInt(16);
			int z = cz + rng.nextInt(16);
			Location spot = overBudget ? findExistingFlora(world, x, z, pattern) : findGrowthSpot(world, x, z);
			if (spot == null) {
				continue;
			}
			// 密封房子内不长（可达性）：新增生长须上方直达天空（快路径）或洪泛逃出包围盒。
			// 替换/腐化（overBudget）不检查，允许移除密封区历史残留。
			if (!overBudget && !FloodReachability.isReachable(world, spot, REACH_RADIUS)) {
				continue;
			}
			boolean spotHasFlora = overBudget;
			PlantLogic.GrowthMode mode = PlantLogic.decideGrowth(existing, densityTarget, spotHasFlora);
			if (mode == PlantLogic.GrowthMode.SKIP) {
				continue;
			}
			Material target = PlantLogic.pickTarget(targets, archetype.scale(), rng);
			if (placeTarget(world, spot, target)) {
				if (mode == PlantLogic.GrowthMode.ADD) {
					existing++;
				}
				if (existing >= densityTarget) {
					overBudget = true;
				}
				used++;
			}
		}
		return new PlantResult(used, existing, densityTarget);
	}

	/** 解析 targetPattern：类选择器检测本区块+邻区块地表已有的品种，具体 ID 直接取。 */
	static List<Material> resolveTargets(World world, Chunk chunk, List<String> pattern) {
		List<Material> result = new ArrayList<>();
		Set<Material> detected = new HashSet<>();
		for (String sel : pattern) {
			if (isSelector(sel)) {
				detected.addAll(detectLocalFlora(world, chunk, sel));
			}
		}
		result.addAll(detected);
		for (String id : pattern) {
			if (isSelector(id)) {
				continue;
			}
			// 具体 ID 也须附近区块已有种源才扩散（不凭空长）
			Material m = Material.matchMaterial(id);
			if (m != null && m != Material.AIR && hasLocalMaterial(world, chunk, m)) {
				result.add(m);
			}
		}
		return result;
	}

	private static boolean isSelector(String s) {
		return "flower".equals(s) || "tall_flower".equals(s) || "grass".equals(s) || "tall_grass".equals(s)
			|| "fern".equals(s) || "tall_fern".equals(s) || "vine".equals(s) || "cactus".equals(s);
	}

	/** 检测本区块 + 8 邻区块地表带是否有指定方块（种源扩散依据，全扩散共用）。 */
	static boolean hasLocalMaterial(World world, Chunk chunk, Material mat) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if (!world.isChunkLoaded(chunk.getX() + dx, chunk.getZ() + dz)) {
					continue;
				}
				Chunk n = world.getChunkAt(chunk.getX() + dx, chunk.getZ() + dz);
				for (int x = 0; x < 16; x++) {
					for (int z = 0; z < 16; z++) {
						int top = world.getHighestBlockYAt(n.getX() * 16 + x, n.getZ() * 16 + z);
						for (int y = top + 1; y >= top - 5 && y >= world.getMinHeight(); y--) {
							if (world.getBlockAt(n.getX() * 16 + x, y, n.getZ() * 16 + z).getType() == mat) {
								return true;
							}
						}
					}
				}
			}
		}
		return false;
	}

	/** 检测本区块 + 8 邻区块地表已有的对应品种集合。 */
	static Set<Material> detectLocalFlora(World world, Chunk chunk, String selector) {
		Set<Material> flora = new HashSet<>();
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				Chunk n = world.isChunkLoaded(chunk.getX() + dx, chunk.getZ() + dz) ? world.getChunkAt(chunk.getX() + dx, chunk.getZ() + dz) : null;
				if (n == null) {
					continue;
				}
				scanSurface(world, n, selector, flora);
			}
		}
		return flora;
	}

	private static void scanSurface(World world, Chunk chunk, String selector, Set<Material> flora) {
		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				int top = world.getHighestBlockYAt(chunk.getX() * 16 + x, chunk.getZ() * 16 + z);
				for (int y = top + 1; y >= top - 5 && y >= world.getMinHeight(); y--) {
					Material m = world.getBlockAt(chunk.getX() * 16 + x, y, chunk.getZ() * 16 + z).getType();
					if (PlantCategories.floraMatches(selector, m)) {
						flora.add(m);
					}
				}
			}
		}
	}

	/** 统计本区块地表带符合 pattern 的植物数量（密度上限）。 */
	static int countFlora(World world, Chunk chunk, List<String> pattern) {
		int count = 0;
		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				int top = world.getHighestBlockYAt(chunk.getX() * 16 + x, chunk.getZ() * 16 + z);
				for (int y = top + 1; y >= top - 5 && y >= world.getMinHeight(); y--) {
					Material m = world.getBlockAt(chunk.getX() * 16 + x, y, chunk.getZ() * 16 + z).getType();
					for (String sel : pattern) {
						if (isSelector(sel) && PlantCategories.floraMatches(sel, m)) {
							count++;
							break;
						}
					}
				}
			}
		}
		return count;
	}

	/** 区域性雪地影响：雪地占比压生长上限。 */
	static double snowinessScale(World world, Chunk chunk, int range) {
		int total = 0;
		int snowy = 0;
		for (int dx = -range; dx <= range; dx++) {
			for (int dz = -range; dz <= range; dz++) {
				if (!world.isChunkLoaded(chunk.getX() + dx, chunk.getZ() + dz)) {
					continue;
				}
				int bx = (chunk.getX() + dx) * 16 + 8;
				int bz = (chunk.getZ() + dz) * 16 + 8;
				int by = world.getHighestBlockYAt(bx, bz);
				total++;
				if (SNOWY_BIOMES.contains(world.getBiome(bx, by, bz))) {
					snowy++;
				}
			}
		}
		if (total == 0) {
			return 1.0;
		}
		return Math.max(0.0, 1.0 - (double) snowy / total);
	}

	/** 找一列的安全生长位：扫描向下找 dirt/grass 支撑，目标格空气/可替换/苔藓地毯、无流体、非雪。 */
	static Location findGrowthSpot(World world, int x, int z) {
		int top = world.getHighestBlockYAt(x, z);
		for (int y = top; y > top - 16 && y >= world.getMinHeight(); y--) {
			Block below = world.getBlockAt(x, y, z);
			if (!isDirtSupport(below.getType())) {
				continue;
			}
			Block target = world.getBlockAt(x, y + 1, z);
			Material t = target.getType();
			boolean overgrowable = (t == Material.AIR || isReplaceablePlant(t) || t == Material.MOSS_CARPET) && t != Material.SNOW;
			if (overgrowable && !target.isLiquid()) {
				return target.getLocation();
			}
			break; // 支撑但目标不安全 → 停本列
		}
		return null;
	}

	private static boolean isDirtSupport(Material m) {
		return m == Material.DIRT || m == Material.GRASS_BLOCK || m == Material.PODZOL
			|| m == Material.COARSE_DIRT || m == Material.ROOTED_DIRT || m == Material.MYCELIUM || m == Material.MUD;
	}

	/** 找到一列现有植物格（超上限替换用；跳过两格高植物）。 */
	static Location findExistingFlora(World world, int x, int z, List<String> pattern) {
		int top = world.getHighestBlockYAt(x, z);
		for (int y = top + 1; y >= top - 5 && y >= world.getMinHeight(); y--) {
			Material m = world.getBlockAt(x, y, z).getType();
			for (String sel : pattern) {
				if (isSelector(sel) && PlantCategories.floraMatches(sel, m) && !DOUBLE_PLANTS.contains(m)) {
					return world.getBlockAt(x, y, z).getLocation();
				}
			}
		}
		return null;
	}

	/** 放置目标植物：两格高植物设 BOTTOM/TOP（用 Bisected 接口），单格直接放。 */
	static boolean placeTarget(World world, Location spot, Material target) {
		Block block = world.getBlockAt(spot);
		if (DOUBLE_PLANTS.contains(target)) {
			Block upper = block.getRelative(0, 1, 0);
			if (!(upper.getType().isAir() || upper.getType() == target)) {
				return false;
			}
			block.setType(target, false);
			if (block.getBlockData() instanceof org.bukkit.block.data.Bisected lower) {
				lower.setHalf(org.bukkit.block.data.Bisected.Half.BOTTOM);
				block.setBlockData(lower, false);
			}
			upper.setType(target, false);
			if (upper.getBlockData() instanceof org.bukkit.block.data.Bisected up) {
				up.setHalf(org.bukkit.block.data.Bisected.Half.TOP);
				upper.setBlockData(up, false);
			}
		} else {
			block.setType(target, false);
		}
		return true;
	}

	private static boolean isReplaceablePlant(Material m) {
		return m == Material.SHORT_GRASS || m == Material.FERN || m == Material.TALL_GRASS
			|| m == Material.LARGE_FERN || m == Material.SNOW;
	}
}
