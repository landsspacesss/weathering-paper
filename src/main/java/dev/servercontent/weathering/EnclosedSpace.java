package dev.servercontent.weathering;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Biome;
import org.bukkit.block.data.type.GlowLichen;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** 密闭空间（温室/洞穴/地下室）生态：密闭检测（洪泛）+ 光/湿度 → 图案匹配 → 种源扩散生长。 */
public final class EnclosedSpace {
	private static final int SCAN_DEPTH = 32;         // 从地表向下最多扫 32 格（防深洞无限下扫）
	private static final int MAX_SCAN_NODES = 1500;   // 单次种源/洪泛最多扫 1500 格
	private static final int SEED_RADIUS = 4;
	private static final int SEED_HEIGHT = 24;
	private static final int[][] DIRS = {
		{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

	private EnclosedSpace() {
	}

	/** 一个区块的一次密闭空间 pass。返回放置数。cell 的密闭气候（温度/湿度）随时间演化，驱动图案。 */
	public static int apply(World world, Chunk chunk, EcoCell cell, List<EnclosedLogic.PatternSpec> patterns,
	                        double humidityBonus, int maxPerChunk, int floodRadius, double protectionHeat,
	                        long dtTicks, Random rng, int maxBlocks,
	                        ClimateConfig climateConfig, EnclosedClimateConfig enclClimate) {
		if (patterns == null || patterns.isEmpty() || maxBlocks <= 0) {
			return 0;
		}
		int changes = 0;
		int[] budget = {0, maxBlocks};
		int cx = chunk.getX() * 16;
		int cz = chunk.getZ() * 16;
		int attempts = Math.max(1, (int) Math.round(Math.min(Math.max(maxPerChunk, 1), 16)
			* (1.0 - Math.min(1.0, Math.max(0.0, protectionHeat)))));
		for (int i = 0; i < attempts && budget[0] < budget[1]; i++) {
			int x = cx + rng.nextInt(16);
			int z = cz + rng.nextInt(16);
			Location floor = findEnclosedFloor(world, x, z, floodRadius);
			if (floor == null) {
				continue;
			}
			int light = Math.max(floor.getBlock().getLightFromSky(), floor.getBlock().getLightFromBlocks());
			// 深度梯度 + 时间演化：cell 气候向该处深度/群系/水源决定的平衡值演化
			evolveClimate(world, floor, cell, dtTicks, climateConfig, enclClimate);
			double humidity = EnclosedLogic.enclosedHumidity(cell.enclosedHumidity, humidityBonus);
			EnclosedLogic.PatternSpec pattern = EnclosedLogic.matchPattern(patterns, light, humidity);
			if (pattern == null) {
				continue; // 暗干：不长
			}
			Set<Material> present = scanSeedSpecies(world, floor);
			List<Material> floorSeeds = EnclosedLogic.seedsFor(present, pattern.floor());
			List<Material> ceilingSeeds = EnclosedLogic.seedsFor(present, pattern.ceiling());
			List<Material> wallSeeds = EnclosedLogic.seedsFor(present, pattern.wall());
			if (floorSeeds.isEmpty() && ceilingSeeds.isEmpty() && wallSeeds.isEmpty()) {
				continue;
			}
			changes += growFloor(world, floor, floorSeeds, budget, rng);
			changes += growCeiling(world, floor, ceilingSeeds, budget, rng);
			changes += growWall(world, floor, wallSeeds, budget, rng);
		}
		return changes;
	}

	/** 演化 cell 的密闭气候：按该处深度/群系/水源算平衡值，再随时间指数逼近（深度梯度 + 时间演化）。 */
	private static void evolveClimate(World world, Location floor, EcoCell cell, long dtTicks,
	                                  ClimateConfig climateConfig, EnclosedClimateConfig enclClimate) {
		int surfaceY = world.getHighestBlockYAt(floor.getBlockX(), floor.getBlockZ());
		int depth = Math.max(0, surfaceY - floor.getBlockY());
		ClimateNms.BiomeClimate bc = ClimateNms.climate(world, floor.getBlockX(), floor.getBlockY(), floor.getBlockZ());
		double baseHum = bc.hasPrecipitation() ? 0.58 : 0.14;
		double waterBonus = ClimateSampler.waterHumidity(
			MicroClimate.waterSurfaceArea(world, floor.getBlockX(), floor.getBlockY(), floor.getBlockZ(),
				climateConfig.waterRadius()),
			climateConfig.waterPerBlockHumidity(), climateConfig.waterHumidityMax());
		double tempEq = EnclosedClimate.eqTemperature(bc.baseTemperature(), depth, 0.0, enclClimate.coolingPerBlock());
		double humEq = EnclosedClimate.eqHumidity(baseHum, depth, enclClimate.depthWetPerBlock(), waterBonus, tempEq);
		cell.enclosedTemp = EnclosedClimate.evolve(cell.enclosedTemp, tempEq, enclClimate.evolutionRate(), dtTicks);
		cell.enclosedHumidity = EnclosedClimate.evolve(cell.enclosedHumidity, humEq, enclClimate.evolutionRate(), dtTicks);
	}

	/** 从顶部向下找第一个「空气/可替换 + 下方实心 + 密闭（洪泛困住）」的 spot。 */
	private static Location findEnclosedFloor(World world, int x, int z, int floodRadius) {
		int top = world.getHighestBlockYAt(x, z);
		for (int y = top - 1; y >= top - SCAN_DEPTH && y >= world.getMinHeight(); y--) {
			Block block = world.getBlockAt(x, y, z);
			Material m = block.getType();
			if (!(m.isAir() || block.isPassable()) || m == Material.SNOW) {
				continue;
			}
			if (block.isLiquid()) {
				continue;
			}
			// 地板须为自然表面（泥土/石头/原木），木地板/木板等人工方块不触发密闭生长
			if (!CoverLayers.isMossSurface(world.getBlockAt(x, y - 1, z).getType())) {
				continue;
			}
			Location spot = new Location(world, x, y, z);
			if (FloodReachability.isReachable(world, spot, floodRadius)) {
				continue; // 露天 → 继续下钻
			}
			return spot;
		}
		return null;
	}

	/** 3D BFS 从地板扫密闭腔体内的植物品种（实心墙阻断，不越界）。 */
	private static Set<Material> scanSeedSpecies(World world, Location floor) {
		Set<Material> present = new HashSet<>();
		Set<Location> visited = new HashSet<>();
		ArrayDeque<Location> queue = new ArrayDeque<>();
		queue.add(floor);
		visited.add(floor);
		int minX = floor.getBlockX() - SEED_RADIUS, maxX = floor.getBlockX() + SEED_RADIUS;
		int minZ = floor.getBlockZ() - SEED_RADIUS, maxZ = floor.getBlockZ() + SEED_RADIUS;
		int minY = floor.getBlockY();
		int maxY = Math.min(floor.getBlockY() + SEED_HEIGHT, world.getMaxHeight());
		int nodes = 0;
		while (!queue.isEmpty() && nodes < MAX_SCAN_NODES) {
			Location cur = queue.poll();
			nodes++;
			for (int[] d : DIRS) {
				int nx = cur.getBlockX() + d[0];
				int ny = cur.getBlockY() + d[1];
				int nz = cur.getBlockZ() + d[2];
				if (nx < minX || nx > maxX || nz < minZ || nz > maxZ || ny < minY || ny > maxY) {
					continue;
				}
				Location next = new Location(world, nx, ny, nz);
				if (!visited.add(next)) {
					continue;
				}
				org.bukkit.Chunk c = FloodReachability.loadedChunk(world, nx, nz);
				if (c == null) {
					continue; // 未加载 = 墙，不跨区块 syncLoad
				}
				Material m = c.getBlock(nx & 15, ny, nz & 15).getType();
				if (PlantCategories.plantCategory(m) != null) {
					present.add(m);
				}
				if (m.isAir() || PlantCategories.plantCategory(m) != null) {
					queue.add(next); // 空气/植物 → 属腔体；实心 → 墙，阻断
				}
			}
		}
		return present;
	}

	private static int growFloor(World world, Location floor, List<Material> plants, int[] budget, Random rng) {
		if (plants == null || plants.isEmpty() || budget[0] >= budget[1]) {
			return 0;
		}
		Material plant = plants.get(rng.nextInt(plants.size()));
		if (!world.getBlockAt(floor).getType().isAir()) {
			return 0;
		}
		world.getBlockAt(floor).setType(plant);
		budget[0]++;
		return 1;
	}

	private static int growCeiling(World world, Location floor, List<Material> plants, int[] budget, Random rng) {
		if (plants == null || plants.isEmpty() || budget[0] >= budget[1]) {
			return 0;
		}
		Material plant = plants.get(rng.nextInt(plants.size()));
		for (int y = floor.getBlockY() + 1; y <= floor.getBlockY() + SCAN_DEPTH; y++) {
			Block block = world.getBlockAt(floor.getBlockX(), y, floor.getBlockZ());
			if (block.getType().isAir() || block.isPassable()) {
				continue; // 仍在腔体
			}
			if (block.getType().isSolid()) {
				Block spot = world.getBlockAt(floor.getBlockX(), y - 1, floor.getBlockZ());
				if (spot.getType().isAir()) {
					spot.setType(plant);
					budget[0]++;
					return 1;
				}
			}
			break;
		}
		return 0;
	}

	private static int growWall(World world, Location floor, List<Material> plants, int[] budget, Random rng) {
		if (plants == null || plants.isEmpty() || budget[0] >= budget[1]) {
			return 0;
		}
		Material plant = plants.get(rng.nextInt(plants.size()));
		Location wall = findWallSpot(world, floor);
		if (wall == null) {
			return 0;
		}
		Block block = world.getBlockAt(wall);
		if (!block.getType().isAir()) {
			return 0;
		}
		block.setType(plant);
		budget[0]++;
		return 1;
	}

	/** 从地板沿腔体向上找第一个有实心邻面的腔体格。 */
	private static Location findWallSpot(World world, Location floor) {
		for (int y = floor.getBlockY() + 1; y <= floor.getBlockY() + SCAN_DEPTH; y++) {
			Block block = world.getBlockAt(floor.getBlockX(), y, floor.getBlockZ());
			if (!(block.getType().isAir() || block.isPassable())) {
				return null; // 出腔体（到洞顶/岩层）
			}
			for (int[] d : DIRS) {
				int nx = floor.getBlockX() + d[0];
				int nz = floor.getBlockZ() + d[2];
				org.bukkit.Chunk c = FloodReachability.loadedChunk(world, nx, nz);
				if (c == null) {
					continue;
				}
				if (c.getBlock(nx & 15, y + d[1], nz & 15).getType().isSolid()) {
					return new Location(world, floor.getBlockX(), y, floor.getBlockZ());
				}
			}
		}
		return null;
	}
}
