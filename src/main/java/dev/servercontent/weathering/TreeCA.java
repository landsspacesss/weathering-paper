package dev.servercontent.weathering;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 树生成引擎（层放置 + 层内扩散）。借鉴 MC 原版 {@code foliageplacers} 的层模型：
 * 树冠 = 一叠水平层，每层一个目标半径（由 {@link FoliageShape} 状态机决定）→ 形状可控（blob/锥/塔/平顶）。
 * 但每层不是确定性圆环，而是<b>从中心扩散</b>铺叶（H_PROB 稀疏）→ 保留随机不规则。
 * 每种树 = 一张 {@link TreeSpec} 表，引擎不重写。
 *
 * 生长 = 追加层：{@code treeAtStage(spec, stage, seed)} 生成到指定 stage，stage 只截断到前几层，
 * 同一棵树不同 stage 形状一致（支持从任意状态继续生长）。
 */
public final class TreeCA {
	public static final int AIR = 0;
	public static final int TRUNK = 2;
	public static final int LEAF = 3;

	/** 层内水平扩散概率（随机稀疏，制造不规则缺口）。 */
	private static final double H_PROB = 0.72;
	/** 树冠厚度：从顶层往下保留的叶层数，更低的叶在 CA 结束后直接去掉（树干裸露、无残留）。
	 *  足够大以容纳锥形（云杉）树冠，同时让矮冠树/小树树干下端裸露。 */
	private static final int THICKNESS = 6;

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

	/** 该树冠层（yo: 0=最底，向顶递增）的目标半径。由 shape 状态机决定整体形状。 */
	static int layerRadius(FoliageShape shape, int yo, int foliageHeight, int baseRadius) {
		// fromTop = 0 顶、越大越往下（底部）；锥形类从顶算 → 底部宽、顶部尖
		int fromTop = foliageHeight - 1 - yo;
		switch (shape) {
			case BLOB:
				// 底部半径大、顶部小 → 圆 blob
				return Math.max(1, baseRadius - yo / 2);
			case SPRUCE:
				// 层叠锥：底部(fromTop大)半径大、顶部小；每 2 层 reset → 一层层塔
				int cycleMax = Math.min(1 + fromTop / 2, baseRadius);
				return (fromTop % 2 == 0) ? Math.max(1, cycleMax) : Math.max(1, cycleMax - 1);
			case PINE:
				// 塔形：底部宽、顶部尖
				return Math.max(1, Math.min(baseRadius, 1 + fromTop / 2));
			case ACACIA:
				// 平顶伞：底部大、中间小、顶部大
				if (yo == 0) {
					return baseRadius;
				}
				if (yo == 1) {
					return Math.max(1, baseRadius - 1);
				}
				return baseRadius;
			default:
				return baseRadius;
		}
	}

	/** 该 shape 所有层中可能的最大半径（用于 grid 尺寸）。 */
	static int maxLayerRadius(FoliageShape shape, int foliageHeight, int baseRadius) {
		int max = 0;
		for (int yo = 0; yo < foliageHeight; yo++) {
			max = Math.max(max, layerRadius(shape, yo, foliageHeight, baseRadius));
		}
		return Math.max(1, max);
	}

	/** 生成一棵树到指定生长阶段。seed 决定每棵形态。
	 *  生长 = 整体缩放（扩散式从小变大）：stage 决定生长系数 grow，树干高、树冠层数、每层半径
	 *  都按 grow 同步放大 → 幼苗是缩小版小树，连续胀大到成熟。
	 *  多锚点：主干顶 + 每个枝条顶各长一个小树冠（分叉树如金合欢/丛林）。 */
	public static Grid treeAtStage(TreeSpec spec, int stage, long seed) {
		int maxH = spec.height(seed);
		int baseR = spec.radius(seed);
		int fullLayers = spec.foliageHeight();
		double grow = (double) Math.min(stage, maxH) / maxH;
		int h = Math.max(1, (int) Math.round(maxH * grow));
		BranchSpec br = spec.branch();
		int maxExtent = (br == null) ? 0 : br.length(); // 枝条水平最大范围
		int maxR = maxLayerRadius(spec.shape(), fullLayers, baseR);
		int span = 2 * (maxR + maxExtent + 1) + 3;
		int height = h + fullLayers + 3;
		Grid g = new Grid(span, height, span);
		int c = span / 2; // 对称中心（= maxR+maxExtent+1，整数除法），collect 用 g.sx/2 与之对齐
		for (int x = 0; x < span; x++) {
			for (int z = 0; z < span; z++) {
				g.set(x, 0, z, new Cell(TRUNK, 0)); // 地面占位
			}
		}
		for (int y = 1; y <= h; y++) {
			g.set(c, y, c, new Cell(TRUNK, y)); // 主干竖直柱
		}
		// 主干延伸进树冠（树冠内有原木贯穿，叶子中间不空、不空心）
		for (int y = h + 1; y <= h + 2; y++) {
			g.set(c, y, c, new Cell(TRUNK, 0));
		}
		// 主树冠：从树干顶上方往上铺层（yo=0 底最大、往上收 → 圆顶，不平），半径 grow² → 叶子增长滞后于树干。
		// 铺完后按树冠厚度裁剪：只保留从顶层往下 THICKNESS 层，更低的叶去掉 → 树干裸露、无残留、不断节。
		int mainLayers = Math.max(1, (int) Math.round(fullLayers * grow));
		int crownBottom = h + 1;
		int treeTop = crownBottom + mainLayers - 1;
		for (int yo = 0; yo < mainLayers; yo++) {
			int y = crownBottom + yo; // 从底部(树干顶上方)往上
			if (y >= g.sy) {
				continue;
			}
			int targetR = layerRadius(spec.shape(), yo, mainLayers, baseR); // yo=0 底最大，往上收 → 圆顶
			int layerR = Math.max(1, (int) Math.round(targetR * grow * grow));
			spreadLayer(g, c, y, c, layerR, new Random(seed * 31L + yo));
		}
		int keepBottom = Math.max(crownBottom, treeTop - THICKNESS + 1);
		for (int y = crownBottom; y < keepBottom; y++) {
			for (int x = 0; x < span; x++) {
				for (int z = 0; z < span; z++) {
					if (g.at(x, y, z).type() == LEAF) {
						g.set(x, y, z, new Cell(AIR, 0));
					}
				}
			}
		}
		// 枝条（分叉树，grow 足够高才分叉）
		if (br != null && grow >= 0.5) {
			int startY = Math.max(1, Math.min(h, (int) Math.round(h * br.startFraction())));
			int branchLen = Math.max(1, (int) Math.round(br.length() * grow));
			Random jitter = new Random(seed * 7 + 3);
			for (int i = 0; i < br.count(); i++) {
				double ang = i * 2.0 * Math.PI / br.count() + (jitter.nextDouble() - 0.5) * 0.6;
				double dxDir = Math.cos(ang), dzDir = Math.sin(ang);
				int bx = c, bz = c, by = startY;
				for (int s = 1; s <= branchLen; s++) {
					bx = c + (int) Math.round(dxDir * s);
					bz = c + (int) Math.round(dzDir * s);
					by = br.horizontal() ? startY + Math.max(0, s - branchLen + 1) : startY + s;
					if (bx > 0 && bx < g.sx && by > 0 && by < g.sy && bz > 0 && bz < g.sz) {
						g.set(bx, by, bz, new Cell(TRUNK, 0));
					}
				}
				if (by > 0 && by < g.sy - 1) {
					growCanopy(g, bx, bz, by + 1, br.crownLayers(), br.crownLayers(),
						br.crownRadius(), grow, spec.shape(), seed * 31L + i + 1);
				}
			}
		}
		// CA 结束：把树最顶端的方块换成叶子（柱子顶端是叶、圆润收顶，不露原木尖）
		int topY = -1, topX = 0, topZ = 0;
		for (int x = 0; x < span; x++) {
			for (int z = 0; z < span; z++) {
				for (int y = height - 1; y >= 1; y--) {
					if (g.at(x, y, z).type() != AIR) {
						if (y > topY) {
							topY = y;
							topX = x;
							topZ = z;
						}
						break;
					}
				}
			}
		}
		if (topY >= 1) {
			g.set(topX, topY, topZ, new Cell(LEAF, 0));
		}
		return g;
	}

	/** 在锚点 (cx,cz) 从 topY 往下长一个树冠（树干贯穿树冠）。baseLayers 算形状，actLayers 是实际放置层数（生长截断）。 */
	private static void growCanopy(Grid g, int cx, int cz, int topY, int baseLayers, int actLayers,
			int baseRadius, double grow, FoliageShape shape, long seed) {
		int bottom = Math.max(1, topY - actLayers + 1);
		for (int yo = 0; yo < actLayers; yo++) {
			int y = bottom + yo;
			if (y <= 0 || y >= g.sy) {
				continue;
			}
			int targetR = layerRadius(shape, yo, baseLayers, baseRadius);
			int layerR = Math.max(1, (int) Math.round(targetR * grow));
			spreadLayer(g, cx, y, cz, layerR, new Random(seed * 31L + yo));
		}
	}

	/** 铺一层树冠：从中心扩散到半径 R（圆形约束），H_PROB 稀疏制造不规则。中心若是树干格则保留（树干贯穿树冠）。 */
	private static void spreadLayer(Grid g, int cx, int y, int cz, int R, Random rng) {
		ArrayDeque<int[]> frontier = new ArrayDeque<>();
		if (g.at(cx, y, cz).type() == AIR) {
			g.set(cx, y, cz, new Cell(LEAF, 0)); // 树干上不盖叶，从树干边缘往外扩散
		}
		frontier.add(new int[]{cx, y, cz});
		int r2 = R * R;
		while (!frontier.isEmpty()) {
			int[] cur = frontier.poll();
			for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
				int nx = cur[0] + d[0];
				int nz = cur[2] + d[1];
				if (nx < 0 || nx >= g.sx || nz < 0 || nz >= g.sz) {
					continue;
				}
				int dx = nx - cx;
				int dz = nz - cz;
				if (dx * dx + dz * dz > r2) {
					continue; // 半径约束（圆）
				}
				if (g.at(nx, y, nz).type() != AIR) {
					continue;
				}
				if (rng.nextDouble() < H_PROB) {
					g.set(nx, y, nz, new Cell(LEAF, 0));
					frontier.add(new int[]{nx, y, nz});
				}
			}
		}
	}

	public static List<int[]> collect(Grid g, int seedX, int seedY, int seedZ) {
		List<int[]> out = new ArrayList<>();
		for (int x = 0; x < g.sx; x++) {
			for (int y = 0; y < g.sy; y++) {
				for (int z = 0; z < g.sz; z++) {
					Cell c = g.at(x, y, z);
					if (c.type() == TRUNK && y > 0) { // 主干 + 枝条原木（y=0 地面占位除外）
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
