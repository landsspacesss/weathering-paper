package dev.servercontent.weathering;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class PlantLogicTest {
	@Test
	void decideGrowthUnderCapAdds() {
		assertEquals(PlantLogic.GrowthMode.ADD, PlantLogic.decideGrowth(5, 10, false));
		assertEquals(PlantLogic.GrowthMode.ADD, PlantLogic.decideGrowth(9, 10, false));
	}

	@Test
	void decideGrowthOverCapReplaceOrSkip() {
		assertEquals(PlantLogic.GrowthMode.REPLACE, PlantLogic.decideGrowth(10, 10, true));
		assertEquals(PlantLogic.GrowthMode.SKIP, PlantLogic.decideGrowth(10, 10, false));
	}

	@Test
	void pickWeightedPrefersHeavier() {
		double[] w = {1.0, 9.0};
		Random rng = new Random(42);
		int heavy = 0;
		for (int i = 0; i < 1000; i++) {
			if (PlantLogic.pickWeighted(w, rng) == 1) heavy++;
		}
		assertTrue(heavy > 800, "heavy count=" + heavy);
	}

	@Test
	void pickTargetRespectsCategoryScale() {
		List<Material> targets = List.of(Material.POPPY, Material.DANDELION, Material.SHORT_GRASS);
		// 草倍率 9，花倍率 1 → 偏向草
		Map<String, Double> scale = Map.of("grass", 9.0, "flower", 1.0);
		Random rng = new Random(7);
		int grass = 0;
		for (int i = 0; i < 500; i++) {
			if (PlantLogic.pickTarget(targets, scale, rng) == Material.SHORT_GRASS) grass++;
		}
		assertTrue(grass > 300, "grass count=" + grass);
	}

	@Test
	void plantCategoryClassifiesMaterials() {
		assertEquals("flower", PlantCategories.plantCategory(Material.POPPY)); // 矮花
		assertEquals("tall_flower", PlantCategories.plantCategory(Material.SUNFLOWER)); // 高花
		assertEquals("grass", PlantCategories.plantCategory(Material.SHORT_GRASS));
		assertEquals("tall_grass", PlantCategories.plantCategory(Material.TALL_GRASS));
		assertEquals("fern", PlantCategories.plantCategory(Material.FERN));
		assertEquals("tall_fern", PlantCategories.plantCategory(Material.LARGE_FERN));
		assertEquals("vine", PlantCategories.plantCategory(Material.VINE));
		assertEquals("cactus", PlantCategories.plantCategory(Material.CACTUS));
		assertEquals("cave", PlantCategories.plantCategory(Material.MOSS_BLOCK));
		assertNull(PlantCategories.plantCategory(Material.DIRT));
	}

	@Test
	void isSurfaceCategoryExcludesCaveAndNull() {
		assertTrue(PlantCategories.isSurfaceCategory("flower"));
		assertFalse(PlantCategories.isSurfaceCategory("cave"));
		assertFalse(PlantCategories.isSurfaceCategory(null));
	}
}
