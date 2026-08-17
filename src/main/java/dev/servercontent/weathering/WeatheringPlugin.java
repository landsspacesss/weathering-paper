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
	private List<Archetype> climateFallbacks = new java.util.ArrayList<>();
	private double decayRate = 0.05;
	private int decayMaxRemovals = 8;
	private double protectionHeat = 0; // 玩家活动区保护，后续
	private boolean enclosedEnabled = false;
	private int enclosedMaxPerChunk = 8;
	private int floodRadius = 8;
	private double humidityBonus = 0.0;
	private boolean growCaves = false; // 天然洞穴默认不生长地衣/蘑菇（暗湿图案）
	private ClimateConfig climateConfig = ClimateConfig.DEFAULT;
	private EnclosedClimateConfig enclClimate = EnclosedClimateConfig.DEFAULT;
	private List<EnclosedLogic.PatternSpec> enclosedPatterns = new java.util.ArrayList<>();
	private CoverLayers.CoverConfig coverConfig = new CoverLayers.CoverConfig(true, 0.5, 0.01, true, 0.4, 3.0, true);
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
	private List<String> configErrors = new java.util.ArrayList<>();
	private byte[] lastGoodConfig = null; // 上次校验通过的配置快照，reload 失败时回滚到它

	// 离线补算：区块远离玩家时也演化（对应原版 TimeBudgetScheduler catch-up）
	private static final long CATCH_UP_TRIGGER_TICKS = 5L * 60L * 20L;   // 离开 5 分钟即补算
	private static final long CATCH_UP_MAX_ELAPSED_TICKS = 3L * 24_000L; // 最多补 3 游戏天
	private static final long CATCH_UP_STEP_TICKS = 20L * 60L;           // 每步 1 游戏分钟
	private static final int CATCH_UP_MAX_QUEUE = 512;
	private static final int CATCH_UP_MAX_STEPS_PER_PASS = 60;           // 每 pass 每区块最多推进 1 小时
	private static final int CATCH_UP_MAX_CHUNKS_PER_PASS = 4;           // 每 pass 最多补 4 个区块（防卡）
	private final java.util.ArrayDeque<CatchUp> catchUpQueue = new java.util.ArrayDeque<>();
	private final java.util.Set<Long> catchUpQueued = new java.util.HashSet<>();

	private int taskId;

	@Override
	public void onEnable() {
		saveDefaultConfig();
		loadConfig();
		if (!configErrors.isEmpty()) {
			getLogger().warning("配置存在 " + configErrors.size() + " 处错误，可能按默认值/兜底运行：");
			for (String e : configErrors) {
				getLogger().warning("  - " + e);
			}
		}
		getServer().getPluginManager().registerEvents(new org.bukkit.event.Listener() {
			@org.bukkit.event.EventHandler
			public void onLoad(org.bukkit.event.world.ChunkLoadEvent e) {
				queueCatchUp(e.getChunk());
			}
		}, this);
		// 记录"上次校验通过的配置"，供 /reload 失败时回滚
		if (configErrors.isEmpty()) {
			lastGoodConfig = readConfigFileBytes();
		}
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
		climateFallbacks = new java.util.ArrayList<>();
		ConfigurationSection fbSection = getConfig().getConfigurationSection("climateFallbacks");
		if (fbSection != null) {
			for (String k : fbSection.getKeys(false)) {
				climateFallbacks.add(readArchetype(fbSection.getConfigurationSection(k), defaultArchetype));
			}
		}
		decayRate = getConfig().getDouble("decay.rate", 0.05);
		decayMaxRemovals = getConfig().getInt("decay.maxRemovals", 8);
		enclosedEnabled = getConfig().getBoolean("enclosedSpace.enabled", false);
		enclosedMaxPerChunk = getConfig().getInt("enclosedSpace.maxPerChunk", 8);
		floodRadius = getConfig().getInt("enclosedSpace.floodRadius", 8);
		humidityBonus = getConfig().getDouble("enclosedSpace.humidityBonus", 0.0);
		growCaves = getConfig().getBoolean("enclosedSpace.growCaves", false);
		enclosedPatterns = readPatterns(getConfig().getConfigurationSection("enclosedSpace.patterns"));
		climateConfig = readClimateConfig(getConfig().getConfigurationSection("climate"));
		enclClimate = new EnclosedClimateConfig(
			getConfig().getDouble("enclosedSpace.climate.coolingPerBlock", EnclosedClimateConfig.DEFAULT.coolingPerBlock()),
			getConfig().getDouble("enclosedSpace.climate.depthWetPerBlock", EnclosedClimateConfig.DEFAULT.depthWetPerBlock()),
			getConfig().getDouble("enclosedSpace.climate.evolutionRate", EnclosedClimateConfig.DEFAULT.evolutionRate()));
		boolean mossOn = getConfig().getBoolean("coverLayers.moss.enabled", true);
		boolean aquaOn = getConfig().getBoolean("coverLayers.aquatic.enabled", true);
		boolean vineOn = getConfig().getBoolean("coverLayers.vine.enabled", true);
		coverConfig = new CoverLayers.CoverConfig(
			mossOn, getConfig().getDouble("coverLayers.moss.maxCoverage", 0.5), getConfig().getDouble("coverLayers.moss.decayRate", 0.01),
			aquaOn, getConfig().getDouble("coverLayers.aquatic.maxCoverage", 0.4),
			getConfig().getDouble("coverLayers.aquatic.minHumidityEnergy", 3.0),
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
		configErrors = validateConfig();
	}

	/** 校验解析后的配置，返回错误列表；无错误返回空表。坏配置不该静默生效。 */
	private List<String> validateConfig() {
		List<String> errors = new java.util.ArrayList<>();
		if (defaultArchetype.targetDensity() < 0.0) {
			errors.add("defaultArchetype.targetDensity 不能为负");
		}
		for (var e : biomes.entrySet()) {
			if (e.getValue().targetDensity() < 0.0) {
				errors.add("biome '" + e.getKey() + "' targetDensity 不能为负");
			}
		}
		if (climateConfig.heatBonus() < 0 || climateConfig.heatBonusMax() < 0
			|| climateConfig.waterPerBlockHumidity() < 0 || climateConfig.waterHumidityMax() < 0) {
			errors.add("climate 的 heatBonus/heatBonusMax/waterPerBlockHumidity/waterHumidityMax 不能为负");
		}
		if (climateConfig.heatRadius() < 0 || climateConfig.waterRadius() < 0) {
			errors.add("climate 的 heatRadius/waterRadius 不能为负");
		}
		if (decayRate < 0.0 || decayRate > 1.0) {
			errors.add("decay.rate 应在 [0,1]");
		}
		if (decayMaxRemovals < 0) {
			errors.add("decay.maxRemovals 不能为负");
		}
		if (enclosedMaxPerChunk < 0 || floodRadius < 0) {
			errors.add("enclosedSpace 的 maxPerChunk/floodRadius 不能为负");
		}
		if (humidityBonus < 0.0 || humidityBonus > 1.0) {
			errors.add("enclosedSpace.humidityBonus 应在 [0,1]");
		}
		if (cactusGrowthChance < 0.0 || cactusGrowthChance > 1.0
			|| cactusFlowerChance < 0.0 || cactusFlowerChance > 1.0) {
			errors.add("cactus 的 growthChance/flowerChance 应在 [0,1]");
		}
		if (cropMaxPerPass < 0) {
			errors.add("crops.maxPerPass 不能为负");
		}
		// 状态引用校验
		java.util.Set<String> defined = new java.util.HashSet<>(statePatterns.keySet());
		defined.add(defaultState);
		errors.addAll(TransitionEngine.validateStateRefs(transitions, defined));
		return errors;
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

	private ClimateConfig readClimateConfig(ConfigurationSection s) {
		if (s == null) {
			return ClimateConfig.DEFAULT;
		}
		return new ClimateConfig(
			s.getDouble("heatBonus", ClimateConfig.DEFAULT.heatBonus()),
			s.getDouble("heatBonusMax", ClimateConfig.DEFAULT.heatBonusMax()),
			s.getInt("heatRadius", ClimateConfig.DEFAULT.heatRadius()),
			s.getStringList("heatTags"),
			s.getDouble("waterPerBlockHumidity", ClimateConfig.DEFAULT.waterPerBlockHumidity()),
			s.getDouble("waterHumidityMax", ClimateConfig.DEFAULT.waterHumidityMax()),
			s.getInt("waterRadius", ClimateConfig.DEFAULT.waterRadius()));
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
		scale.put("aquatic", s.getDouble("scale.aquatic", fallback.scale().getOrDefault("aquatic", 0.0)));
		Archetype.ClimateFallback fb = null;
		if (s.contains("climateFallback")) {
			fb = new Archetype.ClimateFallback(
				s.getDouble("climateFallback.minTemp", 0.0),
				s.getDouble("climateFallback.minDownfall", 0.0));
		}
		return new Archetype(pattern, density, nativePlants, scale, fb);
	}

	@Override
	public void onDisable() {
		if (taskId >= 0) {
			getServer().getScheduler().cancelTask(taskId);
		}
	}

	private void tickAll() {
		drainCatchUp();
		for (World world : getServer().getWorlds()) {
			long now = world.getFullTime(); // 持久游戏时间：只在运行期前进，重启不误触发补算
			long rotation = now / PASS_INTERVAL; // 每轮轮转偏移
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

	/** 区块加载时，若之前处理过且离开较久（超过触发阈值）则入补算队列。
	 *  新生成区块（lastPassTick=0）不补算，正常从 0 起步。 */
	private void queueCatchUp(Chunk chunk) {
		World world = chunk.getWorld();
		long now = world.getFullTime();
		EcoCell cell = EcoCell.read(chunk);
		if (cell.lastPassTick <= 0 || now - cell.lastPassTick < CATCH_UP_TRIGGER_TICKS) {
			return;
		}
		long packed = ((long) chunk.getX() << 32) | (chunk.getZ() & 0xffffffffL);
		if (catchUpQueued.size() >= CATCH_UP_MAX_QUEUE || !catchUpQueued.add(packed)) {
			return;
		}
		catchUpQueue.addLast(new CatchUp(world, chunk.getX(), chunk.getZ()));
	}

	/** 增量补算：把离开期间的时间按游戏分钟逐步推进区块演化（每 pass 限流，防卡）。 */
	private void drainCatchUp() {
		int chunks = 0;
		while (!catchUpQueue.isEmpty() && chunks < CATCH_UP_MAX_CHUNKS_PER_PASS) {
			CatchUp c = catchUpQueue.poll();
			World world = c.world();
			long packed = ((long) c.x() << 32) | (c.z() & 0xffffffffL);
			catchUpQueued.remove(packed);
			if (world == null || !world.isChunkLoaded(c.x(), c.z())) {
				continue; // 世界/区块已卸载：取消
			}
			Chunk chunk = world.getChunkAt(c.x(), c.z());
			long now = world.getFullTime();
			EcoCell cell = EcoCell.read(chunk);
			long elapsed = now - cell.lastPassTick;
			if (cell.lastPassTick <= 0 || elapsed <= CATCH_UP_TRIGGER_TICKS) {
				continue;
			}
			long simulated = Math.min(elapsed, CATCH_UP_MAX_ELAPSED_TICKS);
			long startNow = now - simulated;
			int steps = (int) Math.min(CATCH_UP_MAX_STEPS_PER_PASS, simulated / CATCH_UP_STEP_TICKS);
			Random rng = new Random();
			for (int i = 1; i <= steps; i++) {
				processChunk(world, chunk, rng, startNow + i * CATCH_UP_STEP_TICKS);
			}
			// 若还有大量剩余时间，重新入队下个 pass 继续补
			if (simulated > steps * CATCH_UP_STEP_TICKS && catchUpQueued.size() < CATCH_UP_MAX_QUEUE) {
				catchUpQueued.add(packed);
				catchUpQueue.addLast(c);
			}
			chunks++;
		}
	}

	/** 补算队列项。 */
	private record CatchUp(World world, int x, int z) {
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
		ClimateSampler.Sampled climate = MicroClimate.sample(world, bx, by, bz, climateConfig);
		double humidityFactor = climate.biomeHumidity();
		double light = climate.light();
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
			// 默认天然洞穴不生长地衣/蘑菇：growCaves=false 时跳过暗湿(洞穴)图案，只留明亮温室图案
			List<EnclosedLogic.PatternSpec> patterns = growCaves
				? enclosedPatterns
				: enclosedPatterns.stream().filter(p -> !EnclosedLogic.isCavePattern(p)).toList();
			if (!patterns.isEmpty()) {
				EnclosedSpace.apply(world, chunk, cell, patterns, humidityBonus, enclosedMaxPerChunk, floodRadius, cell.protectionHeat, dt, rng, MAX_BLOCKS, climateConfig, enclClimate);
			}
		}
		double mossCover = chunk.getPersistentDataContainer().getOrDefault(MOSS_COVER, PersistentDataType.DOUBLE, 0.0);
		double aquaCover = chunk.getPersistentDataContainer().getOrDefault(AQUATIC_COVER, PersistentDataType.DOUBLE, 0.0);
		double[] coverage = {mossCover, aquaCover};
		CoverLayers.apply(world, chunk, coverConfig, arch, cell.protectionHeat, cell.humidityEnergy, coverage, rng, MAX_BLOCKS);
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

	/** 用空气填充一个轴对齐区域（清空残留方块，避免干扰演示/推理）。 */
	private static void fillAir(World w, int x1, int x2, int y1, int y2, int z1, int z2) {
		for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
			for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
				for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
					w.getBlockAt(x, y, z).setType(Material.AIR);
				}
			}
		}
	}

	private static boolean isLog(World w, int x, int y, int z) {
		return w.getBlockAt(x, y, z).getType().name().endsWith("_LOG");
	}

	private static boolean isLeaves(World w, int x, int y, int z) {
		return w.getBlockAt(x, y, z).getType().name().endsWith("_LEAVES");
	}

	private static Material logMaterialFor(String id) {
		return switch (id) {
			case "oak" -> Material.OAK_LOG;
			case "birch" -> Material.BIRCH_LOG;
			case "spruce", "pine" -> Material.SPRUCE_LOG;
			case "jungle" -> Material.JUNGLE_LOG;
			case "acacia" -> Material.ACACIA_LOG;
			case "dark_oak" -> Material.DARK_OAK_LOG;
			case "cherry" -> Material.CHERRY_LOG;
			default -> Material.OAK_LOG;
		};
	}

	private static Material leafMaterialFor(String id) {
		return switch (id) {
			case "oak" -> Material.OAK_LEAVES;
			case "birch" -> Material.BIRCH_LEAVES;
			case "spruce", "pine" -> Material.SPRUCE_LEAVES;
			case "jungle" -> Material.JUNGLE_LEAVES;
			case "acacia" -> Material.ACACIA_LEAVES;
			case "dark_oak" -> Material.DARK_OAK_LEAVES;
			case "cherry" -> Material.CHERRY_LEAVES;
			default -> Material.OAK_LEAVES;
		};
	}

	/** 从原木材质推断树种（oak_log→oak 等），无法识别返回 null。 */
	private static TreeTrunkInfer.SpeciesInfo inferSpeciesFromLog(World w, int x, int y, int z) {
		String name = w.getBlockAt(x, y, z).getType().name();
		String id = switch (name) {
			case "OAK_LOG" -> "oak";
			case "BIRCH_LOG" -> "birch";
			case "SPRUCE_LOG" -> "spruce";
			case "JUNGLE_LOG" -> "jungle";
			case "ACACIA_LOG" -> "acacia";
			case "DARK_OAK_LOG" -> "dark_oak";
			case "CHERRY_LOG" -> "cherry";
			default -> null;
		};
		return id == null ? null : TreeTrunkInfer.SpeciesInfo.byId(id);
	}

	/** 解包 TreeTrunkInfer.pack 编码的坐标（floorMod/floorDiv 处理负坐标）。 */
	private static int[] unpack(long key) {
		long k = key;
		int z = (int) Math.floorMod(k, 4096L);
		k = Math.floorDiv(k, 4096L);
		int y = (int) Math.floorMod(k, 4096L);
		k = Math.floorDiv(k, 4096L);
		return new int[]{(int) k, y, z};
	}

	/** 从原点向上扫描世界原木（3×3×3 26邻，dy 0..1），返回原木位置集合。 */
	private static java.util.Set<Long> scanWorldLogs(World w, int x, int y, int z) {
		java.util.Set<Long> logs = new java.util.HashSet<>();
		java.util.Deque<int[]> queue = new java.util.ArrayDeque<>();
		java.util.Set<Long> visited = new java.util.HashSet<>();
		queue.add(new int[]{x, y, z});
		visited.add(TreeTrunkInfer.pack(x, y, z));
		logs.add(TreeTrunkInfer.pack(x, y, z));
		while (!queue.isEmpty()) {
			int[] cur = queue.poll();
			for (int dy = 0; dy <= 1; dy++) {
				for (int dx = -1; dx <= 1; dx++) {
					for (int dz = -1; dz <= 1; dz++) {
						if (dx == 0 && dz == 0 && dy == 0) {
							continue;
						}
						int nx = cur[0] + dx, ny = cur[1] + dy, nz = cur[2] + dz;
						long key = TreeTrunkInfer.pack(nx, ny, nz);
						if (!visited.contains(key) && isLog(w, nx, ny, nz)) {
							visited.add(key);
							logs.add(key);
							queue.add(new int[]{nx, ny, nz});
						}
					}
				}
			}
		}
		return logs;
	}

	private static int yMax(List<int[]> list) {
		int m = Integer.MIN_VALUE;
		for (int[] p : list) {
			m = Math.max(m, p[1]);
		}
		return m;
	}

	private static int yMin(List<int[]> list) {
		int m = Integer.MAX_VALUE;
		for (int[] p : list) {
			m = Math.min(m, p[1]);
		}
		return m;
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

	private String biomeKey(World world, int x, int y, int z) {
		return world.getBiome(x, y, z).getKey().getKey();
	}

	private Archetype archetypeFor(World world, Chunk chunk) {
		int bx = chunk.getX() * 16 + 8;
		int bz = chunk.getZ() * 16 + 8;
		int by = world.getHighestBlockYAt(bx, bz);
		String key = world.getBiome(bx, by, bz).getKey().getKey();
		Archetype explicit = biomes.get(key);
		if (explicit != null) {
			return explicit;
		}
		if (!climateFallbacks.isEmpty()) {
			ClimateNms.BiomeClimate bc = ClimateNms.climate(world, bx, by, bz);
			return EcoBiomes.resolve(key, biomes, climateFallbacks, bc.baseTemperature(), bc.downfall());
		}
		return defaultArchetype;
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
				byte[] candidate = readConfigFileBytes();
				reloadConfig();
				loadConfig();
				if (!configErrors.isEmpty()) {
					// 校验失败：回滚到上次通过的配置再加载，坏配置不生效
					List<String> errors = new java.util.ArrayList<>(configErrors);
					restoreConfig(lastGoodConfig);
					sender.sendMessage("配置校验失败，已回滚到上次有效配置，共 " + errors.size() + " 处：");
					for (String e : errors) {
						sender.sendMessage("  - " + e);
					}
					return true;
				}
				lastGoodConfig = candidate;
				sender.sendMessage("已重载配置（速率保持 " + globalRate + "，校验通过）");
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
				ClimateSampler.Sampled clim = MicroClimate.sample(w, x, w.getHighestBlockYAt(x, z), z, climateConfig);
				sender.sendMessage("chunk " + (x >> 4) + "," + (z >> 4)
					+ " biome=" + b.getKey().getKey()
					+ " state=" + cell.state
					+ " trans=" + String.format("%.2f", cell.transitionProgress)
					+ " sun=" + String.format("%.2f", cell.sunEnergy)
					+ " hum=" + String.format("%.2f", cell.humidityEnergy)
					+ " stress=" + String.format("%.2f", cell.moistureStress)
					+ " temp=" + String.format("%.2f", clim.temperature())
					+ " climHum=" + String.format("%.2f", clim.biomeHumidity())
					+ " enclTemp=" + String.format("%.2f", cell.enclosedTemp)
					+ " enclHum=" + String.format("%.2f", cell.enclosedHumidity)
					+ " rate=" + globalRate);
				return true;
			}
			case "catchuptest" -> {
				if (args.length < 3) {
					sender.sendMessage("用法: /weathering catchuptest <x> <z>");
					return true;
				}
				try {
					int x = Integer.parseInt(args[1]);
					int z = Integer.parseInt(args[2]);
					World w = getServer().getWorlds().get(0);
					Chunk c = w.getChunkAt(x >> 4, z >> 4);
					EcoCell cell = EcoCell.read(c);
					double before = cell.humidityEnergy;
					cell.lastPassTick = w.getFullTime() - 24_000L; // 回拨 1 游戏天
					cell.write(c);
					queueCatchUp(c);
					drainCatchUp();
					double after = EcoCell.read(c).humidityEnergy; // 重读 PDC 反映补算结果
					sender.sendMessage("catchuptest chunk " + (x >> 4) + "," + (z >> 4)
						+ " humEnergy before=" + String.format("%.1f", before)
						+ " after=" + String.format("%.1f", after));
				} catch (NumberFormatException e) {
					sender.sendMessage("坐标需为整数");
				}
				return true;
			}
			case "treedemo" -> {
				if (args.length < 3) {
					sender.sendMessage("用法: /weathering treedemo <x> <z>");
					return true;
				}
				try {
					int x = Integer.parseInt(args[1]);
					int z = Integer.parseInt(args[2]);
					World w = getServer().getWorlds().get(0);
					w.getChunkAt(x >> 4, z >> 4); // 加载区块
					// 橡树 6 个生长阶段；固定 surfaceY=64，TreeDemo 自清空+建平台
					TreeDemo.placeStages(w, x, z, 7, 6, TreeSpec.OAK, 128L, 64);
					sender.sendMessage("橡树生长阶段已摆放于 " + x + "," + z + "（6 棵，从幼苗到成树，平台 Y64）");
				} catch (NumberFormatException e) {
					sender.sendMessage("坐标需为整数");
				}
				return true;
			}
			case "trees" -> {
				if (args.length < 3) {
					sender.sendMessage("用法: /weathering trees <x> <z>");
					return true;
				}
				try {
					int x = Integer.parseInt(args[1]);
					int z = Integer.parseInt(args[2]);
					World w = getServer().getWorlds().get(0);
					w.getChunkAt(x >> 4, z >> 4);
					// 每树种一棵成熟树 → 展示多树种形态差异
					TreeDemo.placeAllSpecies(w, x, z, 10, new TreeSpec[]{TreeSpec.OAK, TreeSpec.BIRCH, TreeSpec.SPRUCE, TreeSpec.PINE, TreeSpec.ACACIA}, 64);
					sender.sendMessage("5 种树已摆放于 " + x + "," + z + "（橡/桦/云杉/松/金合欢，平台 Y64）");
				} catch (NumberFormatException e) {
					sender.sendMessage("坐标需为整数");
				}
				return true;
			}
			case "treekind" -> {
				if (args.length < 4) {
					sender.sendMessage("用法: /weathering treekind <x> <z> <species>");
					return true;
				}
				TreeSpec spec = TreeSpec.byId(args[3]);
				if (spec == null) {
					sender.sendMessage("未知树种: " + args[3] + "（可用: oak/birch/spruce/pine/acacia）");
					return true;
				}
				try {
					int x = Integer.parseInt(args[1]);
					int z = Integer.parseInt(args[2]);
					World w = getServer().getWorlds().get(0);
					w.getChunkAt(x >> 4, z >> 4);
					TreeDemo.placeTree(w, x, 64, z, spec, 128L, spec.maxHeight());
					sender.sendMessage(spec.id() + " 树已摆放于 " + x + "," + z + "（平台 Y64）");
				} catch (NumberFormatException e) {
					sender.sendMessage("坐标需为整数");
				}
				return true;
			}
			case "treelayers" -> {
				if (args.length < 3) {
					sender.sendMessage("用法: /weathering treelayers <x> <z> [species]（默认 spruce）");
					return true;
				}
				TreeSpec spec = args.length > 3 ? TreeSpec.byId(args[3]) : TreeSpec.SPRUCE;
				if (spec == null) {
					sender.sendMessage("未知树种: " + args[3] + "（可用: oak/birch/spruce/pine/acacia）");
					return true;
				}
				try {
					int x = Integer.parseInt(args[1]);
					int z = Integer.parseInt(args[2]);
					World w = getServer().getWorlds().get(0);
					w.getChunkAt(x >> 4, z >> 4);
					TreeDemo.placeLayers(w, x, z, 6, spec, 128L, 64);
					sender.sendMessage(spec.id() + " 逐层摊开已摆放于 " + x + "," + z + "（每层一个圆盘，从下到上排成一排，平台 Y64）");
				} catch (NumberFormatException e) {
					sender.sendMessage("坐标需为整数");
				}
				return true;
			}
			case "treestage" -> {
				if (args.length < 4) {
					sender.sendMessage("用法: /weathering treestage <x> <z> <stage>（调试，报告中心柱方块）");
					return true;
				}
				try {
					int x = Integer.parseInt(args[1]);
					int z = Integer.parseInt(args[2]);
					int stage = Integer.parseInt(args[3]);
					World w = getServer().getWorlds().get(0);
					w.getChunkAt(x >> 4, z >> 4);
					TreeDemo.placeTree(w, x, 64, z, TreeSpec.OAK, 42L, stage);
					StringBuilder sb = new StringBuilder("中心柱 " + x + "," + z + ":");
					for (int y = 64; y <= 74; y++) {
						sb.append(" ").append(y).append("=").append(w.getBlockAt(x, y, z).getType().name());
					}
					sender.sendMessage(sb.toString());
				} catch (NumberFormatException e) {
					sender.sendMessage("坐标/阶段需为整数");
				}
				return true;
			}
			case "treetrunk" -> {
				if (args.length < 4) {
					sender.sendMessage("用法: /weathering treetrunk <x> <y> <z> [species] [steps] [seed]（树干推理调试，不更新方块）");
					return true;
				}
				try {
					int x = Integer.parseInt(args[1]);
					int y = Integer.parseInt(args[2]);
					int z = Integer.parseInt(args[3]);
					TreeTrunkInfer.SpeciesInfo sp = args.length > 4
						? TreeTrunkInfer.SpeciesInfo.byId(args[4])
						: TreeTrunkInfer.SpeciesInfo.ACACIA;
					if (sp == null) {
						sender.sendMessage("未知树种: " + args[4] + "（oak/birch/spruce/pine/jungle/acacia/dark_oak/cherry）");
						return true;
					}
					int steps = args.length > 5 ? Integer.parseInt(args[5]) : 10;
					long seed = args.length > 6 ? Long.parseLong(args[6]) : 42L;
					World w = getServer().getWorlds().get(0);
					w.getChunkAt(x >> 4, z >> 4);
					if (!isLog(w, x, y, z)) {
						sender.sendMessage("(" + x + "," + y + "," + z + ") 不是原木，无法作为树干原点");
						return true;
					}
					// 向上扫描世界原木（3×3×3 26邻）→ 识别该树干 → 主干
					java.util.Set<Long> logs = scanWorldLogs(w, x, y, z);
					List<int[]> allLogs = TreeTrunkInfer.scanUp(logs, new int[]{x, y, z});
					List<int[]> trunk = TreeTrunkInfer.mainTrunk(allLogs, x, z);
					sender.sendMessage(sp.id() + " 树干: 扫描到 " + allLogs.size() + " 原木, 主干 " + trunk.size()
						+ " 格, 高度 " + (yMax(trunk) - yMin(trunk) + 1) + "（正常区间 " + sp.minH() + "~" + sp.maxH() + "）");
					List<TreeTrunkInfer.StepResult> res = TreeTrunkInfer.growSim(sp, trunk, steps, seed);
					for (int i = 0; i < res.size(); i++) {
						TreeTrunkInfer.StepResult sr = res.get(i);
						sender.sendMessage("步" + i + ": 高=" + sr.height() + " 新增=" + sr.added().size()
							+ (sr.forked() ? " 分叉!" : "") + " 叶子锚点=" + sr.anchors().size());
					}
				} catch (NumberFormatException e) {
					sender.sendMessage("坐标/步数需为整数");
				}
				return true;
			}
			case "trunkdemo" -> {
				// 一键演示：清空区域 + 摆一排原木柱 + 推理落块展示分叉（手机端友好，无参数）
				World w = getServer().getWorlds().get(0);
				int z = 1000;
				// 先清空区域（空气填充，避免残留原木干扰）
				fillAir(w, 425, 495, 62, 88, 994, 1006);
				TreeTrunkInfer.SpeciesInfo sp = TreeTrunkInfer.SpeciesInfo.ACACIA;
				StringBuilder sb = new StringBuilder("trunkdemo(seed20): ");
				for (int i = 1; i <= 6; i++) {
					int x = 432 + (i - 1) * 10;
					// 摆原木柱 高 i（从 y65 起）
					for (int y = 0; y < i; y++) {
						w.getBlockAt(x, 65 + y, z).setType(Material.ACACIA_LOG);
					}
					// 从柱底推理 + 落块分叉结果
					java.util.Set<Long> logs = scanWorldLogs(w, x, 65, z);
					List<int[]> allLogs = TreeTrunkInfer.scanUp(logs, new int[]{x, 65, z});
					List<int[]> trunk = TreeTrunkInfer.mainTrunk(allLogs, x, z);
					List<TreeTrunkInfer.StepResult> res = TreeTrunkInfer.growSim(sp, trunk, 15, 20L);
					boolean forked = false;
					int placed = 0;
					for (TreeTrunkInfer.StepResult sr : res) {
						if (sr.forked()) {
							forked = true;
						}
						for (int[] p : sr.added()) {
							w.getBlockAt(p[0], p[1], p[2]).setType(Material.ACACIA_LOG);
							placed++;
						}
					}
					sb.append("柱").append(i).append("(高").append(i).append("):").append(forked ? "分叉" : "未分叉").append(" ");
				}
				sender.sendMessage(sb.toString());
				return true;
			}
			case "treeradius" -> {
				// 用法: /weathering treeradius <x> <y> <z>：从树干原点扫描树，测每层树冠半径
				if (args.length < 4) {
					sender.sendMessage("用法: /weathering treeradius <x> <y> <z>（测树每层半径，任意树种）");
					return true;
				}
				try {
					int x = Integer.parseInt(args[1]);
					int y = Integer.parseInt(args[2]);
					int z = Integer.parseInt(args[3]);
					World w = getServer().getWorlds().get(0);
					w.getChunkAt(x >> 4, z >> 4);
					if (!isLog(w, x, y, z)) {
						sender.sendMessage("(" + x + "," + y + "," + z + ") 不是原木，无法作为树干原点");
						return true;
					}
					// 扫描原木连通块（树干）
					java.util.Set<Long> logsSet = scanWorldLogs(w, x, y, z);
					List<int[]> logs = new java.util.ArrayList<>();
					int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
					int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
					for (Long k : logsSet) {
						int[] p = unpack(k);
						logs.add(p);
						minX = Math.min(minX, p[0]); maxX = Math.max(maxX, p[0]);
						minY = Math.min(minY, p[1]); maxY = Math.max(maxY, p[1]);
						minZ = Math.min(minZ, p[2]); maxZ = Math.max(maxZ, p[2]);
					}
					// 树冠中心 = 原木 xz 平均（深色橡木 2x2 / mega 也适用）
					double cx = 0, cz = 0;
					for (int[] p : logs) {
						cx += p[0];
						cz += p[2];
					}
					cx /= logs.size();
					cz /= logs.size();
					// 在包围盒（原木扩展 3 格 + 树冠高度范围）收集树叶
					List<int[]> leaves = new java.util.ArrayList<>();
					for (int bx = minX - 3; bx <= maxX + 3; bx++) {
						for (int by = minY; by <= maxY + 3; by++) {
							for (int bz = minZ - 3; bz <= maxZ + 3; bz++) {
								if (isLeaves(w, bx, by, bz)) {
									leaves.add(new int[]{bx, by, bz});
								}
							}
						}
					}
					java.util.TreeMap<Integer, Integer> radii = TreeTrunkInfer.measureLayerRadii(leaves, (int) Math.round(cx), (int) Math.round(cz));
					StringBuilder sb = new StringBuilder("树 " + logs.size() + " 原木，中心(" + (int) Math.round(cx) + "," + (int) Math.round(cz)
						+ ")，每层半径(底→顶): ");
					for (java.util.Map.Entry<Integer, Integer> e : radii.entrySet()) {
						sb.append("y").append(e.getKey()).append("=").append(e.getValue()).append(" ");
					}
					sender.sendMessage(sb.toString());
				} catch (NumberFormatException e) {
					sender.sendMessage("坐标需为整数");
				}
				return true;
			}
			case "treefoliage" -> {
				// 用法: /weathering treefoliage <x> <y> <z> [species] [seed]：从树干识别树，按高度生成树冠，替换旧叶落块
				if (args.length < 4) {
					sender.sendMessage("用法: /weathering treefoliage <x> <y> <z> [species] [seed]（叶子推理，替换旧叶）");
					return true;
				}
				try {
					int x = Integer.parseInt(args[1]);
					int y = Integer.parseInt(args[2]);
					int z = Integer.parseInt(args[3]);
					World w = getServer().getWorlds().get(0);
					w.getChunkAt(x >> 4, z >> 4);
					if (!isLog(w, x, y, z)) {
						sender.sendMessage("(" + x + "," + y + "," + z + ") 不是原木，无法作为树干原点");
						return true;
					}
					TreeTrunkInfer.SpeciesInfo sp = args.length > 4
						? TreeTrunkInfer.SpeciesInfo.byId(args[4])
						: inferSpeciesFromLog(w, x, y, z);
					if (sp == null) {
						sender.sendMessage("未知树种/无法从原木推断");
						return true;
					}
					long seed = args.length > 5 ? Long.parseLong(args[5]) : 42L;
					// 扫描原木连通块 → 包围盒
					java.util.Set<Long> logsSet = scanWorldLogs(w, x, y, z);
					List<int[]> logs = new java.util.ArrayList<>();
					int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
					int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
					for (Long k : logsSet) {
						int[] p = unpack(k);
						logs.add(p);
						minX = Math.min(minX, p[0]); maxX = Math.max(maxX, p[0]);
						minY = Math.min(minY, p[1]); maxY = Math.max(maxY, p[1]);
						minZ = Math.min(minZ, p[2]); maxZ = Math.max(maxZ, p[2]);
					}
					int height = maxY - minY + 1;
					// 叶子锚点 = 每个"上方无原木"的原木末端 +1
					List<int[]> anchors = new java.util.ArrayList<>();
					for (int[] p : logs) {
						boolean hasAbove = false;
						outer:
						for (int dx = -1; dx <= 1; dx++) {
							for (int dz = -1; dz <= 1; dz++) {
								for (int dy = 1; dy <= 2; dy++) {
									if (logsSet.contains(TreeTrunkInfer.pack(p[0] + dx, p[1] + dy, p[2] + dz))) {
										hasAbove = true;
										break outer;
									}
								}
							}
						}
						if (!hasAbove) {
							anchors.add(new int[]{p[0], p[1], p[2]}); // 末端原木本身，foliageInfer 从上方起
						}
					}
					// 叶子推理：高度→树冠参数，生成树冠
					List<int[]> leaves = TreeTrunkInfer.foliageInfer(sp, height, anchors, seed);
					Material leafMat = leafMaterialFor(sp.id());
					// 清掉包围盒（扩展 4 格）内的旧树叶，再落新叶
					for (int bx = minX - 4; bx <= maxX + 4; bx++) {
						for (int by = minY; by <= maxY + 4; by++) {
							for (int bz = minZ - 4; bz <= maxZ + 4; bz++) {
								if (isLeaves(w, bx, by, bz)) {
									w.getBlockAt(bx, by, bz).setType(Material.AIR);
								}
							}
						}
					}
					for (int[] l : leaves) {
						org.bukkit.block.Block b = w.getBlockAt(l[0], l[1], l[2]);
						if (b.getType().name().endsWith("_LOG")) {
							continue; // 保证树干不被树叶覆盖
						}
						b.setType(leafMat);
						if (b.getBlockData() instanceof org.bukkit.block.data.type.Leaves leavesData) {
							leavesData.setPersistent(true);
							b.setBlockData(leavesData, false);
						}
					}
					sender.sendMessage(sp.id() + " 树 高" + height + " 锚点" + anchors.size() + " 生成叶" + leaves.size() + "（已替换旧叶）");
				} catch (NumberFormatException e) {
					sender.sendMessage("坐标/seed 需为整数");
				}
				return true;
			}
			case "treeprobe" -> {
				if (args.length < 3) {
					sender.sendMessage("用法: /weathering treeprobe <x> <z>（查中心柱方块，不摆树）");
					return true;
				}
				try {
					int x = Integer.parseInt(args[1]);
					int z = Integer.parseInt(args[2]);
					World w = getServer().getWorlds().get(0);
					w.getChunkAt(x >> 4, z >> 4);
					StringBuilder sb = new StringBuilder("柱 " + x + "," + z + ":");
					for (int y = 64; y <= 74; y++) {
						sb.append(" ").append(y).append("=").append(w.getBlockAt(x, y, z).getType().name());
					}
					sender.sendMessage(sb.toString());
				} catch (NumberFormatException e) {
					sender.sendMessage("坐标需为整数");
				}
				return true;
			}
			case "treegrow" -> {
				// 用法: /weathering treegrow <x> <y> <z> [species] [seed]：推理式生长一步，重复执行逐步长成
				if (args.length < 4) {
					sender.sendMessage("用法: /weathering treegrow <x> <y> <z> [species] [seed]（推理式生长一步，重复执行逐步长成）");
					return true;
				}
				try {
					int x = Integer.parseInt(args[1]);
					int y = Integer.parseInt(args[2]);
					int z = Integer.parseInt(args[3]);
					World w = getServer().getWorlds().get(0);
					w.getChunkAt(x >> 4, z >> 4);
					if (!isLog(w, x, y, z)) {
						sender.sendMessage("(" + x + "," + y + "," + z + ") 不是原木，无法作为树干原点");
						return true;
					}
					TreeTrunkInfer.SpeciesInfo sp = args.length > 4
						? TreeTrunkInfer.SpeciesInfo.byId(args[4])
						: inferSpeciesFromLog(w, x, y, z);
					if (sp == null) {
						sender.sendMessage("未知树种/无法从原木推断");
						return true;
					}
					long seed = args.length > 5 ? Long.parseLong(args[5]) : 42L;
					// 从世界推理当前树干 + 高度
					java.util.Set<Long> logsSet = scanWorldLogs(w, x, y, z);
					List<int[]> logs = new java.util.ArrayList<>();
					int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
					for (Long k : logsSet) {
						int[] p = unpack(k);
						logs.add(p);
						minY = Math.min(minY, p[1]);
						maxY = Math.max(maxY, p[1]);
					}
					int height = maxY - minY + 1;
					if (height >= sp.minH()) {
						sender.sendMessage(sp.id() + " 树已成熟（高度" + height + "，区间" + sp.minH() + "~" + sp.maxH() + "），不再生长");
						return true;
					}
					List<int[]> trunk = TreeTrunkInfer.mainTrunk(logs, x, z);
					// 生长一步（长高/分叉）
					TreeTrunkInfer.StepResult sr = TreeTrunkInfer.growSim(sp, trunk, 1, seed).get(0);
					Material logMat = logMaterialFor(sp.id());
					for (int[] p : sr.added()) {
						org.bukkit.block.Block b = w.getBlockAt(p[0], p[1], p[2]);
						if (b.getType() == Material.AIR) {
							b.setType(logMat);
						}
					}
					// 树冠：按新高度生成，替换旧叶（保证树干不被覆盖）
					int newH = height + 1;
					List<int[]> leaves = TreeTrunkInfer.foliageInfer(sp, newH, sr.anchors(), seed);
					Material leafMat = leafMaterialFor(sp.id());
					int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
					for (int[] p : logs) {
						minX = Math.min(minX, p[0]); maxX = Math.max(maxX, p[0]);
						minZ = Math.min(minZ, p[2]); maxZ = Math.max(maxZ, p[2]);
					}
					for (int bx = minX - 4; bx <= maxX + 4; bx++) {
						for (int by = minY; by <= maxY + 4; by++) {
							for (int bz = minZ - 4; bz <= maxZ + 4; bz++) {
								if (isLeaves(w, bx, by, bz)) {
									w.getBlockAt(bx, by, bz).setType(Material.AIR);
								}
							}
						}
					}
					for (int[] l : leaves) {
						org.bukkit.block.Block b = w.getBlockAt(l[0], l[1], l[2]);
						if (b.getType().name().endsWith("_LOG")) {
							continue; // 保证树干不被树叶覆盖
						}
						b.setType(leafMat);
						if (b.getBlockData() instanceof org.bukkit.block.data.type.Leaves leavesData) {
							leavesData.setPersistent(true);
							b.setBlockData(leavesData, false);
						}
					}
					sender.sendMessage(sp.id() + " 生长一步: 高" + newH + (sr.forked() ? " 分叉!" : "") + " 叶" + leaves.size());
				} catch (NumberFormatException e) {
					sender.sendMessage("坐标/seed 需为整数");
				}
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

	private byte[] readConfigFileBytes() {
		try {
			return java.nio.file.Files.readAllBytes(new java.io.File(getDataFolder(), "config.yml").toPath());
		} catch (java.io.IOException e) {
			return null;
		}
	}

	private void restoreConfig(byte[] bytes) {
		if (bytes == null) {
			return;
		}
		try {
			java.nio.file.Files.write(new java.io.File(getDataFolder(), "config.yml").toPath(), bytes);
			reloadConfig();
			loadConfig();
		} catch (java.io.IOException ignored) {
		}
	}

	/** 命令补全。 */
	@Override
	public List<String> onTabComplete(org.bukkit.command.CommandSender sender, org.bukkit.command.Command command, String alias, String[] args) {
		if (args.length == 1) {
			return java.util.List.of("rate", "status", "reload", "spread", "buildtest", "catchuptest", "treedemo", "trees", "treekind", "treelayers",
					"treegrow", "treetrunk", "treeradius", "treefoliage", "trunkdemo", "treeprobe").stream()
				.filter(s -> s.startsWith(args[0].toLowerCase())).toList();
		}
		// 树命令的 species 参数补全（treegrow/treetrunk/treefoliage 都是 <x> <y> <z> [species]...，species 在第5参数）
		if (args.length == 5) {
			String sub = args[0].toLowerCase();
			if (sub.equals("treegrow") || sub.equals("treetrunk") || sub.equals("treefoliage")) {
				String prefix = args[4].toLowerCase();
				return java.util.List.of("oak", "birch", "spruce", "pine", "jungle", "acacia", "dark_oak", "cherry").stream()
					.filter(s -> s.startsWith(prefix)).toList();
			}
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
