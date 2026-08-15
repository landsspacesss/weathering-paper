package dev.servercontent.weathering;

/** 生态数值的半衰衰减 / 逻辑增长（纯函数，对应原版 LogisticGrowth）。 */
public final class LogisticGrowth {
	private LogisticGrowth() {
	}

	/** 半衰衰减：经过 seconds 秒，值向 0 衰减，半衰期 halfLifeSeconds。 */
	public static double halfLifeDecay(double value, double seconds, double halfLifeSeconds) {
		if (value <= 0.0 || halfLifeSeconds <= 0.0) {
			return 0.0;
		}
		return value * Math.pow(0.5, seconds / halfLifeSeconds);
	}

	/** 逻辑增长：值向 target 逼近，增长率 rate（每秒）。 */
	public static double step(double value, double target, double rate, double seconds) {
		if (value >= target) {
			return target;
		}
		return Math.min(target, value + (target - value) * (1.0 - Math.exp(-rate * seconds)));
	}
}
