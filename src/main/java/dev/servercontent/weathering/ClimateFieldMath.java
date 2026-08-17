package dev.servercontent.weathering;

/** 16³ 子区块温湿度场纯函数（3D 扩散 + 深度平衡，可 JUnit）。
 *  每个 chunk 垂直分 24 个 16³ 子区块，各持温度/湿度；向深度平衡演化并与 3D 邻居扩散。 */
public final class ClimateFieldMath {
	private ClimateFieldMath() {
	}

	/** 世界 Y → 子区块索引（0-23）。 */
	public static int cellIndex(int y, int minHeight) {
		return Math.max(0, Math.min(23, (y - minHeight) / 16));
	}

	/** 子区块中心 Y。 */
	public static int cellCenterY(int index, int minHeight) {
		return minHeight + index * 16 + 8;
	}

	/** 温度平衡：群系基温 − 深度降温（更深更冷）。 */
	public static double tempEq(double baseBiomeTemp, int depthBlocks, double coolingPerBlock) {
		return Math.clamp(baseBiomeTemp - depthBlocks * coolingPerBlock, -0.5, 2.0);
	}

	/** 湿度平衡：群系基湿 + 深度加湿 + 水面 + 降雨 − 温度抑制（更深更湿、越冷越持水、下雨更湿）。 */
	public static double humEq(double baseHum, int depthBlocks, double depthWetPerBlock,
	                           double waterBonus, double temperature, double rainBonus) {
		double suppress = Math.max(0.0, temperature - 0.9) * 0.18;
		return Math.clamp(baseHum + depthBlocks * depthWetPerBlock + waterBonus + rainBonus - suppress, 0.0, 1.0);
	}

	/** 一步演化：向平衡拉 + 与 6 个 3D 邻居扩散。返回 clamp 到 [min,max] 的新值。 */
	public static double step(double current, double equilibrium,
	                          double up, double down, double left, double right, double front, double back,
	                          double eqRate, double diffRate, double min, double max) {
		double pull = (equilibrium - current) * eqRate;
		double diff = ((up - current) + (down - current) + (left - current) + (right - current)
			+ (front - current) + (back - current)) * diffRate;
		return Math.clamp(current + pull + diff, min, max);
	}
}
