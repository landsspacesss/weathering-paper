package dev.servercontent.weathering;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * 树的元胞自动机（橡树）。树冠用<b>纯扩散/传播模型</b>：
 * 第一片叶长在树干顶上 → 每次生长，把概率应用到当前所有叶子的<b>面相邻</b>格 →
 * 继续往外扩散。竖直传播概率比水平略低 → 树冠自然更宽、略扁、不规则（形态由概率涌现，无预定义形状）。
 *
 * 生长阶段=传播代数：stage=1 长 1 圈（幼苗小冠），stage=N 长 N 圈（成树大冠）。
 */
public final class TreeCA {
	public static final int AIR = 0;
	public static final int TRUNK = 2;
	public static final int LEAF = 3;

	private static final int[][] DIRS = {
		{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

	/** 水平传播概率（自然扩散区间 → 树冠不规则、不同 seed 树形不同）。 */
	private static final double H_PROB = 0.70;
	/** 竖直传播概率（低于水平 → 树冠更宽、略扁）。 */
	private static final double V_PROB = 0.50;
	/** 最小树叶数（扩散太稀疏时兜底，防退化只剩 1 叶）。 */
	private static final int MIN_LEAVES = 6;
	/** 叶最少扇区的概率加成（提高，更均匀、更不圆）。 */
	private static final double OCTANT_BOOST = 1.9;
	/** 空扇区（0 叶）的加成（更高，保证从相邻叶子进入、不出现整片空缺）。 */
	private static final double EMPTY_BOOST = 2.8;

	private TreeCA() {
	}

	public record Cell(int type, int grow) {
	}

	public static final class Grid {
		public final int sx, sy, sz;
		private final Cell[] cells;

		public Grid(int sx, int sy, int sz) {
			this.sx = sx;
			this.sy = sy;
			this.sz = sz;
			this.cells = new Cell[sx * sy * sz];
			for (int i = 0; i < cells.length; i++) {
				cells[i] = new Cell(AIR, 0);
			}
		}

		public Cell at(int x, int y, int z) {
			return cells[idx(x, y, z)];
		}

		public void set(int x, int y, int z, Cell c) {
			cells[idx(x, y, z)] = c;
		}

		private int idx(int x, int y, int z) {
			return (x * sy + y) * sz + z;
		}
	}

	/** 生成一棵橡树在指定生长阶段（stage=树干高度=树冠传播代数）。seed 决定形态。 */
	public static Grid treeAtStage(int stage, int maxHeight, int canopyRadius, long seed) {
		int h = Math.max(1, Math.min(stage, maxHeight));
		// 传播代数 = stage-1：stage1 只放起点叶，之后每阶段扩散一圈；cap 5 → 树冠长到阶段6
		int gen = Math.max(0, Math.min(stage - 1, 5));
		int span = 2 * gen + 3;
		int height = h + 2 * gen + 3;
		Grid g = new Grid(span, height, span);
		int c = gen + 1;
		for (int x = 0; x < span; x++) {
			for (int z = 0; z < span; z++) {
				g.set(x, 0, z, new Cell(TRUNK, 0)); // 地面占位
			}
		}
		for (int y = 1; y <= h; y++) {
			g.set(c, y, c, new Cell(TRUNK, y)); // 树干
		}
		growCanopy(g, c, h, gen, new Random(seed));
		return g;
	}

	/** 纯扩散树冠：第一片叶在树干顶上方，每代把概率应用到当前叶子的面相邻格，竖直概率略低。 */
	private static void growCanopy(Grid g, int c, int h, int generations, Random rng) {
		Set<Long> added = new HashSet<>();
		ArrayDeque<int[]> frontier = new ArrayDeque<>();
		g.set(c, h + 1, c, new Cell(LEAF, 0)); // 第一片叶（树干顶上方）
		added.add(pack(c, h + 1, c));
		frontier.add(new int[]{c, h + 1, c});
		int[] qcount = new int[8]; // 八扇区叶数（围绕原木柱的 8 个水平方位）
		qcount[sector(c, c, c)]++;
		for (int gen = 0; gen < generations; gen++) {
			// 每代找叶数最少的扇区，本代对其提高概率（平衡八方位，更不圆）
			int minQ = 0;
			for (int q = 1; q < 8; q++) {
				if (qcount[q] < qcount[minQ]) {
					minQ = q;
				}
			}
			ArrayDeque<int[]> next = new ArrayDeque<>();
			while (!frontier.isEmpty()) {
				int[] cur = frontier.poll();
				for (int[] d : DIRS) {
					int nx = cur[0] + d[0], ny = cur[1] + d[1], nz = cur[2] + d[2];
					if (nx < 0 || nx >= g.sx || ny <= 0 || ny >= g.sy || nz < 0 || nz >= g.sz) {
						continue;
					}
					if (added.contains(pack(nx, ny, nz))) {
						continue;
					}
					if (nx == c && nz == c && ny <= h) {
						continue; // 不覆盖树干
					}
					if (ny < h) {
						continue; // 树冠不往下长（保持在树顶及以上，不累积低位叶）
					}
					// 竖直传播概率略低 → 树冠更宽、略扁
					double p = (d[1] != 0) ? V_PROB : H_PROB;
					// xz 越接近原木柱概率略低（近柱 0.7x，边缘 1.0x）→ 树冠稍微变方
					double axisDist = Math.sqrt((nx - c) * (nx - c) + (nz - c) * (nz - c));
					double edge = Math.min(1.0, axisDist / Math.max(1.0, generations));
					p *= 0.7 + 0.3 * edge;
					// 叶最少扇区提高概率 → 树冠八方位更均匀（保持随机但对称）；空扇区更高加成保证进入
					if (sector(nx, nz, c) == minQ) {
						p *= (qcount[minQ] == 0) ? EMPTY_BOOST : OCTANT_BOOST;
					}
					if (rng.nextDouble() < p) {
						g.set(nx, ny, nz, new Cell(LEAF, 0));
						added.add(pack(nx, ny, nz));
						qcount[sector(nx, nz, c)]++;
						next.add(new int[]{nx, ny, nz});
					}
				}
			}
			// 空扇区兜底：保证每个空扇区被从相邻叶子种入一片叶（八方位都被覆盖，强平衡）
			for (int s = 0; s < 8; s++) {
				if (qcount[s] > 0) {
					continue;
				}
				outer:
				for (int x = 0; x < g.sx; x++) {
					for (int y = 0; y < g.sy; y++) {
						for (int z = 0; z < g.sz; z++) {
							if (g.at(x, y, z).type() != LEAF) {
								continue;
							}
							for (int[] d : DIRS) {
								int nx = x + d[0], ny = y + d[1], nz = z + d[2];
								if (nx < 0 || nx >= g.sx || ny < 0 || ny >= g.sy || nz < 0 || nz >= g.sz) {
									continue;
								}
								if (added.contains(pack(nx, ny, nz))) {
									continue;
								}
								if (nx == c && nz == c && ny <= h) {
									continue;
								}
								if (ny < h) {
									continue;
								}
								if (sector(nx, nz, c) == s) {
									g.set(nx, ny, nz, new Cell(LEAF, 0));
									added.add(pack(nx, ny, nz));
									qcount[s]++;
									next.add(new int[]{nx, ny, nz});
									break outer;
								}
							}
						}
					}
				}
			}
			frontier = next;
		}
		// 兜底：扩散太稀疏时保证至少 MIN_LEAVES 片叶（在种子叶周围补最小团，防退化只剩 1 叶）
		int leaves = 0;
		for (int x = 0; x < g.sx; x++) {
			for (int y = 0; y < g.sy; y++) {
				for (int z = 0; z < g.sz; z++) {
					if (g.at(x, y, z).type() == LEAF) {
						leaves++;
					}
				}
			}
		}
		// 幼苗(stage1, gen=0)保持正好起点 1 叶；非幼苗阶段才兜底防退化
		if (generations > 0 && leaves < MIN_LEAVES) {
			for (int[] d : DIRS) {
				int nx = c + d[0], ny = h + 1 + d[1], nz = c + d[2];
				if (nx >= 0 && nx < g.sx && ny >= h && ny < g.sy && nz >= 0 && nz < g.sz) {
					g.set(nx, ny, nz, new Cell(LEAF, 0));
				}
			}
		}
	}

	/** 围绕原木柱(c,c)把水平面分 8 个扇区（45° 一方位），中心=接触叶子的最高原木的 xz。 */
	private static int sector(int nx, int nz, int c) {
		double ang = Math.toDegrees(Math.atan2(nz - c, nx - c));
		if (ang < 0) {
			ang += 360;
		}
		return (int) (ang / 45.0) % 8;
	}

	private static long pack(int x, int y, int z) {
		return (x * 4096L + y) * 4096L + z;
	}

	public static List<int[]> collect(Grid g, int seedX, int seedY, int seedZ) {
		List<int[]> out = new ArrayList<>();
		for (int x = 0; x < g.sx; x++) {
			for (int y = 0; y < g.sy; y++) {
				for (int z = 0; z < g.sz; z++) {
					Cell c = g.at(x, y, z);
					if (c.type() == TRUNK && y > 0 && c.grow() > 0) {
						out.add(new int[]{x - seedX, y - seedY, z - seedZ, 2, c.grow()});
					} else if (c.type() == LEAF) {
						out.add(new int[]{x - seedX, y - seedY, z - seedZ, 3, 0});
					}
				}
			}
		}
		return out;
	}
}
