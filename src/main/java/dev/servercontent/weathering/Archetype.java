package dev.servercontent.weathering;

import java.util.List;
import java.util.Map;

/** 群系原型配置（对应原版 EcoSpec.Archetype 的植物扩散部分）。 */
public record Archetype(
		List<String> targetPattern,
		double targetDensity,
		List<String> nativePlants,
		Map<String, Double> scale) {
}
