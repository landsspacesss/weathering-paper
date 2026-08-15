package dev.servercontent.weathering;

import org.bukkit.Chunk;
import org.bukkit.World;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 生物群系气候的 NMS 反射 shim（懒加载 + 按群系 key 缓存）。
 *  Bukkit 的 Biome 枚举在 26.2 被剥掉了气候 getter（无 getDownfall/getBaseTemperature），
 *  只能走 NMS：CraftWorld.getHandle() → ServerLevel.getBiomeManager().getBiome(BlockPos).value()
 *  → Biome.getBaseTemperature()/hasPrecipitation()/climateSettings().downfall()。
 *  反射仅在首次遇到某群系时做一次，之后纯 Map 查（同 MapNms/PlantNms 模式）。 */
public final class ClimateNms {
	/** 一次解析出的群系气候。 */
	public record BiomeClimate(double baseTemperature, boolean hasPrecipitation, double downfall) {
	}

	private static final Class<?> SERVER_LEVEL = clazz("net.minecraft.server.level.ServerLevel");
	private static final Class<?> BIOME = clazz("net.minecraft.world.level.biome.Biome");
	private static final Class<?> BLOCK_POS = clazz("net.minecraft.core.BlockPos");

	// 群系 key -> 气候（并发安全；懒填充）
	private static final Map<String, BiomeClimate> CACHE = new ConcurrentHashMap<>();

	private ClimateNms() {
	}

	/** 取某位置的群系气候（按群系 key 缓存；反射仅首次）。 */
	public static BiomeClimate climate(World world, int x, int y, int z) {
		String key = world.getBiome(x, y, z).getKey().getKey();
		return CACHE.computeIfAbsent(key, k -> resolve(world, x, y, z));
	}

	/** 取某区块中心下方 seaLevel 处的群系气候（供补算/长期湿度）。 */
	public static BiomeClimate climateAtSea(World world, Chunk chunk) {
		int x = chunk.getX() * 16 + 8;
		int z = chunk.getZ() * 16 + 8;
		int y = Math.max(world.getSeaLevel() - 1, world.getMinHeight());
		return climate(world, x, y, z);
	}

	/** 一次反射解析：在 (x,y,z) 处取 NMS biome，读基温/降水/downfall。 */
	private static BiomeClimate resolve(World world, int x, int y, int z) {
		try {
			Object level = serverLevel(world);
			Object biome = biomeAt(level, x, y, z);
			double baseTemp = ((Number) findMethod(BIOME, "getBaseTemperature", 0).invoke(biome)).doubleValue();
			boolean precip = (Boolean) findMethod(BIOME, "hasPrecipitation", 0).invoke(biome);
			double downfall = downfallOf(biome);
			return new BiomeClimate(baseTemp, precip, downfall);
		} catch (Exception e) {
			// 反射失败兜底：温带/降水群系（与原版 default 近似），保证不崩
			return new BiomeClimate(0.6, true, 0.5);
		}
	}

	private static double downfallOf(Object biome) throws Exception {
		// biome.climateSettings 字段 -> ClimateSettings.downfall()
		Object settings = null;
		for (var f : BIOME.getFields()) {
			if (f.getName().equals("climateSettings")) {
				f.setAccessible(true);
				settings = f.get(biome);
				break;
			}
		}
		if (settings == null) {
			return 0.5;
		}
		Class<?> cs = settings.getClass();
		for (Method m : cs.getMethods()) {
			if (m.getName().equals("downfall") && m.getParameterCount() == 0) {
				return ((Number) m.invoke(settings)).doubleValue();
			}
		}
		return 0.5;
	}

	/** 在 ServerLevel 上取 (x,y,z) 的 NMS biome。 */
	private static Object biomeAt(Object level, int x, int y, int z) throws Exception {
		Object biomeManager = findMethod(level.getClass(), "getBiomeManager", 0).invoke(level);
		Object pos = BLOCK_POS.getConstructor(int.class, int.class, int.class).newInstance(x, y, z);
		Object holder = findMethod(biomeManager.getClass(), "getBiome", 1).invoke(biomeManager, pos);
		Object value = findMethod(holder.getClass(), "value", 0).invoke(holder);
		if (value == null) {
			throw new IllegalStateException("biome holder value null");
		}
		return value;
	}

	/** 取世界对应的 NMS ServerLevel（CraftWorld.getHandle() 返回 ServerLevel 的重载，同 MapNms）。 */
	private static Object serverLevel(World world) {
		for (Method m : world.getClass().getMethods()) {
			if (m.getName().equals("getHandle") && m.getParameterCount() == 0
					&& SERVER_LEVEL.isAssignableFrom(m.getReturnType())) {
				try {
					return m.invoke(world);
				} catch (Exception e) {
					throw new IllegalStateException("CraftWorld.getHandle 调用失败", e);
				}
			}
		}
		throw new IllegalStateException("找不到 CraftWorld.getHandle() 返回 ServerLevel 的方法");
	}

	private static Method findMethod(Class<?> owner, String name, int paramCount) throws NoSuchMethodException {
		Class<?> c = owner;
		while (c != null) {
			for (Method m : c.getDeclaredMethods()) {
				if (m.getName().equals(name) && m.getParameterCount() == paramCount) {
					return m;
				}
			}
			c = c.getSuperclass();
		}
		// 继承的 public 方法（接口链上）也要找
		for (Method m : owner.getMethods()) {
			if (m.getName().equals(name) && m.getParameterCount() == paramCount) {
				return m;
			}
		}
		throw new NoSuchMethodException("找不到方法 " + name + "(" + paramCount + " 参) on " + owner.getName());
	}

	private static Class<?> clazz(String name) {
		try {
			return Class.forName(name);
		} catch (ClassNotFoundException e) {
			return null;
		}
	}
}
