package dev.servercontent.weathering;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/** 状态迁移（纯函数，对应原版 TransitionEngine.evaluate）。 */
public final class TransitionEngine {
	private TransitionEngine() {
	}

	/** 迁移条件。负数表示无限制。 */
	public record Requirement(double minSunEnergy, double minHumidityEnergy, double minMoistureStress, double maxMoistureStress) {
		public static Requirement none() {
			return new Requirement(-1, -1, -1, -1);
		}
	}

	/** 迁移规则：从 from 状态、满足 requires、stayTicks≥minStayTicks、archetypes 匹配（空=全）时，按 priority 高的 rate 掷骰到 to。 */
	public record TransitionRule(String from, String to, List<String> archetypes, long minStayTicks,
	                             int priority, double rate, Requirement requires) {
	}

	/**
	 * 纯函数：在满足条件的规则中按 priority 取最高档，同级按 rate 用给定 rng 掷骰。
	 * 返回目标状态 id；无规则满足返回 null。结果仅依赖入参与 rng，可复现。
	 */
	public static String evaluate(List<TransitionRule> rules, String currentState, String archetypeId,
	                              double sunEnergy, double humidityEnergy, double moistureStress,
	                              long stayTicks, Random rng) {
		List<TransitionRule> applicable = new ArrayList<>();
		for (TransitionRule rule : rules) {
			if (!rule.from().equals(currentState)) {
				continue;
			}
			if (!rule.archetypes().isEmpty() && !rule.archetypes().contains(archetypeId)) {
				continue;
			}
			if (stayTicks < rule.minStayTicks()) {
				continue;
			}
			Requirement req = rule.requires();
			if (req == null) {
				req = Requirement.none();
			}
			if (sunEnergy < req.minSunEnergy()) {
				continue;
			}
			if (humidityEnergy < req.minHumidityEnergy()) {
				continue;
			}
			if (req.maxMoistureStress() >= 0.0 && moistureStress > req.maxMoistureStress()) {
				continue;
			}
			if (req.minMoistureStress() >= 0.0 && moistureStress < req.minMoistureStress()) {
				continue;
			}
			applicable.add(rule);
		}
		if (applicable.isEmpty()) {
			return null;
		}
		applicable.sort(Comparator.comparingInt(TransitionRule::priority).reversed());
		int top = applicable.get(0).priority();
		for (TransitionRule rule : applicable) {
			if (rule.priority() != top) {
				break;
			}
			if (rng.nextDouble() < rule.rate()) {
				return rule.to();
			}
		}
		return null;
	}
}
