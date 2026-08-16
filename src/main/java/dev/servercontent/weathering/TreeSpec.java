package dev.servercontent.weathering;

/**
 * 树种形态（每树一张表）。树冠 = 一叠层，每层一个目标半径（由 {@link FoliageShape} 决定），
 * 层内扩散铺叶（保留随机不规则）。新增树种 = 加一条 TreeSpec 常量，不碰引擎。
 * 材质用字符串（非 org.bukkit.Material）保持纯 JUnit 可测。
 */
public record TreeSpec(
		String id,
		int minHeight,
		int maxHeight,
		int baseRadius,
		FoliageShape shape,
		int foliageHeight,
		String trunkMaterial,
		String leafMaterial) {

	/** 从 seed 决定该树的具体树高（范围内，每棵不同）。 */
	public int height(long seed) {
		return minHeight + (int) (Math.abs(seed) % (maxHeight - minHeight + 1));
	}

	/** 从 seed 决定树冠基础半径（±1 浮动）。 */
	public int radius(long seed) {
		return Math.max(1, baseRadius + (int) ((Math.abs(seed) >>> 7) % 2));
	}

	public static final TreeSpec OAK = new TreeSpec("oak", 5, 7, 3, FoliageShape.BLOB, 4, "oak_log", "oak_leaves");
	public static final TreeSpec BIRCH = new TreeSpec("birch", 5, 7, 2, FoliageShape.BLOB, 3, "birch_log", "birch_leaves");
	public static final TreeSpec SPRUCE = new TreeSpec("spruce", 7, 10, 2, FoliageShape.SPRUCE, 7, "spruce_log", "spruce_leaves");
	public static final TreeSpec PINE = new TreeSpec("pine", 6, 8, 2, FoliageShape.PINE, 6, "spruce_log", "spruce_leaves");
	public static final TreeSpec ACACIA = new TreeSpec("acacia", 6, 8, 3, FoliageShape.ACACIA, 3, "acacia_log", "acacia_leaves");

	/** 按 id 查找（命令用），找不到返回 null。 */
	public static TreeSpec byId(String id) {
		for (TreeSpec s : new TreeSpec[]{OAK, BIRCH, SPRUCE, PINE, ACACIA}) {
			if (s.id().equalsIgnoreCase(id)) {
				return s;
			}
		}
		return null;
	}
}
