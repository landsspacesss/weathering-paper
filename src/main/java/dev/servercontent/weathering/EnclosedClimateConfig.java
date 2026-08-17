package dev.servercontent.weathering;

/** 16³ 温湿度场配置（深度梯度 + 演化/扩散 + 降雨湿度加成）。 */
public record EnclosedClimateConfig(double coolingPerBlock, double depthWetPerBlock,
                                    double evolutionRate, double diffusionRate, double rainWetBonus) {
	public static final EnclosedClimateConfig DEFAULT = new EnclosedClimateConfig(0.004, 0.002, 6.0, 0.05, 0.2);
}
