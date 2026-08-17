package dev.servercontent.weathering;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ClimateFieldMathTest {

	@Test
	void cellIndexMapsY() {
		assertEquals(0, ClimateFieldMath.cellIndex(-64, -64));   // 第一层底部
		assertEquals(0, ClimateFieldMath.cellIndex(-60, -64));   // 仍第一层
		assertEquals(1, ClimateFieldMath.cellIndex(-48, -64));   // 第二层起点
		assertEquals(23, ClimateFieldMath.cellIndex(319, -64));  // 顶层
		assertEquals(0, ClimateFieldMath.cellIndex(-200, -64));  // 越界 clamp
		assertEquals(23, ClimateFieldMath.cellIndex(400, -64));
	}

	@Test
	void deeperSubcellCooler() {
		assertTrue(ClimateFieldMath.tempEq(0.8, 10, 0.004) > ClimateFieldMath.tempEq(0.8, 80, 0.004));
		assertEquals(0.8 - 80 * 0.004, ClimateFieldMath.tempEq(0.8, 80, 0.004), 1e-9);
	}

	@Test
	void deeperSubcellWetter() {
		assertTrue(ClimateFieldMath.humEq(0.58, 10, 0.002, 0.0, 0.6, 0.0) < ClimateFieldMath.humEq(0.58, 80, 0.002, 0.0, 0.6, 0.0));
	}

	@Test
	void rainRaisesHumidity() {
		// 下雨 rainBonus > 0 → 湿度平衡更高
		assertTrue(ClimateFieldMath.humEq(0.4, 10, 0.002, 0.0, 0.6, 0.2) > ClimateFieldMath.humEq(0.4, 10, 0.002, 0.0, 0.6, 0.0));
		// clamp 到 1.0
		assertEquals(1.0, ClimateFieldMath.humEq(0.9, 10, 0.002, 0.0, 0.6, 0.2), 1e-9);
	}

	@Test
	void stepDiffusesTowardNeighbor() {
		// 当前 0.2，邻居 0.8，平衡 0.2 → 扩散把值拉向邻居
		double v = ClimateFieldMath.step(0.2, 0.2, 0.8, 0.2, 0.2, 0.2, 0.2, 0.2, 0.0, 0.1, 0.0, 1.0);
		assertTrue(v > 0.2 && v < 0.8);
	}

	@Test
	void stepPullsTowardEquilibrium() {
		// 平衡 0.8，邻居都 0.2，eqRate 主导 → 拉向平衡
		double v = ClimateFieldMath.step(0.2, 0.8, 0.2, 0.2, 0.2, 0.2, 0.2, 0.2, 0.1, 0.0, 0.0, 1.0);
		assertTrue(v > 0.2 && v < 0.8);
	}

	@Test
	void stepPreservesValueWhenEquilibriumAndNeighborsEqual() {
		assertEquals(0.5, ClimateFieldMath.step(0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.1, 0.1, 0.0, 1.0), 1e-9);
	}

	@Test
	void stepClamped() {
		assertEquals(1.0, ClimateFieldMath.step(0.9, 2.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 0.5, 0.5, 0.0, 1.0), 1e-9);
		assertEquals(0.0, ClimateFieldMath.step(0.1, -1.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.5, 0.5, 0.0, 1.0), 1e-9);
	}
}
