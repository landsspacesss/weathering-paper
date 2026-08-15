package dev.servercontent.weathering;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class TransitionEngineTest {
	private static final List<TransitionEngine.TransitionRule> RULES = List.of(
		new TransitionEngine.TransitionRule("grassland", "desert", List.of(), 400, 1, 1.0,
			new TransitionEngine.Requirement(-1, -1, 0.8, -1)),
		new TransitionEngine.TransitionRule("desert", "grassland", List.of(), 400, 1, 0.0,
			new TransitionEngine.Requirement(0.5, -1, -1, -1)),
		new TransitionEngine.TransitionRule("grassland", "swamp", List.of(), 400, 1, 1.0,
			new TransitionEngine.Requirement(-1, 1.0, -1, -1)));

	@Test
	void droughtTransitionsToDesert() {
		assertEquals("desert", TransitionEngine.evaluate(RULES, "grassland", "plains", 0.1, 0.1, 0.9, 1000, new Random(1)));
	}

	@Test
	void requiresStayTicks() {
		assertNull(TransitionEngine.evaluate(RULES, "grassland", "plains", 0.1, 0.1, 0.9, 100, new Random(1)));
	}

	@Test
	void wetBlocksDroughtTransition() {
		assertNull(TransitionEngine.evaluate(RULES, "grassland", "plains", 0.1, 0.1, 0.5, 1000, new Random(1)));
	}

	@Test
	void humidifyTransitionsToSwamp() {
		assertEquals("swamp", TransitionEngine.evaluate(RULES, "grassland", "plains", 0.1, 1.2, 0.2, 1000, new Random(2)));
	}

	@Test
	void rateZeroNeverTransitions() {
		assertNull(TransitionEngine.evaluate(RULES, "desert", "plains", 0.9, 0.1, 0.1, 1000, new Random(3)));
	}

	@Test
	void higherPriorityWins() {
		List<TransitionEngine.TransitionRule> rules = List.of(
			new TransitionEngine.TransitionRule("grassland", "swamp", List.of(), 0, 1, 1.0,
				new TransitionEngine.Requirement(-1, 1.0, -1, -1)),
			new TransitionEngine.TransitionRule("grassland", "forest", List.of(), 0, 2, 1.0,
				new TransitionEngine.Requirement(-1, 2.0, -1, -1)));
		// humidity 2.5 → 两条都命中，但 forest priority 2 优先
		assertEquals("forest", TransitionEngine.evaluate(rules, "grassland", "plains", 0.1, 2.5, 0.1, 1000, new Random(4)));
		// humidity 1.5 → 只 swamp 命中（forest 需 ≥2.0）
		assertEquals("swamp", TransitionEngine.evaluate(rules, "grassland", "plains", 0.1, 1.5, 0.1, 1000, new Random(5)));
	}

	@Test
	void archetypeFilter() {
		List<TransitionEngine.TransitionRule> rules = List.of(
			new TransitionEngine.TransitionRule("grassland", "desert", List.of("badlands"), 0, 1, 1.0,
				TransitionEngine.Requirement.none()));
		// archetype 不匹配 → 不迁移
		assertNull(TransitionEngine.evaluate(rules, "grassland", "plains", 0.1, 0.1, 0.1, 1000, new Random(6)));
		assertEquals("desert", TransitionEngine.evaluate(rules, "grassland", "badlands", 0.1, 0.1, 0.1, 1000, new Random(6)));
	}

	@Test
	void validateStateRefsCatchesUnknownAndBadRate() {
		java.util.Set<String> states = java.util.Set.of("grassland", "desert");
		List<TransitionEngine.TransitionRule> rules = List.of(
			new TransitionEngine.TransitionRule("grassland", "desert", List.of(), 400, 1, 0.5,
				TransitionEngine.Requirement.none()),
			new TransitionEngine.TransitionRule("grassland", "missing", List.of(), 400, 1, 0.5,
				TransitionEngine.Requirement.none()),          // to 未定义
			new TransitionEngine.TransitionRule("ghost", "desert", List.of(), 400, 1, 0.5,
				TransitionEngine.Requirement.none()),          // from 未定义
			new TransitionEngine.TransitionRule("desert", "grassland", List.of(), 400, 1, 1.5,
				TransitionEngine.Requirement.none()));         // rate>1
		List<String> errors = TransitionEngine.validateStateRefs(rules, states);
		assertEquals(3, errors.size());
	}

	@Test
	void validateStateRefsCleanWhenAllDefined() {
		java.util.Set<String> states = java.util.Set.of("grassland", "desert");
		List<TransitionEngine.TransitionRule> rules = List.of(
			new TransitionEngine.TransitionRule("grassland", "desert", List.of(), 400, 1, 0.5,
				TransitionEngine.Requirement.none()));
		assertTrue(TransitionEngine.validateStateRefs(rules, states).isEmpty());
	}
}
