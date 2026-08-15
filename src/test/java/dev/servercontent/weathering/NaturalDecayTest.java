package dev.servercontent.weathering;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NaturalDecayTest {
	@Test
	void noDecayWhenUnderDensity() {
		assertEquals(0.0, NaturalDecay.evaluateChance(10, 20, 0.05, 0.0));
		assertEquals(0.0, NaturalDecay.evaluateChance(20, 0, 0.05, 0.0)); // densityTarget 0
	}

	@Test
	void decayWhenOvercrowded() {
		// existing >= densityTarget → 触发，概率 = rate*10
		assertEquals(0.5, NaturalDecay.evaluateChance(20, 20, 0.05, 0.0), 1e-9);
		assertEquals(1.0, NaturalDecay.evaluateChance(20, 20, 0.10, 0.0), 1e-9);
	}

	@Test
	void protectionHeatSuppressesDecay() {
		// protectionHeat 1.0（玩家活动区）→ 不腐化
		assertEquals(0.0, NaturalDecay.evaluateChance(20, 20, 0.05, 1.0));
		assertEquals(0.25, NaturalDecay.evaluateChance(20, 20, 0.05, 0.5), 1e-9);
	}
}
