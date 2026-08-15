package dev.servercontent.weathering;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;

import java.util.List;
import java.util.Random;

/**
 * 自然腐化（对应原版 NaturalDecay）：过密（existing ≥ densityTarget）时野生植物凋零，
 * 形成「长满→腐化→再长」荣枯振荡。alien（非本土）植物优先移除。
 */
public final class NaturalDecay {

	/** 腐化决策（纯函数）：过密时返回触发概率，否则 0。protectionHeat 抑制玩家活动区。 */
	public static double evaluateChance(int existing, int densityTarget, double rate, double protectionHeat) {
		if (densityTarget <= 0 || existing < densityTarget) {
			return 0.0;
		}
		// 过密腐化比生长稍狠（触发频率 ×10）；保护热抑制玩家活动区
		return rate * 10.0 * (1.0 - protectionHeat);
	}

	/** 一个区块的一次腐化 pass。返回移除的植物数。 */
	public static int apply(World world, Chunk chunk, int existing, int densityTarget, double rate, int maxRemovals,
	                        double protectionHeat, List<String> nativePlants, Random rng) {
		double chance = evaluateChance(existing, densityTarget, rate, protectionHeat);
		if (chance <= 0.0 || rng.nextDouble() >= chance) {
			return 0;
		}
		int removed = 0;
		for (int i = 0; i < maxRemovals; i++) {
			Location loc = findVegetationToDecay(world, chunk, rng, nativePlants);
			if (loc == null) {
				break;
			}
			loc.getBlock().setType(Material.AIR);
			removed++;
		}
		return removed;
	}

	/** 随机找一个可腐化的自然植物格；优先 alien（非本土类别）植物。 */
	private static Location findVegetationToDecay(World world, Chunk chunk, Random rng, List<String> nativePlants) {
		// 先随机扫 alien（过密腐化时 alien 优先）
		for (int attempt = 0; attempt < 16; attempt++) {
			Location loc = scanColumn(world, chunk, rng);
			if (loc != null && isAlien(loc.getBlock().getType(), nativePlants)) {
				return loc;
			}
		}
		// 退回任意可腐化植物
		for (int attempt = 0; attempt < 16; attempt++) {
			Location loc = scanColumn(world, chunk, rng);
			if (loc != null) {
				return loc;
			}
		}
		return null;
	}

	private static boolean isAlien(Material m, List<String> nativePlants) {
		String cat = PlantCategories.plantCategory(m);
		return cat != null && !nativePlants.contains(cat);
	}

	/** 随机扫一个区块地表列，返回第一个表面植物格（或 null）。 */
	private static Location scanColumn(World world, Chunk chunk, Random rng) {
		int x = chunk.getX() * 16 + rng.nextInt(16);
		int z = chunk.getZ() * 16 + rng.nextInt(16);
		int top = world.getHighestBlockYAt(x, z);
		for (int y = top + 1; y >= top - 5 && y >= world.getMinHeight(); y--) {
			Material m = world.getBlockAt(x, y, z).getType();
			String cat = PlantCategories.plantCategory(m);
			if (cat != null && PlantCategories.isSurfaceCategory(cat)) {
				return world.getBlockAt(x, y, z).getLocation();
			}
		}
		return null;
	}
}
