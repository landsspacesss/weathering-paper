package dev.servercontent.weathering;

import org.bukkit.Chunk;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/** 每区块 16³ 子区块温湿度场（24 个垂直子区块，各持温度/湿度）。
 *  存 chunk PDC 为 INTEGER_ARRAY（×100 编码）。 */
public final class ClimateField {
	public static final int CELLS = 24;
	private static final NamespacedKey TEMP = new NamespacedKey("weathering", "clim_temp");
	private static final NamespacedKey HUM = new NamespacedKey("weathering", "clim_hum");

	public final double[] temp = new double[CELLS];
	public final double[] hum = new double[CELLS];

	public static ClimateField read(Chunk chunk) {
		PersistentDataContainer c = chunk.getPersistentDataContainer();
		ClimateField f = new ClimateField();
		int[] t = c.getOrDefault(TEMP, PersistentDataType.INTEGER_ARRAY, new int[CELLS]);
		int[] h = c.getOrDefault(HUM, PersistentDataType.INTEGER_ARRAY, new int[CELLS]);
		for (int i = 0; i < CELLS; i++) {
			f.temp[i] = t[i] / 100.0;
			f.hum[i] = h[i] / 100.0;
		}
		return f;
	}

	public void write(Chunk chunk) {
		int[] t = new int[CELLS];
		int[] h = new int[CELLS];
		for (int i = 0; i < CELLS; i++) {
			t[i] = (int) Math.round(temp[i] * 100);
			h[i] = (int) Math.round(hum[i] * 100);
		}
		PersistentDataContainer c = chunk.getPersistentDataContainer();
		c.set(TEMP, PersistentDataType.INTEGER_ARRAY, t);
		c.set(HUM, PersistentDataType.INTEGER_ARRAY, h);
	}
}
