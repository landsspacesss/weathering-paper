package dev.servercontent.weathering;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * 树干推理引擎（纯逻辑，不更新方块）。给定一个原木位置集合 + 一根原木原点：
 * 向上逐层扫描 3×3×3（26 邻含对角）识别一个完整树干，再依据<b>原版数据</b>
 * （正常高度区间、分叉区间、平均分叉高度）做生长/分叉推理：
 * 树干高度已在正常区间 → 成熟忽略；未成熟 → 向上生长，每个新高度用二项分布
 * pmf 概率决定是否分叉；分叉则在顶端 3×3 随机选 2 个位置长出分支。
 * 所有末端（主干顶 + 每个分叉末端）= 未来叶子推理的锚点。
 * 不依赖位置哈希 seed —— 直接对世界里的原版树推理（可接管原版树）。
 */
public final class TreeTrunkInfer {
	private TreeTrunkInfer() {
	}

	/** 原版树种数据（从 vanilla configured_feature / trunk_placer 源码提取）。
	 *  分叉区间相对树干顶往下；foliage 为树冠形状/厚度/基础半径（foliageHeight 随高度缩放）。 */
	public record SpeciesInfo(String id, int minH, int maxH, boolean forks, int forkLo, int forkHi, double forkMean,
			FoliageShape foliageShape, int foliageHeight, int baseRadius) {
		public static final SpeciesInfo OAK = new SpeciesInfo("oak", 4, 6, false, 0, 0, 0, FoliageShape.BLOB, 3, 2);
		public static final SpeciesInfo BIRCH = new SpeciesInfo("birch", 5, 7, false, 0, 0, 0, FoliageShape.BLOB, 3, 2);
		public static final SpeciesInfo SPRUCE = new SpeciesInfo("spruce", 5, 8, false, 0, 0, 0, FoliageShape.SPRUCE, 7, 2);
		public static final SpeciesInfo PINE = new SpeciesInfo("pine", 6, 10, false, 0, 0, 0, FoliageShape.PINE, 3, 1);
		public static final SpeciesInfo JUNGLE = new SpeciesInfo("jungle", 4, 12, false, 0, 0, 0, FoliageShape.BLOB, 3, 2);
		/** 金合欢：forking，分叉 3~6、均值 4。 */
		public static final SpeciesInfo ACACIA = new SpeciesInfo("acacia", 5, 9, true, 3, 6, 4.0, FoliageShape.ACACIA, 3, 2);
		/** 深色橡木：分支从树顶往下 2~4。 */
		public static final SpeciesInfo DARK_OAK = new SpeciesInfo("dark_oak", 6, 9, true, 2, 4, 3.0, FoliageShape.BLOB, 4, 2);
		/** 樱花：分叉 4~5，平顶大冠。 */
		public static final SpeciesInfo CHERRY = new SpeciesInfo("cherry", 7, 8, true, 4, 5, 4.5, FoliageShape.ACACIA, 5, 4);

		/** 按 id 查找（命令用），找不到返回 null。 */
		public static SpeciesInfo byId(String id) {
			for (SpeciesInfo s : new SpeciesInfo[]{OAK, BIRCH, SPRUCE, PINE, JUNGLE, ACACIA, DARK_OAK, CHERRY}) {
				if (s.id().equalsIgnoreCase(id)) {
					return s;
				}
			}
			return null;
		}
	}

	/** 一次推理的结果：新增的原木 + 所有叶子锚点（末端）。 */
	public record StepResult(List<int[]> added, List<int[]> anchors, boolean forked, int height) {
	}

	/** 二项分布 pmf：P(X=k) = C(n,k) p^k (1-p)^(n-k)。k 越接近 np 峰值越高。 */
	public static double binomialPmf(int n, double p, int k) {
		if (k < 0 || k > n) {
			return 0.0;
		}
		if (n == 0) {
			return k == 0 ? 1.0 : 0.0;
		}
		double log = logChoose(n, k) + k * Math.log(p) + (n - k) * Math.log(1 - p);
		return Math.exp(log);
	}

	private static double logChoose(int n, int k) {
		double log = 0.0;
		for (int i = 1; i <= k; i++) {
			log += Math.log(n - k + i) - Math.log(i);
		}
		return log;
	}

	/** 向上扫描 3×3×3（26 邻，含对角）识别一个完整树干（从 origin 开始，主要向上）。 */
	public static List<int[]> scanUp(Set<Long> logs, int[] origin) {
		List<int[]> found = new ArrayList<>();
		Deque<int[]> queue = new ArrayDeque<>();
		Set<Long> visited = new HashSet<>();
		queue.add(origin);
		visited.add(pack(origin[0], origin[1], origin[2]));
		while (!queue.isEmpty()) {
			int[] cur = queue.poll();
			found.add(cur);
			for (int dy = 0; dy <= 1; dy++) {
				for (int dx = -1; dx <= 1; dx++) {
					for (int dz = -1; dz <= 1; dz++) {
						if (dx == 0 && dz == 0 && dy == 0) {
							continue;
						}
						long key = pack(cur[0] + dx, cur[1] + dy, cur[2] + dz);
						if (logs.contains(key) && visited.add(key)) {
							queue.add(new int[]{cur[0] + dx, cur[1] + dy, cur[2] + dz});
						}
					}
				}
			}
		}
		return found;
	}

	/** 从已扫描的树干识别主干：从最低原木向上，每层选最接近 origin (x,z) 的原木，连成主干。返回主干格（从底到顶）。 */
	public static List<int[]> mainTrunk(List<int[]> logs, int originX, int originZ) {
		Map<Integer, List<int[]>> byY = new HashMap<>();
		for (int[] p : logs) {
			byY.computeIfAbsent(p[1], k -> new ArrayList<>()).add(p);
		}
		List<Integer> ys = new ArrayList<>(byY.keySet());
		ys.sort(Integer::compareTo);
		List<int[]> trunk = new ArrayList<>();
		int cx = originX, cz = originZ;
		for (int y : ys) {
			List<int[]> layer = byY.get(y);
			int[] best = layer.get(0);
			int bestD = dist(best[0], best[2], cx, cz);
			for (int[] p : layer) {
				int d = dist(p[0], p[2], cx, cz);
				if (d < bestD) {
					best = p;
					bestD = d;
				}
			}
			trunk.add(best);
			cx = best[0];
			cz = best[2];
		}
		return trunk;
	}

	private static int dist(int x1, int z1, int x2, int z2) {
		return (x1 - x2) * (x1 - x2) + (z1 - z2) * (z1 - z2);
	}

	/** 跑 N 步生长推理。主干从传入的 trunk（底到顶）逐层向上长；分叉在顶端 3×3 随机 2 位置长分支，分支末端 = 叶子锚点。
	 *  返回每步（新增原木 + 叶子锚点 + 是否分叉 + 当前高度）。纯逻辑，不更新方块。 */
	public static List<StepResult> growSim(SpeciesInfo info, List<int[]> trunk, int steps, long seed) {
		Random rng = new Random(seed);
		List<int[]> trunkLogs = new ArrayList<>(trunk); // 主干（底到顶，含逐步长高）
		List<int[]> anchors = new ArrayList<>();        // 叶子锚点（分叉末端）
		List<StepResult> results = new ArrayList<>();
		for (int s = 0; s < steps; s++) {
			int h = height(trunkLogs);
			List<int[]> curAnchors = new ArrayList<>(anchors);
			curAnchors.add(0, trunkTop(trunkLogs)); // 主干顶始终是锚点
			if (h >= info.minH()) {
				// 成熟：忽略生长，不再新增
				results.add(new StepResult(new ArrayList<>(), curAnchors, false, h));
				continue;
			}
			// 长高一格：主干顶正上方
			int[] top = trunkTop(trunkLogs);
			int[] newTop = {top[0], top[1] + 1, top[2]};
			trunkLogs.add(newTop);
			List<int[]> added = new ArrayList<>();
			added.add(newTop);
			boolean forked = false;
			// 分叉判断：新高度落在分叉区间（相对正常高度 H 的顶部往下），用该高度二项分布 pmf 概率
			int H = info.maxH();
			if (info.forks() && h + 1 >= H - info.forkHi() && h + 1 <= H - info.forkLo()) {
				int k = (h + 1) - (H - info.forkHi());
				int n = Math.max(1, info.forkHi() - info.forkLo());
				double p = (info.forkMean() - info.forkLo()) / (double) n;
				if (rng.nextDouble() < binomialPmf(n, p, k)) {
					forked = true;
					// 在顶端 3×3 区域随机选 2 个位置长分支，分支末端（上方 1 格）= 叶子锚点
					List<int[]> candidates = new ArrayList<>();
					for (int dx = -1; dx <= 1; dx++) {
						for (int dz = -1; dz <= 1; dz++) {
							if (dx == 0 && dz == 0) {
								continue;
							}
							candidates.add(new int[]{newTop[0] + dx, newTop[1], newTop[2] + dz});
						}
					}
					java.util.Collections.shuffle(candidates, rng);
					for (int i = 0; i < 2 && i < candidates.size(); i++) {
						int[] c = candidates.get(i);
						added.add(c);
						anchors.add(new int[]{c[0], c[1] + 1, c[2]});
					}
				}
			}
			curAnchors = new ArrayList<>(anchors);
			curAnchors.add(0, trunkTop(trunkLogs));
			results.add(new StepResult(added, curAnchors, forked, h + 1));
		}
		return results;
	}

	private static int height(List<int[]> logs) {
		int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
		for (int[] p : logs) {
			min = Math.min(min, p[1]);
			max = Math.max(max, p[1]);
		}
		return max - min + 1;
	}

	private static int[] trunkTop(List<int[]> logs) {
		int[] top = logs.get(0);
		for (int[] p : logs) {
			if (p[1] > top[1]) {
				top = p;
			}
		}
		return top;
	}

	public static long pack(int x, int y, int z) {
		return (x * 4096L + y) * 4096L + z;
	}

	/** 从树冠树叶测<b>每层半径</b>（该层叶子到中心 (cx,cz) 的最大欧氏水平距离）。
	 *  返回 {@code TreeMap<y, radius>}（key 按 y 从小到大，即从树冠底到顶）。
	 *  任意树种通用：按高度分层，每层取最大半径。 */
	public static java.util.TreeMap<Integer, Integer> measureLayerRadii(List<int[]> leaves, int cx, int cz) {
		java.util.TreeMap<Integer, Integer> radii = new java.util.TreeMap<>();
		for (int[] l : leaves) {
			if (l.length < 3) {
				continue;
			}
			int r = (int) Math.round(Math.hypot(l[0] - cx, l[2] - cz));
			radii.merge(l[1], r, Math::max);
		}
		return radii;
	}

	/** 层内水平扩散概率（随机稀疏，制造不规则缺口）。 */
	private static final double H_PROB = 0.72;

	/**
	 * 叶子推理：从树干/分叉末端（锚点）生成树冠。<b>高度决定树冠参数</b>——
	 * 半径/厚度随树高缩放；每层半径由各树种 shape 决定（blob 公式 / 云杉状态机 / 金合欢平顶）；
	 * 层内扩散铺叶。树冠从锚点（树干顶）<b>上方</b>生长 → 树干不被覆盖。
	 * 返回树叶位置（绝对坐标）。云杉 radius 0 的层跳过（无叶）。
	 */
	public static List<int[]> foliageInfer(SpeciesInfo info, int treeHeight, List<int[]> anchors, long seed) {
		List<int[]> leaves = new ArrayList<>();
		double scale = Math.min(1.0, (double) treeHeight / info.maxH());
		int radius = Math.max(1, (int) Math.round(info.baseRadius() * scale));
		int height = Math.max(1, (int) Math.round(info.foliageHeight() * scale));
		Random rng = new Random(seed);
		for (int[] anchor : anchors) {
			int cx = anchor[0], cz = anchor[2], baseY = anchor[1];
			// 云杉半径状态机（每层递增/重置 → 层叠锥；某些层 radius 0 = 无叶）
			int current = rng.nextInt(2), maxR = 1, minR = 0;
			for (int yo = 0; yo < height; yo++) {
				int layerR;
				if (info.foliageShape() == FoliageShape.SPRUCE) {
					layerR = current;
					if (current >= maxR) {
						current = minR;
						minR = 1;
						maxR = Math.min(maxR + 1, radius);
					} else {
						current++;
					}
				} else {
					layerR = layerRadius(info.foliageShape(), yo, radius);
				}
				if (layerR <= 0) {
					continue; // 云杉 radius 0 层：无叶
				}
				int y = baseY + yo + 1; // 锚点(树干顶)上方，树干不被覆盖
				spreadLayer(leaves, cx, y, cz, layerR, rng);
			}
		}
		return leaves;
	}

	/** 各形状每层半径（yo 从锚点往上，0=底）。 */
	static int layerRadius(FoliageShape shape, int yo, int radius) {
		switch (shape) {
			case BLOB:
			case PINE:
				return Math.max(1, radius - yo / 2); // 底大往上收（圆球/塔）
			case ACACIA:
				if (yo == 0) {
					return radius;
				}
				if (yo == 1) {
					return Math.max(1, radius - 1);
				}
				return radius; // 平顶：底大、中收、顶大
			case SPRUCE:
				return 0; // 由状态机在 foliageInfer 处理
			default:
				return radius;
		}
	}

	/** 铺一层树冠：从中心扩散到半径 R（圆约束），H_PROB 稀疏制造不规则。 */
	static void spreadLayer(List<int[]> leaves, int cx, int y, int cz, int R, Random rng) {
		Deque<int[]> queue = new ArrayDeque<>();
		Set<Long> added = new HashSet<>();
		added.add(pack(cx, y, cz));
		queue.add(new int[]{cx, y, cz});
		leaves.add(new int[]{cx, y, cz});
		while (!queue.isEmpty()) {
			int[] cur = queue.poll();
			for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
				int nx = cur[0] + d[0], nz = cur[2] + d[1];
				long key = pack(nx, y, nz);
				if (added.contains(key)) {
					continue;
				}
				if (Math.hypot(nx - cx, nz - cz) > R) {
					continue; // 半径约束（圆）
				}
				if (rng.nextDouble() < H_PROB) {
					added.add(key);
					queue.add(new int[]{nx, y, nz});
					leaves.add(new int[]{nx, y, nz});
				}
			}
		}
	}
}
