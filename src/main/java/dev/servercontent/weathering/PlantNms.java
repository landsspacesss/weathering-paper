package dev.servercontent.weathering;

import org.bukkit.Material;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 用<b>原版方块类</b>判定地物类别。首次调用时遍历原版方块注册表，
 * 凡 instanceof FlowerBlock/TallFlowerBlock 的方块按注册表 id 收集为花集合。
 * 反射/类缺失时兜底用硬编码名单（也保证纯 JUnit 可测）。
 */
final class PlantNms {
	/** 兜底：硬编码花名单（若反射构建失败）。 */
	private static final Set<Material> FALLBACK = Set.of(
		Material.POPPY, Material.DANDELION, Material.BLUE_ORCHID, Material.ALLIUM,
		Material.AZURE_BLUET, Material.RED_TULIP, Material.ORANGE_TULIP, Material.WHITE_TULIP,
		Material.PINK_TULIP, Material.OXEYE_DAISY, Material.CORNFLOWER, Material.LILY_OF_THE_VALLEY,
		Material.WITHER_ROSE, Material.TORCHFLOWER, Material.SUNFLOWER, Material.LILAC,
		Material.ROSE_BUSH, Material.PEONY);

	private static final AtomicReference<Set<Material>> FLOWERS = new AtomicReference<>();

	private PlantNms() {
	}

	static boolean isFlower(Material m) {
		return flowerSet().contains(m);
	}

	private static Set<Material> flowerSet() {
		Set<Material> s = FLOWERS.get();
		if (s == null) {
			s = buildFlowerSet();
			FLOWERS.compareAndSet(null, s);
			s = FLOWERS.get();
		}
		return s;
	}

	/** 懒解析原版类，遍历方块注册表收集花；任何失败兜底硬编码名单。 */
	private static Set<Material> buildFlowerSet() {
		Set<Material> out = new HashSet<>();
		try {
			Class<?> flower = Class.forName("net.minecraft.world.level.block.FlowerBlock");
			Class<?> tall = Class.forName("net.minecraft.world.level.block.TallFlowerBlock");
			Object blockReg = Class.forName("net.minecraft.core.registries.BuiltInRegistries").getField("BLOCK").get(null);
			Method stream = blockReg.getClass().getMethod("stream");
			Method getKey = blockReg.getClass().getMethod("getKey", Object.class);
			java.util.stream.Stream<?> blocks = (java.util.stream.Stream<?>) stream.invoke(blockReg);
			blocks.forEach(b -> {
				if (flower.isInstance(b) || tall.isInstance(b)) {
					try {
						Object key = getKey.invoke(blockReg, b); // Identifier "minecraft:poppy"
						Material m = Material.matchMaterial(key.toString());
						if (m != null) {
							out.add(m);
						}
					} catch (ReflectiveOperationException ignored) {
					}
				}
			});
		} catch (Exception e) {
			// 类缺失/反射失败 → 兜底
			out.addAll(FALLBACK);
		}
		if (out.isEmpty()) {
			out.addAll(FALLBACK);
		}
		return java.util.Collections.unmodifiableSet(out);
	}
}
