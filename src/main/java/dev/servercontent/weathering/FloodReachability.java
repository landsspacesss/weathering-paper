package dev.servercontent.weathering;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * 有界洪泛可达性（密闭检测核心，对应原版 Reachability）。从某点向四周空气/可替换/植物格洪泛；
 * 若能逃出 radius 包围盒或上方直达天空 → 可达（露天/开口）；否则被实心墙困住 → 密闭。
 */
public final class FloodReachability {
	private static final int[][] DIRS = {
		{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

	private FloodReachability() {
	}

	public static boolean isReachable(World world, Location pos, int radius) {
		if (openToSky(world, pos)) {
			return true;
		}
		Set<Location> visited = new HashSet<>();
		ArrayDeque<Location> queue = new ArrayDeque<>();
		visited.add(intLoc(pos));
		queue.add(intLoc(pos));
		while (!queue.isEmpty()) {
			Location cur = queue.poll();
			if (dist(cur, pos) > radius) {
				return true; // 逃出包围盒 → 露天/开口
			}
			for (int[] d : DIRS) {
				Location next = new Location(world, cur.getBlockX() + d[0], cur.getBlockY() + d[1], cur.getBlockZ() + d[2]);
				if (!visited.add(next)) {
					continue;
				}
				if (isPassable(world, next)) {
					queue.add(next);
				}
			}
		}
		return false; // 困住 → 密闭
	}

	/** 上方整列空气到世界顶 → 露天。 */
	private static boolean openToSky(World world, Location pos) {
		int x = pos.getBlockX();
		int z = pos.getBlockZ();
		for (int y = pos.getBlockY() + 1; y <= world.getMaxHeight(); y++) {
			if (!world.getBlockAt(x, y, z).getType().isAir()) {
				return false;
			}
		}
		return true;
	}

	private static boolean isPassable(World world, Location pos) {
		Material m = world.getBlockAt(pos).getType();
		return m.isAir() || PlantCategories.plantCategory(m) != null;
	}

	private static Location intLoc(Location l) {
		return new Location(l.getWorld(), l.getBlockX(), l.getBlockY(), l.getBlockZ());
	}

	private static int dist(Location a, Location b) {
		return Math.max(Math.abs(a.getBlockX() - b.getBlockX()),
			Math.max(Math.abs(a.getBlockY() - b.getBlockY()), Math.abs(a.getBlockZ() - b.getBlockZ())));
	}
}
