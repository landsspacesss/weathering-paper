package dev.servercontent.weathering;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.HashSet;
import java.util.Set;

/** 气候采样编排（对应原版 MicroClimate.sample）：取 NMS 群系气候 + Bukkit 光/雨/水面/热源 → ClimateSampler 数学。
 *  供插件（地表湿度/能量）与 EnclosedSpace（密闭空间湿度）共用。 */
public final class MicroClimate {
	private MicroClimate() {
	}

	/** 在 (x,y,z) 采样一次气候。 */
	public static ClimateSampler.Sampled sample(World world, int x, int y, int z, ClimateConfig cfg) {
		ClimateNms.BiomeClimate bc = ClimateNms.climate(world, x, y, z);
		int light = world.getBlockAt(x, y, z).getLightLevel();
		boolean raining = world.hasStorm(); // 全局降雨近似（Bukkit 无逐格 isRainingAt）
		int water = waterSurfaceArea(world, x, y, z, cfg.waterRadius());
		double waterBonus = ClimateSampler.waterHumidity(water, cfg.waterPerBlockHumidity(), cfg.waterHumidityMax());
		double heatBonus = 0.0;
		if (cfg.heatTags() != null && !cfg.heatTags().isEmpty()) {
			int heat = heatCount(world, x, y, z, cfg.heatRadius(), cfg.heatTags());
			heatBonus = ClimateSampler.heatBonusTotal(heat, cfg.heatBonus(), cfg.heatBonusMax());
		}
		return ClimateSampler.sample(bc.baseTemperature(), bc.hasPrecipitation(),
			y, world.getSeaLevel(), heatBonus, raining, waterBonus, light);
	}

	/** 半径内暴露水面格数（水 + 上方空气，曼哈顿 2D 半径，每列一格）。 */
	static int waterSurfaceArea(World world, int x, int y, int z, int radius) {
		if (radius <= 0) {
			return 0;
		}
		int count = 0;
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				if (Math.abs(dx) + Math.abs(dz) > radius) {
					continue;
				}
				for (int yy = y + radius; yy >= y - radius; yy--) {
					Block b = world.getBlockAt(x + dx, yy, z + dz);
					if (b.getType() == Material.WATER) {
						if (world.getBlockAt(x + dx, yy + 1, z + dz).getType().isAir()) {
							count++;
						}
						break; // 每列最多一格
					}
				}
			}
		}
		return count;
	}

	/** 半径内热源方块数（heatTags 里的具体方块 ID；3D 曼哈顿半径）。 */
	static int heatCount(World world, int x, int y, int z, int radius, java.util.List<String> heatTags) {
		Set<Material> heatBlocks = resolveHeatBlocks(heatTags);
		if (heatBlocks.isEmpty()) {
			return 0;
		}
		int count = 0;
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dy = -radius; dy <= radius; dy++) {
				for (int dz = -radius; dz <= radius; dz++) {
					if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) > radius) {
						continue;
					}
					if (heatBlocks.contains(world.getBlockAt(x + dx, y + dy, z + dz).getType())) {
						count++;
					}
				}
			}
		}
		return count;
	}

	/** 解析 heatTags（具体 ID 或少数已知标签 → Material 集合）。 */
	static Set<Material> resolveHeatBlocks(java.util.List<String> heatTags) {
		Set<Material> set = new HashSet<>();
		for (String ref : heatTags) {
			if (ref == null || ref.isBlank()) {
				continue;
			}
			if (ref.startsWith("#")) {
				// 常见热源标签的直接成员展开
				switch (ref.substring(1)) {
					case "minecraft:campfires" -> add(set, "campfire", "soul_campfire");
					case "minecraft:fire" -> add(set, "fire", "soul_fire");
					case "minecraft:heat_sources" -> add(set, "campfire", "soul_campfire", "fire", "soul_fire", "lava", "magma_block");
					default -> { }
				}
			} else {
				Material m = Material.matchMaterial(ref);
				if (m != null && m != Material.AIR) {
					set.add(m);
				}
			}
		}
		return set;
	}

	private static void add(Set<Material> set, String... ids) {
		for (String id : ids) {
			Material m = Material.matchMaterial(id);
			if (m != null) {
				set.add(m);
			}
		}
	}
}
