package dev.servercontent.weathering;

import java.util.List;

/** 气候采样配置（对应原版 EcoSpec.ClimateSpec）。 */
public record ClimateConfig(
	double heatBonus, double heatBonusMax, int heatRadius, List<String> heatTags,
	double waterPerBlockHumidity, double waterHumidityMax, int waterRadius
) {
	public static final ClimateConfig DEFAULT = new ClimateConfig(
		0.15, 0.6, 4, List.of(),
		0.05, 0.30, 4
	);

	/** 供 JUnit / 无 NMS 环境的最简配置。 */
	public static ClimateConfig simple() {
		return new ClimateConfig(0.15, 0.6, 4, List.of(), 0.05, 0.30, 4);
	}
}
