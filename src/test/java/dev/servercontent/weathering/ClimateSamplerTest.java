package dev.servercontent.weathering;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ClimateSamplerTest {

	@Test
	void humidPrecipitatingBiome() {
		// 降水群系、温带、不热、不下雨、无水面
		ClimateSampler.Sampled s = ClimateSampler.sample(0.6, true, 70, 63, 0.0, false, 0.0, 15);
		assertEquals(0.58, s.biomeHumidity(), 1e-9);
		assertEquals(0.55, s.longTermHumidity(), 1e-9);
	}

	@Test
	void dryNonPrecipitatingBiomeLowHumidity() {
		ClimateSampler.Sampled s = ClimateSampler.sample(0.8, false, 70, 63, 0.0, false, 0.0, 15);
		assertEquals(0.14, s.biomeHumidity(), 1e-9);
		assertEquals(0.12, s.longTermHumidity(), 1e-9);
	}

	@Test
	void rainBoostsHumidity() {
		ClimateSampler.Sampled dry = ClimateSampler.sample(0.6, true, 70, 63, 0.0, false, 0.0, 15);
		ClimateSampler.Sampled wet = ClimateSampler.sample(0.6, true, 70, 63, 0.0, true, 0.0, 15);
		assertEquals(dry.biomeHumidity() + 0.30, wet.biomeHumidity(), 1e-9);
	}

	@Test
	void hotTemperatureSuppressesHumidity() {
		// 温度 1.5 时 humidity 减去 0.18*(1.5-0.9)=0.108
		ClimateSampler.Sampled s = ClimateSampler.sample(1.5, true, 70, 63, 0.0, false, 0.0, 15);
		assertEquals(0.58 - 0.18 * (1.5 - 0.9), s.biomeHumidity(), 1e-9);
		assertEquals(1.5, s.temperature(), 1e-9);
	}

	@Test
	void waterSurfaceBoostsHumidityCapped() {
		ClimateSampler.Sampled s = ClimateSampler.sample(0.6, true, 70, 63, 0.0, false, 0.10, 15);
		assertEquals(0.58 + 0.10, s.biomeHumidity(), 1e-9);
	}

	@Test
	void altitudeCoolingAboveSeaLevel() {
		// y=80, seaLevel=63 -> (80-80)=0  (63+17=80), 所以 80 处无降温
		assertEquals(0.0, ClimateSampler.altitudeCooling(80, 63), 1e-9);
		// y=90 -> (90-80)=10 * 0.00125 = 0.0125
		assertEquals(0.0125, ClimateSampler.altitudeCooling(90, 63), 1e-9);
		// 低于海平面+17 -> 0
		assertEquals(0.0, ClimateSampler.altitudeCooling(60, 63), 1e-9);
	}

	@Test
	void heatBonusCapped() {
		assertEquals(0.45, ClimateSampler.heatBonusTotal(3, 0.15, 0.6), 1e-9);
		assertEquals(0.6, ClimateSampler.heatBonusTotal(10, 0.15, 0.6), 1e-9);  // 封顶
		assertEquals(0.0, ClimateSampler.heatBonusTotal(0, 0.15, 0.6), 1e-9);
	}

	@Test
	void temperatureClamped() {
		assertEquals(2.0, ClimateSampler.sample(9.0, true, 70, 63, 0.0, false, 0.0, 15).temperature(), 1e-9);
		assertEquals(-0.5, ClimateSampler.sample(-9.0, true, 70, 63, 0.0, false, 0.0, 15).temperature(), 1e-9);
	}
}
