package dev.servercontent.weathering;

import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** weathering 生态引擎 → Purpur 插件移植。植物扩散 + 荣枯腐化。 */
public final class WeatheringPlugin extends JavaPlugin {
	private static final NamespacedKey TRANSITION = new NamespacedKey("weathering", "transition");
	private static final NamespacedKey MOSS_COVER = new NamespacedKey("weathering", "moss_cover");
	private static final NamespacedKey AQUATIC_COVER = new NamespacedKey("weathering", "aquatic_cover");
	private static final int PASS_INTERVAL = 200; // 每 10s 一轮（TPS 优化）
	private static final int ROTATION = 3;        // 每轮只处理 1/3 区块，分摊负载
	private static final int MAX_BLOCKS = 16;
	private static final double TRANSITION_STEP = 0.02;

	private Archetype defaultArchetype;
	private final Map<String, Archetype> biomes = new HashMap<>();
	private double decayRate = 0.05;
	private int decayMaxRemovals = 8;
	private double protectionHeat = 0; // 玩家活动区保护，后续
	private boolean enclosedEnabled = false;
	private int enclosedMaxPerChunk = 8;
	private int floodRadius = 8;
	private double humidityBonus = 0.0;
	private List<EnclosedLogic.PatternSpec> enclosedPatterns = new java.util.ArrayList<>();
	private CoverLayers.CoverConfig coverConfig = new CoverLayers.CoverConfig(true, 0.5, 0.01, true, 0.4, true);
	private boolean cropsEnabled = true;
	private double cropMinNourish = 0.0;
	private int cropMaxPerPass = 4;
	private List<Material> cropBlocks = java.util.List.of(Material.WHEAT, Material.CARROTS, Material.POTATOES, Material.BEETROOTS);
	private boolean cactusEnabled = true;
	private int cactusMaxPerChunk = 8;
	private double cactusGrowthChance = 0.05;
	private double cactusFlowerChance = 0.02;
	private int cactusMaxFlowers = 4;
	private String defaultState = "grassland";
	private final Map<String, List<String>> statePatterns = new HashMap<>();
	private List<TransitionEngine.TransitionRule> transitions = new java.util.ArrayList<>();
	private static final double ENERGY_PER_TICK = 0.001;
	private static final double DROUGHT_RISE = 0.05;
	private static final double DROUGHT_DECAY = 0.02;
	private static final double HEAT_HALF_LIFE = 1200.0;
	private double globalRate = 1.0; // /weathering rate N，缩放生态速率

	private int taskId;

	@Override
	public void onEnable() {
		saveDefaultConfig();
		loadConfig();
		taskId = getServer().getScheduler().runTaskTimer(this, this::tickAll, 20L, PASS_INTERVAL).getTaskId();
		getLogger().info("weathering 植物扩散已启用");
	}

	private void loadConfig() {
		defaultArchetype = readArchetype(getConfig().getConfigurationSection("defaultArchetype"),
			new Archetype(List.of("grass", "flower"), 0.5, List.of("grass", "flower"),
				Map.of("grass", 1.0, "flower", 0.5, "fern", 1.0, "growth", 1.0, "flora", 1.0)));
		ConfigurationSection bio = getConfig().getConfigurationSection("biomes");
		if (bio != null) {
			for (String k : bio.getKeys(false)) {
				biomes.put(k.toLowerCase(), readArchetype(bio.getConfigurationSection(k), defaultArchetype));
			}
		}
		decayRate = getConfig().getDouble("decay.rate", 0.05);
		decayMaxRemovals = getConfig().getInt("decay.maxRemovals", 8);
		enclosedEnabled = getConfig().getBoolean("enclosedSpace.enabled", false);
		enclosedMaxPerChunk = getConfig().getInt("enclosedSpace.maxPerChunk", 8);
		floodRadius = getConfig().getInt("enclosedSpace.floodRadius", 8);
		humidityBonus = getConfig().getDouble("enclosedSpace.humidityBonus", 0.0);
		enclosedPatterns = readPatterns(getConfig().getConfigurationSection("enclosedSpace.patterns"));
		boolean mossOn = getConfig().getBoolean("coverLayers.moss.enabled", true);
		boolean aquaOn = getConfig().getBoolean("coverLayers.aquatic.enabled", true);
		boolean vineOn = getConfig().getBoolean("coverLayers.vine.enabled", true);
		coverConfig = new CoverLayers.CoverConfig(
			mossOn, getConfig().getDouble("coverLayers.moss.maxCoverage", 0.5), getConfig().getDouble("coverLayers.moss.decayRate", 0.01),
			aquaOn, getConfig().getDouble("coverLayers.aquatic.maxCoverage", 0.4),
			vineOn);
		cropsEnabled = getConfig().getBoolean("crops.enabled", true);
		cropMinNourish = getConfig().getDouble("crops.minNourish", 0.0);
		cropMaxPerPass = getConfig().getInt("crops.maxPerPass", 4);
		List<Material> blocks = new java.util.ArrayList<>();
		for (String id : getConfig().getStringList("crops.blocks")) {
			Material m = Material.matchMaterial(id);
			if (m != null) {
				blocks.add(m);
			}
		}
		if (!blocks.isEmpty()) {
			cropBlocks = blocks;
		}
		defaultState = getConfig().getString("defaultState", "grassland");
		ConfigurationSection states = getConfig().getConfigurationSection("states");
		if (states != null) {
			for (String k : states.getKeys(false)) {
				ConfigurationSection s = states.getConfigurationSection(k);
				if (s != null) {
					statePatterns.put(k, s.getStringList("targetPattern"));
				}
			}
		}
		transitions = readTransitions(getConfig().getConfigurationSection("transitions"));
		cactusEnabled = getConfig().getBoolean("cactus.enabled", true);
		cactusMaxPerChunk = getConfig().getInt("cactus.maxPerChunk", 8);
		cactusGrowthChance = getConfig().getDouble("cactus.growthChance", 0.05);
		cactusFlowerChance = getConfig().getDouble("cactus.flowerChance", 0.02);
		cactusMaxFlowers = getConfig().getInt("cactus.maxFlowersPerChunk", 4);
	}

	private List<TransitionEngine.TransitionRule> readTransitions(ConfigurationSection s) {
		List<TransitionEngine.TransitionRule> out = new java.util.ArrayList<>();
		if (s == null) {
			return out;
		}
		for (String k : s.getKeys(false)) {
			ConfigurationSection r = s.getConfigurationSection(k);
			if (r == null) {
				continue;
			}
			ConfigurationSection req = r.getConfigurationSection("requires");
			TransitionEngine.Requirement requirement = req == null
				? TransitionEngine.Requirement.none()
				: new TransitionEngine.Requirement(
					req.getDouble("minSunEnergy", -1), req.getDouble("minHumidityEnergy", -1),
					req.getDouble("minMoistureStress", -1), req.getDouble("maxMoistureStress", -1));
			out.add(new TransitionEngine.TransitionRule(
				r.getString("from", defaultState), r.getString("to", defaultState),
				r.getStringList("archetypes"), r.getLong("minStayTicks", 0),
				r.getInt("priority", 0), r.getDouble("rate", 0.5), requirement));
		}
		return out;
	}

	private List<EnclosedLogic.PatternSpec> readPatterns(ConfigurationSection s) {
		List<EnclosedLogic.PatternSpec> out = new java.util.ArrayList<>();
		if (s == null) {
			return out;
		}
		for (String k : s.getKeys(false)) {
			ConfigurationSection p = s.getConfigurationSection(k);
			if (p == null) {
				continue;
			}
			out.add(new EnclosedLogic.PatternSpec(
				p.getInt("minLight", -1),
				p.getInt("maxLight", -1),
				p.getDouble("minHumidity", -1),
				p.getDouble("maxHumidity", -1),
				p.getStringList("floor"),
				p.getStringList("ceiling"),
				p.getStringList("wall")));
		}
		return out;
	}

	private Archetype readArchetype(ConfigurationSection s, Archetype fallback) {
		if (s == null) {
			return fallback;
		}
		List<String> pattern = s.getStringList("targetPattern");
		if (pattern.isEmpty()) {
			pattern = fallback.targetPattern();
		}
		List<String> nativePlants = s.getStringList("nativePlants");
		if (nativePlants.isEmpty()) {
			nativePlants = fallback.nativePlants();
		}
		double density = s.getDouble("targetDensity", fallback.targetDensity());
		Map<String, Double> scale = new HashMap<>();
		scale.put("grass", s.getDouble("scale.grass", fallback.scale().getOrDefault("grass", 1.0)));
		scale.put("flower", s.getDouble("scale.flower", fallback.scale().getOrDefault("flower", 1.0)));
		scale.put("fern", s.getDouble("scale.fern", fallback.scale().getOrDefault("fern", 1.0)));
		scale.put("growth", s.getDouble("scale.growth", fallback.scale().getOrDefault("growth", 1.0)));
		scale.put("flora", s.getDouble("scale.flora", fallback.scale().getOrDefault("flora", 1.0)));
		scale.put("moss", s.getDouble("scale.moss", fallback.scale().getOrDefault("moss", 1.0)));
		scale.put("vine", s.getDouble("scale.vine", fallback.scale().getOrDefault("vine", 0.0)));
		scale.put("crop", s.getDouble("scale.crop", fallback.scale().getOrDefault("crop", 1.0)));
		return new Archetype(pattern, density, nativePlants, scale);
	}

	@Override
	public void onDisable() {
		if (taskId >= 0) {
			getServer().getScheduler().cancelTask(taskId);
		}
	}

	private void tickAll() {
		long now = getServer().getCurrentTick();
		long rotation = now / PASS_INTERVAL; // 每轮轮转偏移
		for (World world : getServer().getWorlds()) {
			Random rng = new Random();
			for (Chunk chunk : world.getLoadedChunks()) {
				// 每轮只处理 1/ROTATION 区块，避免一次 pass 处理全部加载区块拖低 TPS
				if (((chunk.getX() + chunk.getZ() + rotation) & Integer.MAX_VALUE) % ROTATION != 0) {
					continue;
				}
				processChunk(world, chunk, rng, now);
			}
		}
	}

	/** 完整生态管线：能量积累 → 干旱压力 → 热度衰减 → 状态迁移 → 进度淡入 → 各 pass。 */
	private void processChunk(World world, Chunk chunk, Random rng, long now) {
		if (!world.isChunkLoaded(chunk.getX(), chunk.getZ())) {
			return;
		}
		EcoCell cell = EcoCell.read(chunk);
		long dt = now - cell.lastPassTick;
		if (dt <= 0) {
			cell.lastPassTick = now;
			cell.write(chunk);
			return;
		}
		dt = Math.min(dt, 24000L);
		cell.lastPassTick = now;
		if (cell.since == 0) {
			cell.since = now;
		}
		double seconds = dt / 20.0;
		// 热度衰减 + 玩家活动区保护
		cell.protectionHeat = LogisticGrowth.halfLifeDecay(cell.protectionHeat, seconds, HEAT_HALF_LIFE);
		if (playersNear(world, chunk)) {
			cell.protectionHeat = Math.min(1.0, cell.protectionHeat + 0.05 * seconds);
		}
		// 能量积累（阳光/湿度）+ 干旱压力
		int bx = chunk.getX() * 16 + 8;
		int bz = chunk.getZ() * 16 + 8;
		int by = world.getHighestBlockYAt(bx, bz);
		double humidityFactor = climateHumidity(world, bx, by, bz);
		double light = world.getBlockAt(bx, by + 1, bz).getLightLevel();
		cell.humidityEnergy += humidityFactor * ENERGY_PER_TICK * dt * globalRate;
		cell.sunEnergy += (light / 15.0) * ENERGY_PER_TICK * dt * globalRate;
		if (humidityFactor < 0.30) {
			cell.moistureStress = Math.min(1.0, cell.moistureStress + DROUGHT_RISE * seconds);
		} else {
			cell.moistureStress = Math.max(0.0, cell.moistureStress - DROUGHT_DECAY * seconds);
		}
		// 状态迁移（确定性种子）
		long stayTicks = now - cell.since;
		String archetypeId = biomeKey(world, bx, by, bz);
		Random transRng = new Random(now ^ ((long) chunk.getX() * 31 + chunk.getZ()));
		String next = TransitionEngine.evaluate(transitions, cell.state, archetypeId,
			cell.sunEnergy, cell.humidityEnergy, cell.moistureStress, stayTicks, transRng);
		if (next != null && !next.equals(cell.state)) {
			cell.state = next;
			cell.transitionProgress = 0.0;
			cell.since = now;
		}
		cell.transitionProgress = LogisticGrowth.step(cell.transitionProgress, 1.0, 0.01, seconds);
		// 各 pass：用状态 targetPattern + 群系 archetype（密度/本土/scale）
		Archetype arch = archetypeFor(world, chunk);
		List<String> pattern = statePatterns.getOrDefault(cell.state, defaultPattern());
		PlantSpread.PlantResult r = PlantSpread.spread(world, chunk, cell.transitionProgress, pattern, arch, cell.protectionHeat, rng, MAX_BLOCKS);
		NaturalDecay.apply(world, chunk, r.existing(), r.densityTarget(), decayRate, decayMaxRemovals, cell.protectionHeat, arch.nativePlants(), rng);
		if (enclosedEnabled && !enclosedPatterns.isEmpty()) {
			EnclosedSpace.apply(world, chunk, enclosedPatterns, humidityBonus, enclosedMaxPerChunk, floodRadius, cell.protectionHeat, rng, MAX_BLOCKS);
		}
		double mossCover = chunk.getPersistentDataContainer().getOrDefault(MOSS_COVER, PersistentDataType.DOUBLE, 0.0);
		double aquaCover = chunk.getPersistentDataContainer().getOrDefault(AQUATIC_COVER, PersistentDataType.DOUBLE, 0.0);
		double[] coverage = {mossCover, aquaCover};
		CoverLayers.apply(world, chunk, coverConfig, arch, cell.protectionHeat, coverage, rng, MAX_BLOCKS);
		chunk.getPersistentDataContainer().set(MOSS_COVER, PersistentDataType.DOUBLE, coverage[0]);
		chunk.getPersistentDataContainer().set(AQUATIC_COVER, PersistentDataType.DOUBLE, coverage[1]);
		if (cropsEnabled) {
			double cropScale = arch.scale().getOrDefault("crop", 1.0);
			CropNourishment.apply(world, chunk, cropBlocks, cropScale, cropMinNourish, cropMaxPerPass, floodRadius, rng, MAX_BLOCKS);
		}
		if (cactusEnabled && arch.nativePlants().contains("cactus")) {
			CactusLifecycle.apply(world, chunk, cactusGrowthChance, cactusFlowerChance,
				cactusMaxPerChunk, cactusMaxFlowers, rng, MAX_BLOCKS);
		}
		cell.write(chunk);
	}

	private List<String> defaultPattern() {
		return statePatterns.getOrDefault(defaultState, java.util.List.of("grass", "flower"));
	}

	private boolean playersNear(World world, Chunk chunk) {
		double cx = chunk.getX() * 16 + 8;
		double cz = chunk.getZ() * 16 + 8;
		for (org.bukkit.entity.Player p : getServer().getOnlinePlayers()) {
			if (p.getWorld() == world) {
				double dx = p.getLocation().getX() - cx;
				double dz = p.getLocation().getZ() - cz;
				if (dx * dx + dz * dz < 40 * 40) {
					return true;
				}
			}
		}
		return false;
	}

	private double climateHumidity(World world, int x, int y, int z) {
		return 0.4; // 简化：群系湿度采样后续细化
	}

	private String biomeKey(World world, int x, int y, int z) {
		return world.getBiome(x, y, z).getKey().getKey();
	}

	private Archetype archetypeFor(World world, Chunk chunk) {
		int bx = chunk.getX() * 16 + 8;
		int bz = chunk.getZ() * 16 + 8;
		Biome b = world.getBiome(bx, world.getHighestBlockYAt(bx, bz), bz);
		return biomes.getOrDefault(b.getKey().getKey(), defaultArchetype);
	}

	/** 命令：/weathering rate [N] | status [x z] | reload | spread|buildtest <x> <z>。 */
	@Override
	public boolean onCommand(org.bukkit.command.CommandSender sender, org.bukkit.command.Command command, String label, String[] args) {
		if (args.length == 0 || !sender.isOp()) {
			return true;
		}
		switch (args[0].toLowerCase()) {
			case "rate" -> {
				if (args.length >= 2) {
					try {
						globalRate = Math.max(0.0, Math.min(10.0, Double.parseDouble(args[1])));
					} catch (NumberFormatException e) {
						sender.sendMessage("速率需为数字 0-10");
						return true;
					}
				}
				sender.sendMessage("全局速率 = " + globalRate);
				return true;
			}
			case "reload" -> {
				reloadConfig();
				loadConfig();
				sender.sendMessage("已重载配置（速率保持 " + globalRate + "）");
				return true;
			}
			case "status" -> {
				int x;
				int z;
				if (args.length >= 3) {
					try {
						x = Integer.parseInt(args[1]);
						z = Integer.parseInt(args[2]);
					} catch (NumberFormatException e) {
						sender.sendMessage("坐标需为整数");
						return true;
					}
				} else if (sender instanceof org.bukkit.entity.Player p) {
					x = p.getLocation().getBlockX();
					z = p.getLocation().getBlockZ();
				} else {
					sender.sendMessage("控制台需指定 /weathering status <x> <z>");
					return true;
				}
				World w = getServer().getWorlds().get(0);
				Chunk c = w.getChunkAt(x >> 4, z >> 4);
				EcoCell cell = EcoCell.read(c);
				Biome b = w.getBiome(x, w.getHighestBlockYAt(x, z), z);
				sender.sendMessage("chunk " + (x >> 4) + "," + (z >> 4)
					+ " biome=" + b.getKey().getKey()
					+ " state=" + cell.state
					+ " trans=" + String.format("%.2f", cell.transitionProgress)
					+ " sun=" + String.format("%.2f", cell.sunEnergy)
					+ " hum=" + String.format("%.2f", cell.humidityEnergy)
					+ " stress=" + String.format("%.2f", cell.moistureStress)
					+ " rate=" + globalRate);
				return true;
			}
			case "spread", "buildtest" -> {
				if (args.length < 3) {
					sender.sendMessage("用法: /weathering " + args[0] + " <x> <z>");
					return true;
				}
				try {
					int x = Integer.parseInt(args[1]);
					int z = Integer.parseInt(args[2]);
					World w = getServer().getWorlds().get(0);
					Chunk c = w.getChunkAt(x >> 4, z >> 4); // 加载区块
					if (args[0].equalsIgnoreCase("buildtest")) {
						buildTestPlatform(w, x, z);
					}
					Archetype arch = archetypeFor(w, c);
					List<String> pattern = defaultPattern();
					java.util.List<Material> targets = PlantSpread.resolveTargets(w, c, pattern);
					PlantSpread.PlantResult r = PlantSpread.spread(w, c, 1.0, pattern, arch, 0.0, new Random(), 32);
					int top = w.getHighestBlockYAt(x, z);
					sender.sendMessage("spread chunk " + (x >> 4) + "," + (z >> 4) + " changes=" + r.changes()
						+ " targets=" + targets + " topY=" + top + " block@=" + w.getBlockAt(x, top, z).getType());
				} catch (NumberFormatException e) {
					sender.sendMessage("坐标需为整数");
				}
				return true;
			}
			default -> sender.sendMessage("用法: /weathering rate [N] | status [x z] | reload | spread <x> <z> | buildtest <x> <z>");
		}
		return true;
	}

	/** 命令补全。 */
	@Override
	public List<String> onTabComplete(org.bukkit.command.CommandSender sender, org.bukkit.command.Command command, String alias, String[] args) {
		if (args.length == 1) {
			return java.util.List.of("rate", "status", "reload", "spread", "buildtest").stream()
				.filter(s -> s.startsWith(args[0].toLowerCase())).toList();
		}
		return java.util.List.of();
	}

	/** 在加载的区块里建一块实心 dirt 平台 + 草种（供测试）。 */
	private static void buildTestPlatform(World w, int x, int z) {
		for (int dx = -5; dx <= 5; dx++) {
			for (int dz = -5; dz <= 5; dz++) {
				w.getBlockAt(x + dx, 100, z + dz).setType(org.bukkit.Material.DIRT);
				w.getBlockAt(x + dx, 101, z + dz).setType(org.bukkit.Material.AIR);
			}
		}
		w.getBlockAt(x, 101, z).setType(org.bukkit.Material.SHORT_GRASS);
		w.getBlockAt(x + 3, 101, z).setType(org.bukkit.Material.SHORT_GRASS);
		w.getBlockAt(x, 101, z + 3).setType(org.bukkit.Material.SHORT_GRASS);
		w.getBlockAt(x + 3, 101, z + 3).setType(org.bukkit.Material.SHORT_GRASS);
	}
}
