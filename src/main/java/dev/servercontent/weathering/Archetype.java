package dev.servercontent.weathering;

import java.util.List;
import java.util.Map;

/** 群系原型配置（对应原版 EcoSpec.Archetype 的植物扩散部分）。 */
public record Archetype(
		List<String> targetPattern,
		double targetDensity,
		List<String> nativePlants,
		Map<String, Double> scale,
		ClimateFallback climateFallback) {

	/** 气候兜底：未显式映射的群系按 (温度, 降水量) 最近距离归属。 */
	public record ClimateFallback(double minTemp, double minDownfall) {
	}

	public Archetype(List<String> targetPattern, double targetDensity, List<String> nativePlants, Map<String, Double> scale) {
		this(targetPattern, targetDensity, nativePlants, scale, null);
	}
}
