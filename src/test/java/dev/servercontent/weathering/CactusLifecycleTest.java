package dev.servercontent.weathering;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CactusLifecycleTest {
	@Test
	void removalsOverCap() {
		assertEquals(0, CactusLifecycle.removalsOverCap(5, 8));
		assertEquals(0, CactusLifecycle.removalsOverCap(8, 8));
		assertEquals(3, CactusLifecycle.removalsOverCap(11, 8));
	}

	@Test
	void shouldGrowOnlyUnderCap() {
		assertTrue(CactusLifecycle.shouldGrow(5, 8));
		assertFalse(CactusLifecycle.shouldGrow(8, 8));
		assertFalse(CactusLifecycle.shouldGrow(10, 8));
	}
}
