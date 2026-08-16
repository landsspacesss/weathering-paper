package dev.servercontent.weathering;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TreeCATest {

	/** 生成一棵指定阶段树并收集（相对种子位 c,1,c）。 */
	private static List<int[]> collect(int stage, int maxHeight, int radius, long seed) {
		TreeCA.Grid g = TreeCA.treeAtStage(stage, maxHeight, radius, seed);
		int gen = Math.max(0, Math.min(stage - 1, 5)); // 传播代数（与 TreeCA 一致）
		int c = gen + 1;
		return TreeCA.collect(g, c, 1, c);
	}

	private static int trunkTopY(List<int[]> blocks) {
		int max = 0;
		for (int[] b : blocks) {
			if (b[3] == 2) {
				max = Math.max(max, b[1]);
			}
		}
		return max;
	}

	@Test
	void trunkCleanColumnOfHeight() {
		List<int[]> blocks = collect(6, 6, 3, 42L);
		int count = 0;
		for (int[] b : blocks) {
			if (b[3] == 2) {
				assertEquals(0, b[0], "树干只在 x=0");
				assertEquals(0, b[2], "树干只在 z=0");
				count++;
			}
		}
		assertEquals(6, count, "树干 6 格");
		assertEquals(5, trunkTopY(blocks), "树干顶 dy=5");
	}

	@Test
	void seedlingHasLeavesAtTop() {
		// 幼苗（stage 1，树高 1）应在顶上有一小团叶
		List<int[]> blocks = collect(1, 6, 3, 42L);
		long leaves = blocks.stream().filter(b -> b[3] == 3).count();
		assertTrue(leaves > 0, "幼苗顶上应有树叶，实际 " + leaves);
	}

	@Test
	void canopyAtTopNotLow() {
		// 成熟树树冠锚定树顶：树叶 dy 应 >= top-2（树冠在顶上，不落到树干中下段）
		List<int[]> blocks = collect(6, 6, 3, 42L);
		int top = trunkTopY(blocks);
		int minLeafDy = top - 2;
		for (int[] b : blocks) {
			if (b[3] == 3) {
				assertTrue(b[1] >= minLeafDy, "树叶 dy=" + b[1] + " 应 >= " + minLeafDy + "（树冠在树顶附近）");
			}
		}
	}

	@Test
	void leafAlwaysOnTrunkTop() {
		// 树干顶上方必有一片叶
		List<int[]> blocks = collect(6, 6, 3, 42L);
		int top = trunkTopY(blocks);
		boolean has = blocks.stream().anyMatch(b -> b[3] == 3 && b[0] == 0 && b[2] == 0 && b[1] == top + 1);
		assertTrue(has, "树干顶 (0," + (top + 1) + ",0) 上方应有一片叶");
	}

	@Test
	void canopyNotTooFlat() {
		// 别太扁（用户要求）：纵向至少是横向的一半（不是扁平饼），但也别成球
		List<int[]> blocks = collect(6, 6, 3, 42L);
		int top = trunkTopY(blocks);
		int maxH = 0, maxV = 0;
		for (int[] b : blocks) {
			if (b[3] == 3) {
				maxH = Math.max(maxH, Math.max(Math.abs(b[0]), Math.abs(b[2])));
				maxV = Math.max(maxV, Math.abs(b[1] - top));
			}
		}
		assertTrue(maxV >= (int) Math.round(maxH * 0.5), "树冠不能太扁：纵向 " + maxV + " 应 >= 横向 " + maxH + " 的一半");
	}

	@Test
	void canopyIrregularHasGaps() {
		// 不规则：树叶数 < 实心椭球体积（有空隙/瑕疵）
		List<int[]> blocks = collect(6, 6, 3, 42L);
		long leaves = blocks.stream().filter(b -> b[3] == 3).count();
		assertTrue(leaves > 20, "树冠有足够树叶 " + leaves);
		assertTrue(leaves < 300, "树冠不实心（有空隙），实际 " + leaves);
	}

	@Test
	void tallerStageBiggerCanopy() {
		long small = collect(2, 6, 3, 42L).stream().filter(b -> b[3] == 3).count();
		long big = collect(6, 6, 3, 42L).stream().filter(b -> b[3] == 3).count();
		assertTrue(big > small, "成熟树冠应比幼苗大：" + small + " → " + big);
	}

	@Test
	void pureDeterministic() {
		assertEquals(collect(6, 6, 3, 42L).size(), collect(6, 6, 3, 42L).size());
	}

	@Test
	void canopyOctantsRoughlyBalanced() {
		// 八扇区（围绕原木柱的 8 个水平方位）树叶数应较均匀 → 树冠八方向对称、不圆
		// 用 demo 用的 seed 128（树冠正常，不是 tiny 退化情况）
		List<int[]> blocks = collect(6, 6, 3, 128L);
		int[] q = new int[8];
		for (int[] b : blocks) {
			if (b[3] == 3) {
				double ang = Math.toDegrees(Math.atan2(b[2], b[0]));
				if (ang < 0) {
					ang += 360;
				}
				q[(int) (ang / 45.0) % 8]++;
			}
		}
		int min = Integer.MAX_VALUE, max = 0;
		for (int v : q) {
			min = Math.min(min, v);
			max = Math.max(max, v);
		}
		assertTrue(min >= 3, "每个方位扇区都应有树叶，最少 " + min);
		assertTrue(max <= min * 6 + 4, "最少扇区 " + min + " 不应远少于最多 " + max);
	}

	@Test
	void trunkMaterialFenceThenLog() {
		assertFalse(TreeGrowth.trunkIsLog(1), "幼苗用栅栏");
		assertFalse(TreeGrowth.trunkIsLog(2));
		assertTrue(TreeGrowth.trunkIsLog(3), "树高 3 变橡木");
		assertTrue(TreeGrowth.trunkIsLog(6));
	}

	@Test
	void heightAndRadiusFromSeedVaryWithinRange() {
		for (long seed = 0; seed < 100; seed++) {
			assertTrue(TreeGrowth.height(seed) >= TreeGrowth.MIN_HEIGHT && TreeGrowth.height(seed) <= TreeGrowth.MAX_HEIGHT);
			assertTrue(TreeGrowth.radius(seed) >= TreeGrowth.MIN_RADIUS && TreeGrowth.radius(seed) <= TreeGrowth.MAX_RADIUS);
		}
	}
}
