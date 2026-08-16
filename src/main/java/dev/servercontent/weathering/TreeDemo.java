package dev.servercontent.weathering;

import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;

import java.util.List;

/** 树演示：清空区域 + 在固定 Y 建草地平台 + 摆各生长阶段/各树种的成熟树（不依赖 getHighestBlockYAt，避免旧树残留干扰）。 */
public final class TreeDemo {
	private TreeDemo() {
	}

	/** 从 baseX 起每 spacing 格摆一棵，摆 stages 棵同一棵树的不同生长阶段。 */
	public static void placeStages(World world, int baseX, int baseZ, int spacing, int stages, TreeSpec spec, long seed, int surfaceY) {
		int h = spec.height(seed);
		int baseR = spec.radius(seed);
		int maxR = TreeCA.maxLayerRadius(spec.shape(), spec.foliageHeight(), baseR);
		int spanX = (stages - 1) * spacing + 2 * maxR + 3;
		int halfZ = maxR + 3;
		clearAndPlatform(world, baseX, baseZ, spanX, halfZ, surfaceY, h, maxR);
		for (int s = 1; s <= stages; s++) {
			int worldX = baseX + (s - 1) * spacing;
			placeTree(world, worldX, surfaceY, baseZ, spec, seed, s);
		}
	}

	/** 摆各树种（每种一棵成熟树），每 spacing 格一棵。seed 固定让同种树可复现。 */
	public static void placeAllSpecies(World world, int baseX, int baseZ, int spacing, TreeSpec[] species, int surfaceY) {
		int maxR = 4;
		int spanX = (species.length - 1) * spacing + 2 * maxR + 3;
		int halfZ = maxR + 3;
		clearAndPlatform(world, baseX, baseZ, spanX, halfZ, surfaceY, 10, maxR);
		for (int i = 0; i < species.length; i++) {
			int worldX = baseX + (i - species.length / 2) * spacing;
			placeTree(world, worldX, surfaceY, baseZ, species[i], 128L + i, species[i].maxHeight());
		}
	}

	/** 清空演示区 + 建 dirt/grass 平台。 */
	private static void clearAndPlatform(World world, int baseX, int baseZ, int spanX, int halfZ, int surfaceY, int h, int r) {
		int topY = surfaceY + h + r + 3;
		for (int dx = -spanX / 2 - 1; dx <= spanX / 2 + 1; dx++) {
			for (int dz = -halfZ; dz <= halfZ; dz++) {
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

	/** 摆一棵树（地面置于 surfaceY），树干/树叶材质取自 spec。 */
	public static void placeTree(World world, int worldX, int surfaceY, int worldZ, TreeSpec spec, long seed, int stage) {
		Material trunk = Material.matchMaterial(spec.trunkMaterial());
		Material leafMat = Material.matchMaterial(spec.leafMaterial());
		TreeCA.Grid grid = TreeCA.treeAtStage(spec, stage, seed);
		int c = grid.sx / 2;
		List<int[]> blocks = TreeCA.collect(grid, c, 1, c);
		int seedY = surfaceY + 1;
		world.getBlockAt(worldX, surfaceY, worldZ).setType(Material.DIRT);
		for (int[] b : blocks) {
			int x = worldX + b[0];
			int y = seedY + b[1];
			int z = worldZ + b[2];
			if (b[3] == 2) {
				world.getBlockAt(x, y, z).setType(trunk);
			} else if (b[3] == 3) {
				org.bukkit.block.Block leaf = world.getBlockAt(x, y, z);
				leaf.setType(leafMat);
				if (leaf.getBlockData() instanceof org.bukkit.block.data.type.Leaves leaves) {
					leaves.setPersistent(true); // 永不腐烂，静态演示叶片不消失
					leaf.setBlockData(leaves, false);
				}
			}
		}
	}
}
