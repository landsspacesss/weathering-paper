package dev.servercontent.weathering;

import org.bukkit.Material;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 用<b>原版方块类</b>判定地物类别。首次调用时遍历原版方块注册表：
 * {@code instanceof FlowerBlock} → 矮花；{@code instanceof TallFlowerBlock} → 高花。
 * 反射/类缺失时兜底用硬编码名单（也保证纯 JUnit 可测）。
 */
final class PlantNms {
	/** 兜底矮花名单（若反射构建失败）。 */
	private static final Set<Material> FALLBACK_FLOWERS = Set.of(
		Material.POPPY, Material.DANDELION, Material.BLUE_ORCHID, Material.ALLIUM,
		Material.AZURE_BLUET, Material.RED_TULIP, Material.ORANGE_TULIP, Material.WHITE_TULIP,
		Material.PINK_TULIP, Material.OXEYE_DAISY, Material.CORNFLOWER, Material.LILY_OF_THE_VALLEY,
		Material.WITHER_ROSE, Material.TORCHFLOWER);
	/** 兜底高花名单（TallFlowerBlock：向日葵/丁香/玫瑰丛/牡丹）。 */
	private static final Set<Material> FALLBACK_TALL_FLOWERS = Set.of(
		Material.SUNFLOWER, Material.LILAC, Material.ROSE_BUSH, Material.PEONY);

	private static final AtomicReference<Set<Material>> FLOWERS = new AtomicReference<>();
	private static final AtomicReference<Set<Material>> TALL_FLOWERS = new AtomicReference<>();

	private PlantNms() {
	}

	static boolean isFlower(Material m) {
		return set(FLOWERS, true).contains(m);
	}

	static boolean isTallFlower(Material m) {
		return set(TALL_FLOWERS, false).contains(m);
	}

	private static Set<Material> set(AtomicReference<Set<Material>> ref, boolean shortOnes) {
		Set<Material> s = ref.get();
		if (s == null) {
			synchronized (PlantNms.class) {
				if (ref.get() == null) {
					build();
				}
			}
			s = ref.get();
		}
		return s;
	}

	/** 懒解析原版类，遍历方块注册表按类分矮花/高花；任何失败兜底硬编码名单。 */
	private static void build() {
		Set<Material> f = new HashSet<>();
		Set<Material> t = new HashSet<>();
		try {
			Class<?> flower = Class.forName("net.minecraft.world.level.block.FlowerBlock");
			Class<?> tall = Class.forName("net.minecraft.world.level.block.TallFlowerBlock");
			Object blockReg = Class.forName("net.minecraft.core.registries.BuiltInRegistries").getField("BLOCK").get(null);
			Method stream = blockReg.getClass().getMethod("stream");
			Method getKey = blockReg.getClass().getMethod("getKey", Object.class);
			java.util.stream.Stream<?> blocks = (java.util.stream.Stream<?>) stream.invoke(blockReg);
			blocks.forEach(b -> {
				try {
					Object key = getKey.invoke(blockReg, b); // Identifier "minecraft:poppy"
					Material m = Material.matchMaterial(key.toString());
					if (m != null) {
						if (flower.isInstance(b)) {
							f.add(m);
						} else if (tall.isInstance(b)) {
							t.add(m);
						}
					}
				} catch (ReflectiveOperationException ignored) {
				}
			});
		} catch (Exception e) {
			f.addAll(FALLBACK_FLOWERS);
			t.addAll(FALLBACK_TALL_FLOWERS);
		}
		if (f.isEmpty()) {
			f.addAll(FALLBACK_FLOWERS);
		}
		if (t.isEmpty()) {
			t.addAll(FALLBACK_TALL_FLOWERS);
		}
		FLOWERS.set(java.util.Collections.unmodifiableSet(f));
		TALL_FLOWERS.set(java.util.Collections.unmodifiableSet(t));
	}
}
