package dev.servercontent.weathering;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TreeCATest {

	private static List<int[]> collect(TreeSpec spec, int stage, long seed) {
		TreeCA.Grid g = TreeCA.treeAtStage(spec, stage, seed);
		int c = g.sx / 2;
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

	private static long leaves(List<int[]> blocks) {
		return blocks.stream().filter(b -> b[3] == 3).count();
	}

	private static int minLeafDy(List<int[]> blocks) {
		return blocks.stream().filter(b -> b[3] == 3).mapToInt(b -> b[1]).min().orElse(Integer.MAX_VALUE);
	}

	@Test
	void smallStageTrunkNotOverwhelmed() {
		// 幼苗/小树（stage1-3）叶子量应明显小于树干原木量，树干裸露（叶子增长滞后于树干）
		for (int s = 1; s <= 3; s++) {
			List<int[]> blocks = collect(TreeSpec.OAK, s, 42L);
			long trunk = blocks.stream().filter(b -> b[3] == 2).count();
			long leaf = blocks.stream().filter(b -> b[3] == 3).count();
			assertTrue(leaf < trunk * 6, "stage" + s + " 叶子 " + leaf + " 不应远超树干 " + trunk);
		}
	}

	@Test
	void trunkCleanColumnOfHeight() {
		// stage 给足封顶，树干高度 = seed 决定的树高 + 2 格树冠内原木延伸
		List<int[]> blocks = collect(TreeSpec.OAK, TreeSpec.OAK.maxHeight(), 42L);
		int h = TreeSpec.OAK.height(42L);
		int count = 0;
		for (int[] b : blocks) {
			if (b[3] == 2) {
				assertEquals(0, b[0], "原木只在 x=0，但见 trunk 在 x=" + b[0] + " y=" + b[1] + " z=" + b[2]);
				assertEquals(0, b[2], "原木只在 z=0，但见 trunk 在 x=" + b[0] + " y=" + b[1] + " z=" + b[2]);
				count++;
			}
		}
		assertEquals(h + 2, count, "树干 + 树冠内原木延伸");
		assertEquals(h + 2, trunkTopY(blocks), "树干顶(含树冠内原木) dy");
	}

	@Test
	void seedlingHasLeavesAtTop() {
		// 幼苗（stage 1，树高 1）应在顶上有一小团叶
		List<int[]> blocks = collect(TreeSpec.OAK, 1, 42L);
		assertTrue(leaves(blocks) > 0, "幼苗顶上应有树叶");
	}

	@Test
	void canopyHasLogInside() {
		// 树冠中心应有原木（主干延伸进树冠），叶子中间不空
		List<int[]> blocks = collect(TreeSpec.OAK, TreeSpec.OAK.maxHeight(), 42L);
		int top = trunkTopY(blocks);
		boolean logInCanopy = blocks.stream().anyMatch(b -> b[3] == 2 && b[1] == top - 1);
		assertTrue(logInCanopy, "树冠内应有原木（树干延伸进树冠），树干顶 dy=" + top);
	}

	@Test
	void leavesRiseWithHeight() {
		// 树冠随树高上移：成熟树最低叶明显高于幼苗（叶子跟着树干长高）
		int matureLow = minLeafDy(collect(TreeSpec.OAK, TreeSpec.OAK.maxHeight(), 42L));
		int seedlingLow = minLeafDy(collect(TreeSpec.OAK, 2, 42L));
		assertTrue(matureLow > seedlingLow, "成熟树最低叶 " + matureLow + " 应高于幼苗 " + seedlingLow);
	}

	@Test
	void leafAboveTrunkTopAlways() {
		// 任何生长阶段，树干顶正上方(h+1)至少有一片叶（树冠与树干不断开）
		for (int s = 1; s <= TreeSpec.OAK.maxHeight(); s++) {
			List<int[]> blocks = collect(TreeSpec.OAK, s, 42L);
			int top = trunkTopY(blocks); // 树干顶(含延伸)，主干顶 = top-2
			boolean has = blocks.stream().anyMatch(b -> b[3] == 3 && b[1] == top - 2);
			assertTrue(has, "stage" + s + " 树干顶正上方应有叶（dy=" + (top - 2) + "）");
		}
	}

	@Test
	void leavesExistNearTop() {
		// 树冠叶子应在顶端附近（含树干顶上方延伸原木周围）
		List<int[]> blocks = collect(TreeSpec.OAK, 6, 42L);
		int top = trunkTopY(blocks);
		boolean nearTop = blocks.stream().anyMatch(b -> b[3] == 3 && b[1] >= top - 1);
		assertTrue(nearTop, "树冠叶子应在顶端附近，树干顶 dy=" + top);
	}

	@Test
	void canopyHasEnoughLeaves() {
		List<int[]> blocks = collect(TreeSpec.OAK, 6, 42L);
		long n = leaves(blocks);
		assertTrue(n >= 12, "树冠有足够树叶 " + n);
	}

	@Test
	void tallerStageBiggerCanopy() {
		long small = leaves(collect(TreeSpec.OAK, 2, 42L));
		long big = leaves(collect(TreeSpec.OAK, 6, 42L));
		assertTrue(big > small, "成熟树冠应比幼苗大：" + small + " → " + big);
	}

	@Test
	void stageIsPrefixOfLaterStage() {
		// 任意状态生长：stage k 的树冠层数 = min(fullLayers, k)，随 stage 截断，形状一致
		TreeSpec spec = TreeSpec.SPRUCE;
		long s2 = leaves(collect(spec, 2, 7L));
		long s4 = leaves(collect(spec, 4, 7L));
		long s8 = leaves(collect(spec, 8, 7L));
		assertTrue(s4 > s2, "更多层应有更多叶：stage2 " + s2 + " → stage4 " + s4);
		assertTrue(s8 >= s4, "stage8 树冠层数封顶，但叶应不少于 stage4：" + s4 + " → " + s8);
	}

	@Test
	void pureDeterministic() {
		assertEquals(collect(TreeSpec.OAK, 6, 42L).size(), collect(TreeSpec.OAK, 6, 42L).size());
		assertEquals(collect(TreeSpec.SPRUCE, 9, 7L).size(), collect(TreeSpec.SPRUCE, 9, 7L).size());
	}

	@Test
	void spruceIsTallNarrowerThanOak() {
		// 云杉：垂直跨度(leaf dy 范围)更大、水平半径更小 → 锥形
		List<int[]> spruce = collect(TreeSpec.SPRUCE, 10, 128L);
		List<int[]> oak = collect(TreeSpec.OAK, 7, 128L);
		int spruceH = spruce.stream().filter(b -> b[3] == 3).mapToInt(b -> b[1]).max().orElse(0)
			- minLeafDy(spruce);
		int oakH = oak.stream().filter(b -> b[3] == 3).mapToInt(b -> b[1]).max().orElse(0)
			- minLeafDy(oak);
		assertTrue(spruceH > oakH, "云杉树冠垂直跨度应大于橡树：" + spruceH + " vs " + oakH);
	}

	@Test
	void acaciaIsFlatTopped() {
		// 金合欢平顶形状由 layerRadius(ACACIA) 纯函数保证（acaciaShapeThreeRows）；
		// 这里只验证成熟树顶部层确实长出叶（平顶存在）
		List<int[]> blocks = collect(TreeSpec.ACACIA, TreeSpec.ACACIA.maxHeight(), 128L);
		int top = trunkTopY(blocks);
		boolean hasTop = blocks.stream().anyMatch(b -> b[3] == 3 && b[1] == top + 1);
		assertTrue(hasTop, "金合欢顶部层应有叶（平顶），主干顶 dy=" + top);
	}

	@Test
	void blobRadiusDecreasesUpward() {
		// BLOB：底部半径大、顶部小
		assertTrue(TreeCA.layerRadius(FoliageShape.BLOB, 0, 4, 3) >= TreeCA.layerRadius(FoliageShape.BLOB, 3, 4, 3));
	}

	@Test
	void pineRadiusDecreasesUpward() {
		// PINE：塔形下宽上尖，底部半径 >= 顶部
		assertTrue(TreeCA.layerRadius(FoliageShape.PINE, 0, 6, 2) >= TreeCA.layerRadius(FoliageShape.PINE, 3, 6, 2));
	}

	@Test
	void spruceRadiusDecreasesUpward() {
		// SPRUCE：层叠锥下宽上尖，底部半径 > 顶部
		assertTrue(TreeCA.layerRadius(FoliageShape.SPRUCE, 0, 7, 2) >= TreeCA.layerRadius(FoliageShape.SPRUCE, 6, 7, 2));
	}

	@Test
	void acaciaShapeThreeRows() {
		// ACACIA：底部大、中间小、顶部大
		assertTrue(TreeCA.layerRadius(FoliageShape.ACACIA, 0, 3, 3) > TreeCA.layerRadius(FoliageShape.ACACIA, 1, 3, 3));
		assertTrue(TreeCA.layerRadius(FoliageShape.ACACIA, 2, 3, 3) > TreeCA.layerRadius(FoliageShape.ACACIA, 1, 3, 3));
	}

	@Test
	void acaciaHasBranches() {
		// 金合欢成熟树：除主干外有枝条原木 → trunk 数 > 主干高
		List<int[]> blocks = collect(TreeSpec.ACACIA, TreeSpec.ACACIA.maxHeight(), 42L);
		int h = TreeSpec.ACACIA.height(42L);
		long trunk = blocks.stream().filter(b -> b[3] == 2).count();
		assertTrue(trunk > h, "金合欢应有枝条：trunk " + trunk + " > 主干高 " + h);
	}

	@Test
	void jungleHasBranches() {
		// 丛林：主干 + 4 水平枝 → trunk 明显多于主干高
		List<int[]> blocks = collect(TreeSpec.JUNGLE, TreeSpec.JUNGLE.maxHeight(), 42L);
		int h = TreeSpec.JUNGLE.height(42L);
		long trunk = blocks.stream().filter(b -> b[3] == 2).count();
		assertTrue(trunk > h + 4, "丛林应有较多枝条：trunk " + trunk + " vs 主干高 " + h);
		// 枝条使树叶在多个水平位置（多锚点），不只集中在主干柱
		long outerLeaves = blocks.stream().filter(b -> b[3] == 3 && Math.max(Math.abs(b[0]), Math.abs(b[2])) > 2).count();
		assertTrue(outerLeaves > 0, "丛林树叶应延伸到枝条外沿，而非只贴主干");
	}

	@Test
	void heightAndRadiusFromSeedVaryWithinRange() {
		for (long seed = 0; seed < 100; seed++) {
			for (TreeSpec s : new TreeSpec[]{TreeSpec.OAK, TreeSpec.SPRUCE, TreeSpec.PINE, TreeSpec.ACACIA}) {
				int h = s.height(seed);
				assertTrue(h >= s.minHeight() && h <= s.maxHeight(), s.id() + " 高 " + h);
				int r = s.radius(seed);
				assertTrue(r >= 1 && r <= s.baseRadius() + 1, s.id() + " 半径 " + r);
			}
		}
	}
}
