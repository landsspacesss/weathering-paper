package dev.servercontent.weathering;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** isMossSurface 白名单：只允许自然表面，树叶/木板/人工方块排除。 */
class MossSurfaceTest {

	@Test
	void naturalSurfacesAllowed() {
		assertTrue(CoverLayers.isMossSurface(Material.DIRT));
		assertTrue(CoverLayers.isMossSurface(Material.GRASS_BLOCK));
		assertTrue(CoverLayers.isMossSurface(Material.PODZOL));
		assertTrue(CoverLayers.isMossSurface(Material.MOSS_BLOCK));
		assertTrue(CoverLayers.isMossSurface(Material.STONE));
		assertTrue(CoverLayers.isMossSurface(Material.DEEPSLATE));
		assertTrue(CoverLayers.isMossSurface(Material.TUFF));
		assertTrue(CoverLayers.isMossSurface(Material.OAK_LOG));
		assertTrue(CoverLayers.isMossSurface(Material.JUNGLE_LOG));
	}

	@Test
	void leavesAndArtificialRejected() {
		assertFalse(CoverLayers.isMossSurface(Material.OAK_LEAVES));
		assertFalse(CoverLayers.isMossSurface(Material.SPRUCE_LEAVES));
		assertFalse(CoverLayers.isMossSurface(Material.OAK_PLANKS));
		assertFalse(CoverLayers.isMossSurface(Material.STONE_BRICKS));
		assertFalse(CoverLayers.isMossSurface(Material.COBBLESTONE));
		assertFalse(CoverLayers.isMossSurface(Material.GLASS));
		assertFalse(CoverLayers.isMossSurface(Material.AIR));
		assertFalse(CoverLayers.isMossSurface(null));
	}
}
