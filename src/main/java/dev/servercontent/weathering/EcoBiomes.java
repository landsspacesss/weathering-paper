package dev.servercontent.weathering;

import java.util.List;
import java.util.Map;

/** 群系→原型解析（对应原版 EcoBiomes.resolve 三级匹配）。
 *  第一级显式 biome ID；第二级标签（本移植用 biome 映射表 + 此表）；第三级气候兜底（温度/降水量最近距离）。 */
public final class EcoBiomes {

	public static final Archetype DEFAULT = new Archetype(List.of("grass", "flower"), 0.5, List.of("grass", "flower"),
		Map.of("grass", 1.0, "flower", 0.5));

	private EcoBiomes() {
	}

	/** 三级匹配：显式 biome ID → 未中则按气候兜底最近距离。返回匹配原型或 DEFAULT。 */
	public static Archetype resolve(String biomeId, Map<String, Archetype> explicit,
	                                List<Archetype> climateFallbacks, double temperature, double downfall) {
		Archetype hit = explicit.get(biomeId);
		if (hit != null) {
			return hit;
		}
		Archetype best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Archetype a : climateFallbacks) {
			if (a.climateFallback() == null) {
				continue;
			}
			Archetype.ClimateFallback fb = a.climateFallback();
			if (temperature < fb.minTemp()) {
				continue;
			}
			double dt = temperature - fb.minTemp();
			double dd = downfall - fb.minDownfall();
			double distance = dt * dt + dd * dd;
			if (distance < bestDistance) {
				bestDistance = distance;
				best = a;
			}
		}
		return best == null ? DEFAULT : best;
	}
}
