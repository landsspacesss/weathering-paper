package dev.servercontent.weathering;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TreeTrunkInferTest {

	private static Set<Long> pack(List<int[]> logs) {
		Set<Long> s = new HashSet<>();
		for (int[] p : logs) {
			s.add(TreeTrunkInfer.pack(p[0], p[1], p[2]));
		}
		return s;
	}

	@Test
	void measureLayerRadiiGroupsByHeight() {
		// 两层叶子：y=5 半径2、y=6 半径1（中心 (0,0)）
		List<int[]> leaves = new ArrayList<>();
		leaves.add(new int[]{0, 5, 0});  // r0
		leaves.add(new int[]{2, 5, 0});  // r2
		leaves.add(new int[]{1, 6, 0});  // r1
		java.util.TreeMap<Integer, Integer> radii = TreeTrunkInfer.measureLayerRadii(leaves, 0, 0);
		assertEquals(2, radii.size());
		assertEquals(2, radii.get(5), "y5 层半径应为 2");
		assertEquals(1, radii.get(6), "y6 层半径应为 1");
		assertEquals(java.util.List.of(5, 6), new java.util.ArrayList<>(radii.keySet()), "按 y 从底到顶排序");
	}

	@Test
	void foliageInferBlobLeavesAboveAnchorOnly() {
		// 橡树：树冠从锚点上方生长，树干（y<=anchor）不被覆盖
		List<int[]> anchors = List.of(new int[]{0, 5, 0});
		List<int[]> leaves = TreeTrunkInfer.foliageInfer(TreeTrunkInfer.SpeciesInfo.OAK, 5, anchors, 42L);
		assertTrue(leaves.size() > 0, "应生成树叶");
		for (int[] l : leaves) {
			assertTrue(l[1] > 5, "树叶应在锚点(树干顶)上方，树干不被覆盖，但见 y=" + l[1]);
		}
	}

	@Test
	void foliageInferRadiusScalesWithHeight() {
		// 高树冠半径 >= 矮树（高度缩放）
		List<int[]> anchors = List.of(new int[]{0, 5, 0});
		int shortTree = TreeTrunkInfer.foliageInfer(TreeTrunkInfer.SpeciesInfo.OAK, 4, anchors, 1L).size();
		int tallTree = TreeTrunkInfer.foliageInfer(TreeTrunkInfer.SpeciesInfo.OAK, 6, anchors, 1L).size();
		assertTrue(tallTree > shortTree, "高树树冠应更大：" + shortTree + " vs " + tallTree);
	}

	@Test
	void foliageInferSpruceHasZeroRadiusLayers() {
		// 云杉状态机：某些层半径 0（无叶）→ 层高 > 叶子最大层差（有空洞层）
		List<int[]> anchors = List.of(new int[]{0, 5, 0});
		List<int[]> leaves = TreeTrunkInfer.foliageInfer(TreeTrunkInfer.SpeciesInfo.SPRUCE, 7, anchors, 3L);
		int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
		java.util.Set<Integer> ys = new java.util.HashSet<>();
		for (int[] l : leaves) {
			minY = Math.min(minY, l[1]);
			maxY = Math.max(maxY, l[1]);
			ys.add(l[1]);
		}
		// 树冠高度范围（foliageHeight 缩放后）内应存在无叶层（云杉 0 半径层）
		assertTrue(maxY - minY + 1 > ys.size(), "云杉应有 0 半径层（叶层数 " + ys.size() + " < 层高 " + (maxY - minY + 1) + "）");
	}

	@Test
	void measureLayerRadiiTakesMaxPerLayer() {
		// 同层多个叶子，取最大半径
		List<int[]> leaves = new ArrayList<>();
		leaves.add(new int[]{1, 5, 0});  // r1
		leaves.add(new int[]{3, 5, 0});  // r3
		leaves.add(new int[]{0, 5, 0});  // r0
		java.util.TreeMap<Integer, Integer> radii = TreeTrunkInfer.measureLayerRadii(leaves, 0, 0);
		assertEquals(3, radii.get(5), "同层取最大半径");
	}

	@Test
	void binomialPmfPeaksAtMean() {
		// B(6, 0.5) 均值 3：k=3 概率最高
		assertTrue(TreeTrunkInfer.binomialPmf(6, 0.5, 3) > TreeTrunkInfer.binomialPmf(6, 0.5, 2));
		assertTrue(TreeTrunkInfer.binomialPmf(6, 0.5, 3) > TreeTrunkInfer.binomialPmf(6, 0.5, 4));
		// 对称
		assertEquals(TreeTrunkInfer.binomialPmf(6, 0.5, 1), TreeTrunkInfer.binomialPmf(6, 0.5, 5), 1e-9);
	}

	@Test
	void binomialPmfOutOfRangeZero() {
		assertEquals(0.0, TreeTrunkInfer.binomialPmf(4, 0.5, -1), 1e-12);
		assertEquals(0.0, TreeTrunkInfer.binomialPmf(4, 0.5, 5), 1e-12);
		assertEquals(1.0, TreeTrunkInfer.binomialPmf(0, 0.5, 0), 1e-12);
	}

	@Test
	void scanUpFindsConnectedColumnAndDiagonal() {
		// 竖直柱 + 一个斜对角(26邻)的原木
		List<int[]> logs = new ArrayList<>();
		logs.add(new int[]{0, 0, 0});
		logs.add(new int[]{0, 1, 0});
		logs.add(new int[]{0, 2, 0});
		logs.add(new int[]{1, 2, 0}); // 顶附近斜对角
		List<int[]> found = TreeTrunkInfer.scanUp(pack(logs), new int[]{0, 0, 0});
		assertEquals(4, found.size(), "应从原点扫到全部相连原木");
	}

	@Test
	void scanUpStopsWhenNoLogAbove() {
		List<int[]> logs = new ArrayList<>();
		logs.add(new int[]{0, 0, 0});
		logs.add(new int[]{0, 1, 0});
		// 上方无原木
		List<int[]> found = TreeTrunkInfer.scanUp(pack(logs), new int[]{0, 0, 0});
		assertEquals(2, found.size());
	}

	@Test
	void mainTrunkSelectsColumn() {
		// 竖直柱 + 侧枝，主干应选中心柱（每层最接近 origin）
		List<int[]> logs = new ArrayList<>();
		for (int y = 0; y < 4; y++) {
			logs.add(new int[]{0, y, 0});
		}
		logs.add(new int[]{2, 2, 0}); // 侧枝
		List<int[]> trunk = TreeTrunkInfer.mainTrunk(logs, 0, 0);
		assertEquals(4, trunk.size());
		for (int[] p : trunk) {
			assertEquals(0, p[0], "主干应在 x=0");
			assertEquals(0, p[2], "主干应在 z=0");
		}
	}

	@Test
	void growSimNonForkReachesMatureHeight() {
		// 橡树：从 1 格长到 minH(4)，不分叉，每步 +1
		List<int[]> trunk = new ArrayList<>();
		trunk.add(new int[]{0, 0, 0});
		List<TreeTrunkInfer.StepResult> r = TreeTrunkInfer.growSim(TreeTrunkInfer.SpeciesInfo.OAK, trunk, 6, 42L);
		// 前 3 步生长到 4，之后成熟忽略
		assertTrue(r.get(0).height() == 2);
		assertEquals(4, r.get(2).height(), "第3步应到高度4");
		assertEquals(4, r.get(5).height(), "成熟后保持高度4");
		for (TreeTrunkInfer.StepResult sr : r) {
			assertFalse(sr.forked(), "橡树不分叉");
			assertEquals(1, sr.anchors().size(), "非分叉只有主干顶一个锚点");
		}
	}

	@Test
	void growSimAcaciaForksInForkRange() {
		// 金合欢：分叉区间相对 H=9 顶往下 3~6 → 绝对高度 3~6。播种使分叉大概率发生
		List<int[]> trunk = new ArrayList<>();
		trunk.add(new int[]{0, 0, 0});
		boolean anyFork = false;
		for (long seed = 0; seed < 50 && !anyFork; seed++) {
			List<TreeTrunkInfer.StepResult> r = TreeTrunkInfer.growSim(TreeTrunkInfer.SpeciesInfo.ACACIA, trunk, 8, seed);
			for (TreeTrunkInfer.StepResult sr : r) {
				if (sr.forked()) {
					anyFork = true;
					break;
				}
			}
		}
		assertTrue(anyFork, "金合欢在分叉区间内应能分叉");
	}

	@Test
	void growSimForkAddsBranchEndAnchors() {
		// 某 seed 分叉后，锚点应 > 1（主干顶 + 分支末端）
		List<int[]> trunk = new ArrayList<>();
		trunk.add(new int[]{0, 0, 0});
		for (long seed = 0; seed < 100; seed++) {
			List<TreeTrunkInfer.StepResult> r = TreeTrunkInfer.growSim(TreeTrunkInfer.SpeciesInfo.ACACIA, trunk, 8, seed);
			for (TreeTrunkInfer.StepResult sr : r) {
				if (sr.forked()) {
					assertTrue(sr.anchors().size() >= 3, "分叉后应有主干顶+2分支末端 3 个锚点，实际 " + sr.anchors().size());
					return;
				}
			}
		}
		fail("100 个 seed 都未分叉，无法验证分叉锚点");
	}
}
