package dev.servercontent.weathering;

/** 16³ 温湿度场配置（深度梯度 + 演化/扩散）。 */
public record EnclosedClimateConfig(double coolingPerBlock, double depthWetPerBlock,
                                    double evolutionRate, double diffusionRate) {
	public static final EnclosedClimateConfig DEFAULT = new EnclosedClimateConfig(0.004, 0.002, 6.0, 0.05);
}
