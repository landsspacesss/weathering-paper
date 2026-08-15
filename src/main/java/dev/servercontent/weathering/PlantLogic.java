package dev.servercontent.weathering;

import org.bukkit.Material;

import java.util.List;
import java.util.Random;

/** 植物扩散的纯决策逻辑（可 JUnit，不触服务器）。对应原版 decideGrowth/pickWeighted。 */
public final class PlantLogic {

	public enum GrowthMode { ADD, REPLACE, SKIP }

	private PlantLogic() {
	}

	/** 扩散替换决策：未超上限→ADD；超上限→有植物 REPLACE、空格 SKIP。 */
	public static GrowthMode decideGrowth(int existing, int densityTarget, boolean spotHasFlora) {
		if (existing >= densityTarget) {
			return spotHasFlora ? GrowthMode.REPLACE : GrowthMode.SKIP;
		}
		return GrowthMode.ADD;
	}

	/** 按类别倍率加权随机选一个目标品种（无类别方块权重 1.0）。 */
	public static Material pickTarget(List<Material> targets, java.util.Map<String, Double> scale, Random rng) {
		if (targets.isEmpty()) {
			return Material.AIR;
		}
		double[] weights = weightList(targets, scale);
		return targets.get(pickWeighted(weights, rng));
	}

	/** 计算各目标权重（类别倍率，无类别=1.0）。 */
	static double[] weightList(List<Material> targets, java.util.Map<String, Double> scale) {
		double[] weights = new double[targets.size()];
		for (int i = 0; i < targets.size(); i++) {
			String cat = PlantCategories.plantCategory(targets.get(i));
			weights[i] = cat == null ? 1.0 : scale.getOrDefault(cat, 1.0);
		}
		return weights;
	}

	/** 纯加权随机选索引。 */
	public static int pickWeighted(double[] weights, Random rng) {
		double total = 0.0;
		for (double w : weights) {
			total += w;
		}
		if (total <= 0.0) {
			return 0;
		}
		double roll = rng.nextDouble() * total;
		double acc = 0.0;
		for (int i = 0; i < weights.length; i++) {
			acc += weights[i];
			if (roll < acc) {
				return i;
			}
		}
		return weights.length - 1;
	}
}
