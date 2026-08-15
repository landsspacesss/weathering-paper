package dev.servercontent.weathering;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class EnclosedLogicTest {
	private static EnclosedLogic.PatternSpec brightDry() {
		return new EnclosedLogic.PatternSpec(7, -1, -1, 0.5, List.of("grass", "flower"), List.of(), List.of());
	}

	private static EnclosedLogic.PatternSpec darkWet() {
		return new EnclosedLogic.PatternSpec(-1, 7, 0.5, -1, List.of("moss"), List.of("cave_vines"), List.of("glow_lichen"));
	}

	@Test
	void humidityClampedToUnit() {
		assertEquals(1.0, EnclosedLogic.enclosedHumidity(0.9, 0.2));
		assertEquals(0.0, EnclosedLogic.enclosedHumidity(0.1, -0.2));
		assertEquals(0.6, EnclosedLogic.enclosedHumidity(0.5, 0.1));
	}

	@Test
	void brightDryMatchesBrightLowHumidity() {
		assertEquals(brightDry(), EnclosedLogic.matchPattern(List.of(brightDry(), darkWet()), 10, 0.3));
	}

	@Test
	void darkWetMatchesDarkHighHumidity() {
		assertEquals(darkWet(), EnclosedLogic.matchPattern(List.of(brightDry(), darkWet()), 3, 0.8));
	}

	@Test
	void noPatternWhenDarkAndDry() {
		assertNull(EnclosedLogic.matchPattern(List.of(brightDry(), darkWet()), 3, 0.2));
	}

	@Test
	void minLightInclusiveMaxLightExclusive() {
		EnclosedLogic.PatternSpec p = new EnclosedLogic.PatternSpec(7, 8, -1, -1, List.of(), List.of(), List.of());
		assertEquals(p, EnclosedLogic.matchPattern(List.of(p), 7, 0.5));  // 7 >= 7 且 7 < 8
		assertEquals(p, EnclosedLogic.matchPattern(List.of(p), 7, 0.5));  // 7 命中
		assertNull(EnclosedLogic.matchPattern(List.of(p), 8, 0.5));       // 8 不含上界
	}

	@Test
	void seedsForSelectorMatchesPresentCategory() {
		Set<Material> present = Set.of(Material.POPPY, Material.DANDELION, Material.SHORT_GRASS, Material.STONE);
		List<Material> seeds = EnclosedLogic.seedsFor(present, List.of("flower"));
		assertTrue(seeds.contains(Material.POPPY));
		assertTrue(seeds.contains(Material.DANDELION));
		assertFalse(seeds.contains(Material.SHORT_GRASS)); // 不是花
		assertFalse(seeds.contains(Material.STONE));        // 不是植物
	}

	@Test
	void seedsForSpecificIdRequiresPresent() {
		Set<Material> present = Set.of(Material.CAVE_VINES, Material.STONE);
		List<Material> seeds = EnclosedLogic.seedsFor(present, List.of("cave_vines"));
		assertEquals(List.of(Material.CAVE_VINES), seeds);
		List<Material> absent = EnclosedLogic.seedsFor(Set.of(Material.STONE), List.of("cave_vines"));
		assertTrue(absent.isEmpty());
	}

	@Test
	void selectorBlockMapsDefaults() {
		assertEquals("minecraft:poppy", EnclosedLogic.selectorBlock("flower"));
		assertEquals("minecraft:short_grass", EnclosedLogic.selectorBlock("grass"));
		assertNull(EnclosedLogic.selectorBlock("cave_vines"));
	}

	@Test
	void cavePatternDetectedForDarkWetOnly() {
		assertTrue(EnclosedLogic.isCavePattern(darkWet()));    // 暗湿洞穴图案：长地衣/藤蔓/蘑菇
		assertFalse(EnclosedLogic.isCavePattern(brightDry())); // 明亮温室图案：长草花
		EnclosedLogic.PatternSpec empty = new EnclosedLogic.PatternSpec(-1, 7, 0.5, -1, List.of(), List.of(), List.of());
		assertFalse(EnclosedLogic.isCavePattern(empty));       // 空图案非洞穴
	}
}
