package dev.servercontent.weathering;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** 密闭空间（温室/洞穴/地下室）生态的纯逻辑（可 JUnit，不触服务器）。对应原版 EnclosedSpace 的纯函数。 */
public final class EnclosedLogic {

	/** 生长图案：光/湿度区间 → floor/ceiling/wall 种源选择器。 */
	public record PatternSpec(int minLight, int maxLight, double minHumidity, double maxHumidity,
	                          List<String> floor, List<String> ceiling, List<String> wall) {
	}

	private EnclosedLogic() {
	}

	/** 密闭湿度 = 基础湿度 + bonus，clamp [0,1]。 */
	public static double enclosedHumidity(double baseHumidity, double bonus) {
		return Math.max(0.0, Math.min(1.0, baseHumidity + bonus));
	}

	/** 按光/湿度匹配第一条命中的图案；无命中返回 null（暗干不长）。min/max<0 表示无界。 */
	public static PatternSpec matchPattern(List<PatternSpec> patterns, int light, double humidity) {
		if (patterns == null) {
			return null;
		}
		for (PatternSpec p : patterns) {
			if (p == null) {
				continue;
			}
			boolean lightOk = (p.minLight() < 0 || light >= p.minLight())
				&& (p.maxLight() < 0 || light < p.maxLight());
			boolean humOk = (p.minHumidity() < 0 || humidity >= p.minHumidity())
				&& (p.maxHumidity() < 0 || humidity < p.maxHumidity());
			if (lightOk && humOk) {
				return p;
			}
		}
		return null;
	}

	/** 类选择器 → 默认方块 ID 字符串；具体 ID/未知返回 null。 */
	public static String selectorBlock(String selector) {
		return switch (selector) {
			case "grass" -> "minecraft:short_grass";
			case "flower" -> "minecraft:poppy";
			case "fern" -> "minecraft:fern";
			case "vine" -> "minecraft:vine";
			case "cactus" -> "minecraft:cactus";
			case "moss" -> "minecraft:moss_carpet";
			default -> null;
		};
	}

	/** 种源扩散：从密闭空间现有品种里筛出图案可放置的目标。
	 *  类选择器（flower/grass 等）匹配现有品种的类别；具体 ID 需该方块本身已存在。 */
	public static List<Material> seedsFor(Set<Material> present, List<String> plants) {
		List<Material> seeds = new ArrayList<>();
		if (plants == null) {
			return seeds;
		}
		for (String id : plants) {
			if (isSelector(id)) {
				for (Material m : present) {
					if (PlantCategories.floraMatches(id, m) && !seeds.contains(m)) {
						seeds.add(m);
					}
				}
			} else {
				Material m = Material.matchMaterial(id);
				if (m != null && present.contains(m) && !seeds.contains(m)) {
					seeds.add(m);
				}
			}
		}
		return seeds;
	}

	private static boolean isSelector(String s) {
		return "flower".equals(s) || "grass".equals(s) || "fern".equals(s) || "vine".equals(s) || "cactus".equals(s);
	}

	/** 是否洞穴图案：floor/ceiling/wall 全是洞穴类方块（蘑菇/cave_vines/glow_lichen/moss_block/moss）。
	 * 天然洞穴默认不生长（growCaves=false 时跳过此类图案），只保留明亮温室图案。 */
	public static boolean isCavePattern(PatternSpec p) {
		if (p == null) {
			return false;
		}
		for (List<String> list : List.of(p.floor(), p.ceiling(), p.wall())) {
			for (String id : list) {
				if ("moss".equals(id)) {
					return true; // 洞穴地板苔藓
				}
				if ("cave".equals(PlantCategories.plantCategoryId(id))) {
					return true; // cave_vines/glow_lichen/mushroom/moss_block
				}
			}
		}
		return false;
	}
}
