package dev.servercontent.weathering;

/** 气候采样纯函数（对应原版 MicroClimate.sample 的数学，可 JUnit，不触服务器）。
 *  输入一次采样所需的全部气候因子，输出温度/湿度/长期湿度/光照。 */
public final class ClimateSampler {

	/** 一次气候采样的结果。 */
	public record Sampled(double temperature, double biomeHumidity, double longTermHumidity, int light) {
	}

	private ClimateSampler() {
	}

	/** 海拔降温：海平面+17 以上每格 −0.00125（低于则 0）。 */
	public static double altitudeCooling(int y, int seaLevel) {
		return Math.max(0, y - (seaLevel + 17)) * 0.00125;
	}

	/** 热源总加成（封顶）。 */
	public static double heatBonusTotal(int heatCount, double heatBonus, double heatBonusMax) {
		if (heatCount <= 0) {
			return 0.0;
		}
		return Math.min(heatBonusMax, heatCount * heatBonus);
	}

	/** 水面湿度加成（封顶）。 */
	public static double waterHumidity(int surfaceArea, double waterPerBlockHumidity, double waterHumidityMax) {
		if (surfaceArea <= 0) {
			return 0.0;
		}
		return Math.min(waterHumidityMax, surfaceArea * waterPerBlockHumidity);
	}

	/** 复刻 MicroClimate.sample 数学。
	 *  @param baseTemperature   群系基温（getBaseTemperature）
	 *  @param hasPrecipitation 群系是否降水
	 *  @param y                采样高度（算海拔降温）
	 *  @param seaLevel         海平面
	 *  @param heatBonus        热源温度加成（已封顶）
	 *  @param raining          是否下雨
	 *  @param waterBonus       水面湿度加成（已封顶）
	 *  @param light            max(天空光, 方块光)
	 *  @return 温度/湿度/长期湿度/光照 */
	public static Sampled sample(double baseTemperature, boolean hasPrecipitation, double y, int seaLevel,
	                             double heatBonus, boolean raining, double waterBonus, int light) {
		double temperature = Math.clamp(baseTemperature - altitudeCooling((int) y, seaLevel) + heatBonus, -0.5, 2.0);
		double humidity = (hasPrecipitation ? 0.58 : 0.14)
			- Math.max(0.0, temperature - 0.9) * 0.18
			+ (raining ? 0.30 : 0.0)
			+ waterBonus;
		double longTermHumidity = hasPrecipitation ? 0.55 : 0.12;
		return new Sampled(
			temperature,
			Math.clamp(humidity, 0.0, 1.0),
			longTermHumidity,
			Math.max(0, light)
		);
	}
}
