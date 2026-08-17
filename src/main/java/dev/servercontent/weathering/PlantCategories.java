package dev.servercontent.weathering;

import org.bukkit.Material;

/** 植物类别判定。花类用<b>原版方块类</b>（instanceof FlowerBlock/TallFlowerBlock，经 PlantNms）；其余为精确原版方块匹配。 */
public final class PlantCategories {
	private PlantCategories() {
	}

	public static String plantCategory(Material m) {
		if (PlantNms.isTallFlower(m)) {
			return "tall_flower"; // 高花（TallFlowerBlock：向日葵/牡丹/玫瑰丛/丁香）
		}
		if (PlantNms.isFlower(m)) {
			return "flower"; // 矮花（FlowerBlock）
		}
		if (m == Material.SHORT_GRASS) {
			return "grass";
		}
		if (m == Material.TALL_GRASS) {
			return "tall_grass"; // 高草
		}
		if (m == Material.FERN) {
			return "fern";
		}
		if (m == Material.LARGE_FERN) {
			return "tall_fern"; // 高蕨
		}
		if (m == Material.VINE) {
			return "vine";
		}
		if (m == Material.CACTUS) {
			return "cactus";
		}
		if (m == Material.MOSS_CARPET) {
			return "moss";
		}
		return plantCategoryId(m.getKey().getKey());
	}

	/** 纯函数：按块 ID 判类别（洞穴植物统一 cave）。 */
	static String plantCategoryId(String blockId) {
		return switch (blockId) {
			case "red_mushroom", "brown_mushroom", "cave_vines", "cave_vines_plant", "glow_lichen", "moss_block" -> "cave";
			default -> null;
		};
	}

	/** 表面植被类别：参与本土过滤；null 或 "cave" 不算表面植被。 */
	public static boolean isSurfaceCategory(String category) {
		return category != null && !"cave".equals(category);
	}

	/** 类选择器 "flower"/"grass"/"fern"/"vine"/"cactus" 是否匹配该方块；其他选择器返回 false。 */
	public static boolean floraMatches(String selector, Material m) {
		String cat = plantCategory(m);
		return cat != null && selector.equals(cat);
	}
}
