package dev.servercontent.weathering;

/** 密闭空间气候配置（深度梯度 + 演化速率）。 */
public record EnclosedClimateConfig(double coolingPerBlock, double depthWetPerBlock, double evolutionRate) {
	public static final EnclosedClimateConfig DEFAULT = new EnclosedClimateConfig(0.004, 0.002, 1.0);
}
