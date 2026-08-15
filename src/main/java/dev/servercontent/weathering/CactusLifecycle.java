package dev.servercontent.weathering;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.Random;

/** 仙人掌生命周期：严格控量繁殖/腐化 + 随机开花。仅 cactus-native 群系原型生效。 */
public final class CactusLifecycle {
	private CactusLifecycle() {
	}

	/** 一个区块的一次仙人掌 pass。 */
	public static int apply(World world, Chunk chunk, double growthChance, double flowerChance,
	                        int maxPerChunk, int maxFlowersPerChunk, Random rng, int maxBlocks) {
		if (maxBlocks <= 0) {
			return 0;
		}
		int count = count(world, chunk, Material.CACTUS);
		int changes = 0;
		int excess = removalsOverCap(count, maxPerChunk);
		if (excess > 0) {
			changes += removeExcess(world, chunk, excess, rng, maxBlocks);
		} else if (shouldGrow(count, maxPerChunk) && growthChance > 0
				&& PlantSpread.hasLocalMaterial(world, chunk, Material.CACTUS)
				&& rng.nextDouble() < growthChance) {
			changes += growOne(world, chunk, rng, maxBlocks);
		}
		if (flowerChance > 0 && rng.nextDouble() < flowerChance
				&& count(world, chunk, Material.CACTUS_FLOWER) < maxFlowersPerChunk) {
			changes += bloomOne(world, chunk, rng, maxBlocks);
		}
		return changes;
	}

	/** 超出每区块上限的数量（纯函数）。 */
	static int removalsOverCap(int count, int maxPerChunk) {
		return Math.max(0, count - maxPerChunk);
	}

	/** 未达上限允许生长（纯函数）。 */
	static boolean shouldGrow(int count, int maxPerChunk) {
		return count < maxPerChunk;
	}

	private static int count(World world, Chunk chunk, Material target) {
		int count = 0;
		int cx = chunk.getX() * 16;
		int cz = chunk.getZ() * 16;
		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				int top = world.getHighestBlockYAt(cx + x, cz + z);
				for (int y = top + 1; y >= top - 8 && y >= world.getMinHeight(); y--) {
					if (world.getBlockAt(cx + x, y, cz + z).getType() == target) {
						count++;
					}
				}
			}
		}
		return count;
	}

	/** 生长一株：随机列找沙地支撑，上方安全则放 cactus。 */
	private static int growOne(World world, Chunk chunk, Random rng, int maxBlocks) {
		int x = chunk.getX() * 16 + rng.nextInt(16);
		int z = chunk.getZ() * 16 + rng.nextInt(16);
		Location spot = findSandSpot(world, x, z);
		if (spot == null) {
			return 0;
		}
		spot.getBlock().setType(Material.CACTUS);
		return 1;
	}

	private static Location findSandSpot(World world, int x, int z) {
		int top = world.getHighestBlockYAt(x, z);
		for (int y = top; y > top - 8 && y >= world.getMinHeight(); y--) {
			Block below = world.getBlockAt(x, y, z);
			Material m = below.getType();
			if (m != Material.SAND && m != Material.RED_SAND) {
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

	/** 腐化：超出上限逐株移除（先找顶部块）。 */
	private static int removeExcess(World world, Chunk chunk, int excess, Random rng, int maxBlocks) {
		int removed = 0;
		int cx = chunk.getX() * 16;
		int cz = chunk.getZ() * 16;
		for (int i = 0; i < excess && removed < maxBlocks; i++) {
			Location top = findCactusTop(world, chunk, cx, cz, rng);
			if (top == null) {
				break;
			}
			top.getBlock().setType(Material.AIR);
			removed++;
		}
		return removed;
	}

	private static Location findCactusTop(World world, Chunk chunk, int cx, int cz, Random rng) {
		for (int attempt = 0; attempt < 32; attempt++) {
			int x = cx + rng.nextInt(16);
			int z = cz + rng.nextInt(16);
			int top = world.getHighestBlockYAt(x, z);
			for (int y = top + 2; y >= top - 8 && y >= world.getMinHeight(); y--) {
				if (world.getBlockAt(x, y, z).getType() != Material.CACTUS) {
					continue;
				}
				if (world.getBlockAt(x, y + 1, z).getType() != Material.CACTUS) {
					return world.getBlockAt(x, y, z).getLocation();
				}
			}
		}
		return null;
	}

	/** 开花：随机找一株仙人掌顶部，顶部上方放 cactus_flower（26.2 独立方块）。 */
	private static int bloomOne(World world, Chunk chunk, Random rng, int maxBlocks) {
		int cx = chunk.getX() * 16;
		int cz = chunk.getZ() * 16;
		Location top = findCactusTop(world, chunk, cx, cz, rng);
		if (top == null) {
			return 0;
		}
		Block flowerSpot = world.getBlockAt(top.getBlockX(), top.getBlockY() + 1, top.getBlockZ());
		if (flowerSpot.getType().isAir()) {
			flowerSpot.setType(Material.CACTUS_FLOWER);
			return 1;
		}
		return 0;
	}
}
