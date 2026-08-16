package dev.servercontent.weathering;

import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;

import java.util.List;

/** 树 CA 静态演示：清空区域 + 在固定 Y 建草地平台 + 摆各生长阶段的树（不依赖 getHighestBlockYAt，避免旧树残留干扰）。 */
public final class TreeDemo {
	private TreeDemo() {
	}

	/** 摆 6 棵不同 seed 的成熟树，呈 3×2 方形排列，隔 spacing 格，间隔较远。 */
	public static void placeDifferent(World world, int baseX, int baseZ, long[] seeds, int surfaceY) {
		int spacing = 12;
		int cols = 3;
		int rows = 2;
		int spanX = (cols - 1) * spacing + 2 * 6;
		int halfZ = (rows - 1) * spacing / 2 + 6;
		clearAndPlatform(world, baseX, baseZ, spanX, halfZ, surfaceY, 7, 3);
		for (int i = 0; i < seeds.length; i++) {
			int col = i % cols;
			int row = i / cols;
			int wx = baseX - spanX / 2 + col * spacing;
			int wz = baseZ - halfZ + row * spacing;
			long seed = seeds[i];
			int h = TreeGrowth.height(seed);
			int r = TreeGrowth.radius(seed);
			placeTree(world, wx, surfaceY, wz, TreeCA.treeAtStage(h, h, r, seed), r);
		}
	}

	/** 在 (baseX, baseZ) 起，每 spacing 格一棵，摆 stages 棵不同生长阶段的树。
	 *  自动清空区域 + 在 surfaceY 建平台，树全部摆在 surfaceY 上。 */
	public static void placeStages(World world, int baseX, int baseZ, int spacing, int stages, long seed, int surfaceY) {
		int h = TreeGrowth.height(seed);
		int r = TreeGrowth.radius(seed);
		int spanX = (stages - 1) * spacing + 2 * r + 3; // 横向跨度
		int halfZ = r + 3;
		clearAndPlatform(world, baseX, baseZ, spanX, halfZ, surfaceY, h, r);
		for (int s = 1; s <= stages; s++) {
			int worldX = baseX + (s - 1) * spacing;
			placeTree(world, worldX, surfaceY, baseZ, TreeCA.treeAtStage(s, h, r, seed), r);
		}
	}

	/** 清空演示区 + 建 dirt/grass 平台。 */
	private static void clearAndPlatform(World world, int baseX, int baseZ, int spanX, int halfZ, int surfaceY, int h, int r) {
		int topY = surfaceY + h + r + 3;
		for (int dx = -spanX / 2 - 1; dx <= spanX / 2 + 1; dx++) {
			for (int dz = -halfZ; dz <= halfZ; dz++) {
				// 加载列所属 chunk（避免未加载）
				int wx = baseX + dx, wz = baseZ + dz;
				world.getChunkAt(wx >> 4, wz >> 4);
				for (int y = surfaceY - 3; y <= topY; y++) {
					world.getBlockAt(wx, y, wz).setType(Material.AIR);
				}
				world.getBlockAt(wx, surfaceY - 1, wz).setType(Material.DIRT);
				world.getBlockAt(wx, surfaceY, wz).setType(Material.GRASS_BLOCK);
			}
		}
	}

	/** 摆一棵给定生长阶段的树（地面置于 surfaceY）。 */
	public static void placeTree(World world, int worldX, int surfaceY, int worldZ, TreeCA.Grid grid, int radius) {
		int seedY = surfaceY + 1;
		world.getBlockAt(worldX, surfaceY, worldZ).setType(Material.DIRT); // 地面支撑
		int c = grid.sx / 2; // 种子位在网格中心
		List<int[]> blocks = TreeCA.collect(grid, c, 1, c);
		// 始终用橡木做树干：叶片连到原木才不腐烂（栅栏不算原木，幼苗叶会腐）
		for (int[] b : blocks) {
			int x = worldX + b[0];
			int y = seedY + b[1];
			int z = worldZ + b[2];
			if (b[3] == 2) {
				world.getBlockAt(x, y, z).setType(Material.OAK_LOG);
			} else if (b[3] == 3) {
				org.bukkit.block.Block leaf = world.getBlockAt(x, y, z);
				leaf.setType(Material.OAK_LEAVES);
				if (leaf.getBlockData() instanceof org.bukkit.block.data.type.Leaves leaves) {
					leaves.setPersistent(true); // 永不腐烂，静态演示叶片不消失
					leaf.setBlockData(leaves, false);
				}
			}
		}
	}
}
