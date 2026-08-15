package dev.servercontent.weathering;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class EcoBiomesTest {

	private static Archetype archetype(String id, double minTemp, double minDownfall) {
		return new Archetype(List.of("grass"), 0.5, List.of("grass"), Map.of(),
			new Archetype.ClimateFallback(minTemp, minDownfall));
	}

	@Test
	void explicitMappingWins() {
		Archetype plains = new Archetype(List.of("flower"), 0.5, List.of("flower"), Map.of());
		Archetype desert = archetype("desert", 1.0, 0.0);
		Archetype got = EcoBiomes.resolve("plains", Map.of("plains", plains), List.of(desert), 1.2, 0.1);
		assertEquals(plains, got);
	}

	@Test
	void fallbackNearestByTempAndDownfall() {
		Archetype desert = archetype("desert", 1.0, 0.0);
		Archetype forest = archetype("forest", 0.0, 0.3);
		Archetype jungle = archetype("jungle", 0.7, 0.5);
		// 热湿群系未显式映射 -> 距 jungle (0.7,0.5) 最近
		Archetype got = EcoBiomes.resolve("unknown_wet", Map.of(), List.of(desert, forest, jungle), 0.9, 0.6);
		assertEquals(jungle, got);
	}

	@Test
	void fallbackRespectsMinTemp() {
		Archetype desert = archetype("desert", 1.0, 0.0);   // 需要温度>=1.0
		Archetype forest = archetype("forest", 0.0, 0.3);
		// 冷群系：desert 因 minTemp 1.0 被排除 -> 落到 forest
		Archetype got = EcoBiomes.resolve("unknown_cold", Map.of(), List.of(desert, forest), 0.2, 0.4);
		assertEquals(forest, got);
	}

	@Test
	void noMatchReturnsDefault() {
		Archetype got = EcoBiomes.resolve("unknown", Map.of(), List.of(), 0.5, 0.5);
		assertEquals(EcoBiomes.DEFAULT, got);
	}
}
