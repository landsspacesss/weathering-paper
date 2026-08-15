package dev.servercontent.weathering;

import org.bukkit.Chunk;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/** 每区块生态状态（存 chunk PDC）。对应原版 EcoCell 的植物扩散相关字段。 */
public final class EcoCell {
	private static final NamespacedKey STATE = new NamespacedKey("weathering", "state");
	private static final NamespacedKey PROGRESS = new NamespacedKey("weathering", "progress");
	private static final NamespacedKey SUN = new NamespacedKey("weathering", "sun");
	private static final NamespacedKey HUMIDITY = new NamespacedKey("weathering", "humidity");
	private static final NamespacedKey STRESS = new NamespacedKey("weathering", "stress");
	private static final NamespacedKey HEAT = new NamespacedKey("weathering", "heat");
	private static final NamespacedKey SINCE = new NamespacedKey("weathering", "since");
	private static final NamespacedKey LAST_PASS = new NamespacedKey("weathering", "last_pass");
	private static final NamespacedKey ENCL_TEMP = new NamespacedKey("weathering", "encl_temp");
	private static final NamespacedKey ENCL_HUM = new NamespacedKey("weathering", "encl_hum");

	public String state = "grassland";
	public double transitionProgress = 0.0;
	public double sunEnergy = 0.0;
	public double humidityEnergy = 0.0;
	public double moistureStress = 0.0;
	public double protectionHeat = 0.0;
	public double enclosedTemp = 0.0;
	public double enclosedHumidity = 0.0;
	public long since;
	public long lastPassTick;

	public static EcoCell read(Chunk chunk) {
		PersistentDataContainer c = chunk.getPersistentDataContainer();
		EcoCell cell = new EcoCell();
		cell.state = c.getOrDefault(STATE, PersistentDataType.STRING, "grassland");
		cell.transitionProgress = c.getOrDefault(PROGRESS, PersistentDataType.DOUBLE, 0.0);
		cell.sunEnergy = c.getOrDefault(SUN, PersistentDataType.DOUBLE, 0.0);
		cell.humidityEnergy = c.getOrDefault(HUMIDITY, PersistentDataType.DOUBLE, 0.0);
		cell.moistureStress = c.getOrDefault(STRESS, PersistentDataType.DOUBLE, 0.0);
		cell.protectionHeat = c.getOrDefault(HEAT, PersistentDataType.DOUBLE, 0.0);
		cell.enclosedTemp = c.getOrDefault(ENCL_TEMP, PersistentDataType.DOUBLE, 0.0);
		cell.enclosedHumidity = c.getOrDefault(ENCL_HUM, PersistentDataType.DOUBLE, 0.0);
		cell.since = c.getOrDefault(SINCE, PersistentDataType.LONG, 0L);
		cell.lastPassTick = c.getOrDefault(LAST_PASS, PersistentDataType.LONG, 0L);
		return cell;
	}

	public void write(Chunk chunk) {
		PersistentDataContainer c = chunk.getPersistentDataContainer();
		c.set(STATE, PersistentDataType.STRING, state);
		c.set(PROGRESS, PersistentDataType.DOUBLE, transitionProgress);
		c.set(SUN, PersistentDataType.DOUBLE, sunEnergy);
		c.set(HUMIDITY, PersistentDataType.DOUBLE, humidityEnergy);
		c.set(STRESS, PersistentDataType.DOUBLE, moistureStress);
		c.set(HEAT, PersistentDataType.DOUBLE, protectionHeat);
		c.set(ENCL_TEMP, PersistentDataType.DOUBLE, enclosedTemp);
		c.set(ENCL_HUM, PersistentDataType.DOUBLE, enclosedHumidity);
		c.set(SINCE, PersistentDataType.LONG, since);
		c.set(LAST_PASS, PersistentDataType.LONG, lastPassTick);
	}
}
