package dev.servercontent.weathering;

import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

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

	/** 分层摊开视图：把成熟树的每一层叶子摊成独立圆盘，从下到上水平排成一排 → 直观展示 CA 每一步（每层）的形态。 */
	public static void placeLayers(World world, int baseX, int baseZ, int spacing, TreeSpec spec, long seed, int surfaceY) {
		int maxR = TreeCA.maxLayerRadius(spec.shape(), spec.foliageHeight(), spec.baseRadius());
		int n = spec.foliageHeight();
		int spanX = (n - 1) * spacing + 2 * maxR + 3;
		clearAndPlatform(world, baseX, baseZ, spanX, maxR + 3, surfaceY, 4, maxR);
		TreeCA.Grid grid = TreeCA.treeAtStage(spec, spec.maxHeight(), seed);
		int c = grid.sx / 2;
		Material leafMat = Material.matchMaterial(spec.leafMaterial());
		// 按相对 dy 分组叶子（每层一个集合），TreeMap 保序从下到上
		Map<Integer, List<int[]>> byLayer = new TreeMap<>();
		for (int[] b : TreeCA.collect(grid, c, 1, c)) {
			if (b[3] == 3) {
				byLayer.computeIfAbsent(b[1], k -> new ArrayList<>()).add(b);
			}
		}
		int i = 0;
		for (List<int[]> layer : byLayer.values()) {
			int cx = baseX + (i - n / 2) * spacing;
			for (int[] b : layer) {
				org.bukkit.block.Block leaf = world.getBlockAt(cx + b[0], surfaceY + 1, baseZ + b[2]);
				leaf.setType(leafMat);
				if (leaf.getBlockData() instanceof org.bukkit.block.data.type.Leaves leaves) {
					leaves.setPersistent(true);
					leaf.setBlockData(leaves, false);
				}
			}
			i++;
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

	/** 清平 + 建草地平台（供单棵生长演示，避免地形起伏埋树/飘树）。 */
	public static void clearArea(World world, int baseX, int baseZ, int surfaceY, int halfSpan) {
		clearAndPlatform(world, baseX, baseZ, 2 * halfSpan + 3, halfSpan + 1, surfaceY, 14, halfSpan);
	}

	/** 摆一棵树（地面置于 surfaceY），树干/树叶材质取自 spec。先清平该树所在区域 + 建平台。 */
	public static void placeTree(World world, int worldX, int surfaceY, int worldZ, TreeSpec spec, long seed, int stage) {
		Material trunk = Material.matchMaterial(spec.trunkMaterial());
		Material leafMat = Material.matchMaterial(spec.leafMaterial());
		TreeCA.Grid grid = TreeCA.treeAtStage(spec, stage, seed);
		// 清平 + 建平台（以树高/半径覆盖）
		clearAndPlatform(world, worldX, worldZ, grid.sx, grid.sx / 2, surfaceY, grid.sy, grid.sx / 2);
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
