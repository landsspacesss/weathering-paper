package dev.servercontent.weathering;

/** 树冠形状（决定每层目标半径的「半径-高度」状态机）。新增形状 = 在 TreeCA.layerRadius 加一个 case。 */
public enum FoliageShape {
	/** 圆形 blob：底部半径大、顶部小（橡树/桦树）。 */
	BLOB,
	/** 层叠锥：半径在 [1..base] 间层叠波动，逐层增大（云杉）。 */
	SPRUCE,
	/** 塔形：半径从 1 缓慢递增到 base（松树）。 */
	PINE,
	/** 平顶伞：硬编码 3 行（大/小/大）（金合欢）。 */
	ACACIA
}
