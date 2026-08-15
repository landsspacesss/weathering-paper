package dev.servercontent.weathering;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EnclosedClimateTest {

	@Test
	void deeperIsCooler() {
		double shallow = EnclosedClimate.eqTemperature(0.8, 10, 0.0, 0.004);
		double deep = EnclosedClimate.eqTemperature(0.8, 60, 0.0, 0.004);
		assertTrue(deep < shallow);
		assertEquals(0.8 - 60 * 0.004, deep, 1e-9);
	}

	@Test
	void heatBonusWarms() {
		double warm = EnclosedClimate.eqTemperature(0.8, 20, 0.3, 0.004);
		assertEquals(0.8 - 20 * 0.004 + 0.3, warm, 1e-9);
	}

	@Test
	void temperatureClamped() {
		assertEquals(2.0, EnclosedClimate.eqTemperature(3.0, 0, 0.0, 0.004), 1e-9);
		assertEquals(-0.5, EnclosedClimate.eqTemperature(-3.0, 0, 0.0, 0.004), 1e-9);
	}

	@Test
	void deeperIsWetter() {
		double shallow = EnclosedClimate.eqHumidity(0.58, 10, 0.002, 0.0, 0.6);
		double deep = EnclosedClimate.eqHumidity(0.58, 60, 0.002, 0.0, 0.6);
		assertTrue(deep > shallow);
	}

	@Test
	void hotSuppressesHumidity() {
		double cool = EnclosedClimate.eqHumidity(0.58, 10, 0.0, 0.0, 0.5);
		double hot = EnclosedClimate.eqHumidity(0.58, 10, 0.0, 0.0, 1.5);
		assertTrue(hot < cool);
	}

	@Test
	void waterBoostsHumidity() {
		double dry = EnclosedClimate.eqHumidity(0.58, 10, 0.0, 0.0, 0.6);
		double wet = EnclosedClimate.eqHumidity(0.58, 10, 0.0, 0.2, 0.6);
		assertEquals(dry + 0.2, wet, 1e-9);
	}

	@Test
	void humidityClamped() {
		assertEquals(1.0, EnclosedClimate.eqHumidity(0.58, 300, 0.002, 0.0, 0.5), 1e-9);
		assertEquals(0.0, EnclosedClimate.eqHumidity(0.0, 0, 0.0, 0.0, 0.0), 1e-9);
	}

	@Test
	void evolveTrendsTowardEquilibrium() {
		// 从 0.2 向平衡 0.8 演化：时间越长越接近，但不越过
		double a = EnclosedClimate.evolve(0.2, 0.8, 1.0, 24000); // 一游戏天
		double b = EnclosedClimate.evolve(0.2, 0.8, 1.0, 24000 * 10);
		assertTrue(a > 0.2 && a < 0.8);
		assertTrue(b > a && b < 0.8);
		assertEquals(0.2, EnclosedClimate.evolve(0.2, 0.8, 1.0, 0), 1e-9); // 无时间不演化
	}

	@Test
	void evolvePreservesAboveEquilibrium() {
		// 从高向低演化（干涸）
		double v = EnclosedClimate.evolve(0.9, 0.3, 1.0, 24000);
		assertTrue(v < 0.9 && v > 0.3);
	}
}
