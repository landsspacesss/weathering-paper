package dev.servercontent.weathering;

/** 密闭空间气候纯函数（深度梯度 + 时间演化，可 JUnit，不触服务器）。
 *  每个密闭空间持久追踪温度/湿度，随时间向"深度+群系+水源"决定的平衡值演化。 */
public final class EnclosedClimate {
	private EnclosedClimate() {
	}

	/** 温度平衡：群系基温 − 深度降温 + 热源加成。更深更冷。 */
	public static double eqTemperature(double baseBiomeTemp, int depth, double heatBonus, double coolingPerBlock) {
		return Math.clamp(baseBiomeTemp - depth * coolingPerBlock + heatBonus, -0.5, 2.0);
	}

	/** 湿度平衡：群系基湿 + 深度加湿 + 水面加成 − 温度抑制。更深更湿、越冷越持水。 */
	public static double eqHumidity(double baseBiomeHumidity, int depth, double depthWetPerBlock,
	                                double waterBonus, double temperature) {
		double tempSuppression = Math.max(0.0, temperature - 0.9) * 0.18;
		return Math.clamp(baseBiomeHumidity + depth * depthWetPerBlock + waterBonus - tempSuppression, 0.0, 1.0);
	}

	/** 时间演化：当前值向平衡值指数逼近。ratePerGameDay=1.0 约一游戏天到位；dtTicks 为经过的 tick。 */
	public static double evolve(double current, double equilibrium, double ratePerGameDay, long dtTicks) {
		double perTick = Math.max(0.0, ratePerGameDay) / 24_000.0;
		return current + (equilibrium - current) * (1.0 - Math.exp(-perTick * dtTicks));
	}
}
