package dev.servercontent.weathering;

import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** 作物滋养：开放农田按群系 crop 倍率推进作物 1 龄；密闭空间（温室）内不受群系气候限制。 */
public final class CropNourishment {
	private CropNourishment() {
	}

	/** 一个区块的一次作物滋养 pass。返回推进的作物数。 */
	public static int apply(World world, Chunk chunk, List<Material> crops, double cropScale,
	                        double minNourish, int maxPerPass, int floodRadius, Random rng, int maxBlocks) {
		if (crops.isEmpty() || maxBlocks <= 0) {
			return 0;
		}
		// 滋养值简化：暂恒 1.0（可后续接入照料/肥力）
		if (1.0 < minNourish) {
			return 0;
		}
		int done = 0;
		int cx = chunk.getX() * 16;
		int cz = chunk.getZ() * 16;
		Map<Long, Boolean> reachCache = new HashMap<>();
		for (int attempt = 0; attempt < 32 && done < maxPerPass && done < maxBlocks; attempt++) {
			int x = cx + rng.nextInt(16);
			int z = cz + rng.nextInt(16);
			int surfaceY = world.getHighestBlockYAt(x, z);
			int y = surfaceY + rng.nextInt(4) - 2; // 地表带 ±2 采样
			Block block = world.getBlockAt(x, y, z);
			if (!crops.contains(block.getType())) {
				continue;
			}
			if (!(block.getBlockData() instanceof Ageable age)) {
				continue;
			}
			if (age.getAge() >= age.getMaximumAge()) {
				continue; // 已成熟
			}
			// 密闭空间（温室）→ 倍率 1.0；开放农田 → 群系 crop 倍率
			double factor = sealedCrop(world, block, floodRadius, reachCache) ? 1.0 : cropScale;
			if (factor <= 0.0 || (factor < 1.0 && rng.nextDouble() >= factor)) {
				continue;
			}
			age.setAge(age.getAge() + 1);
			block.setBlockData(age);
			done++;
		}
		return done;
	}

	private static boolean sealedCrop(World world, Block block, int floodRadius, Map<Long, Boolean> cache) {
		long key = ((long) block.getX() << 32) | (block.getZ() & 0xFFFFFFFFL);
		Boolean c = cache.get(key);
		if (c != null) {
			return c;
		}
		boolean reachable = FloodReachability.isReachable(world, block.getLocation(), floodRadius);
		cache.put(key, reachable);
		return !reachable;
	}
}
