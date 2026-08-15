package dev.servercontent.weathering;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import java.util.Random;

/** 覆盖层：苔藓地毯（湿润地表）+ 睡莲（水深≥2水面）+ 藤蔓（湿润原型荫蔽墙壁）。 */
public final class CoverLayers {

	/** 覆盖层配置。 */
	public record CoverConfig(boolean mossEnabled, double mossMaxCoverage, double mossDecayRate,
	                          boolean aquaticEnabled, double aquaticMaxCoverage,
	                          boolean vineEnabled) {
	}

	private CoverLayers() {
	}

	/** 一次覆盖层 pass。coverage = [mossCoverage, aquaticCoverage]（读写，供持久化）。 */
	public static int apply(World world, Chunk chunk, CoverConfig cfg, Archetype archetype,
	                        double[] coverage, Random rng, int maxBlocks) {
		int changes = 0;
		int[] budget = {0, maxBlocks};
		double mossScale = archetype.scale().getOrDefault("moss", 1.0);
		double vineScale = archetype.scale().getOrDefault("vine", 0.0);
		if (cfg.mossEnabled() && mossScale > 0) {
			changes += applyMoss(world, chunk, cfg, mossScale, coverage, budget, rng);
		}
		if (cfg.aquaticEnabled()) {
			changes += applyAquatic(world, chunk, cfg, coverage, budget, rng);
		}
		if (cfg.vineEnabled() && vineScale > 0) {
			changes += applyVines(world, chunk, vineScale, budget, rng);
		}
		return changes;
	}

	/** 苔藓地毯：在实心可替换表面上放 MOSS_CARPET；未达覆盖上限。 */
	private static int applyMoss(World world, Chunk chunk, CoverConfig cfg, double mossScale,
	                             double[] coverage, int[] budget, Random rng) {
		if (coverage[0] >= cfg.mossMaxCoverage() || budget[0] >= budget[1]) {
			return 0;
		}
		int changes = 0;
		int attempts = Math.max(1, (int) (6 * mossScale));
		int cx = chunk.getX() * 16;
		int cz = chunk.getZ() * 16;
		for (int attempt = 0; attempt < attempts && budget[0] < budget[1]; attempt++) {
			Location spot = findMossSpot(world, cx + rng.nextInt(16), cz + rng.nextInt(16));
			if (spot == null) {
				continue;
			}
			spot.getBlock().setType(Material.MOSS_CARPET);
			coverage[0] = Math.min(1.0, coverage[0] + 0.01);
			budget[0]++;
			changes++;
		}
		// 干旱衰退（简化：按配置概率随机移除一片，保护热=0）
		if (coverage[0] > 0 && cfg.mossDecayRate() > 0 && rng.nextDouble() < cfg.mossDecayRate()) {
			Location victim = findMossCarpet(world, chunk, rng);
			if (victim != null) {
				victim.getBlock().setType(Material.AIR);
				coverage[0] = Math.max(0.0, coverage[0] - 0.01);
			}
		}
		return changes;
	}

	private static Location findMossSpot(World world, int x, int z) {
		int top = world.getHighestBlockYAt(x, z);
		for (int y = top; y > top - 8 && y >= world.getMinHeight(); y--) {
			Block below = world.getBlockAt(x, y, z);
			if (!below.getType().isSolid()) {
				continue;
			}
			Block target = world.getBlockAt(x, y + 1, z);
			if (target.getType().isAir() && !target.isLiquid()) {
				return target.getLocation();
			}
			break;
		}
		return null;
	}

	private static Location findMossCarpet(World world, Chunk chunk, Random rng) {
		for (int attempt = 0; attempt < 16; attempt++) {
			int x = chunk.getX() * 16 + rng.nextInt(16);
			int z = chunk.getZ() * 16 + rng.nextInt(16);
			int top = world.getHighestBlockYAt(x, z);
			for (int y = top + 1; y >= top - 5 && y >= world.getMinHeight(); y--) {
				if (world.getBlockAt(x, y, z).getType() == Material.MOSS_CARPET) {
					return world.getBlockAt(x, y, z).getLocation();
				}
			}
		}
		return null;
	}

	/** 睡莲：水深≥2 的水面（水 + 上方空气 + 下方水）。 */
	private static int applyAquatic(World world, Chunk chunk, CoverConfig cfg, double[] coverage,
	                                int[] budget, Random rng) {
		if (coverage[1] >= cfg.aquaticMaxCoverage() || budget[0] >= budget[1]) {
			return 0;
		}
		int changes = 0;
		int cx = chunk.getX() * 16;
		int cz = chunk.getZ() * 16;
		for (int attempt = 0; attempt < 6 && budget[0] < budget[1]; attempt++) {
			int x = cx + rng.nextInt(16);
			int z = cz + rng.nextInt(16);
			int top = world.getHighestBlockYAt(x, z);
			Block pos = world.getBlockAt(x, top, z);
			if (pos.getType() == Material.WATER
					&& world.getBlockAt(x, top + 1, z).getType().isAir()
					&& world.getBlockAt(x, top - 1, z).getType() == Material.WATER) {
				pos.setType(Material.LILY_PAD);
				coverage[1] = Math.min(1.0, coverage[1] + 0.01);
				budget[0]++;
				changes++;
			}
		}
		return changes;
	}

	/** 藤蔓：空气格且水平邻面实心 → 放 VINE 朝向该邻面。 */
	private static int applyVines(World world, Chunk chunk, double vineScale, int[] budget, Random rng) {
		if (budget[0] >= budget[1]) {
			return 0;
		}
		int changes = 0;
		int attempts = Math.max(1, (int) (6 * vineScale));
		int cx = chunk.getX() * 16;
		int cz = chunk.getZ() * 16;
		for (int attempt = 0; attempt < attempts && budget[0] < budget[1]; attempt++) {
			int x = cx + rng.nextInt(16);
			int z = cz + rng.nextInt(16);
			int top = world.getHighestBlockYAt(x, z);
			for (int y = top; y > top - 8 && y >= world.getMinHeight(); y--) {
				Block air = world.getBlockAt(x, y, z);
				if (!air.getType().isAir()) {
					continue;
				}
				for (BlockFace face : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
					if (world.getBlockAt(x + face.getModX(), y + face.getModY(), z + face.getModZ()).getType().isSolid()) {
						air.setType(Material.VINE); // 26.2 无 Vine block data，尽力贴墙
						budget[0]++;
						changes++;
						break;
					}
				}
			}
		}
		return changes;
	}
}
