# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 项目定位

weathering 生态引擎（Fabric `D:\weathering`）→ **Purpur 插件**移植。已移植完整植物生态（不含动物层/stealth，用户判定不重要）。细节见 `README.md`。

## 构建（Windows，JDK26）

```powershell
$env:JAVA_HOME = "C:/Program Files/Java/jdk-26.0.1"
cd D:\weathering-paper
.\gradlew.bat build          # 编译 + 测试 + 打包 build/libs（43 个 JUnit）
.\gradlew.bat copyToServer   # 部署到 D:\purpur-dev\run\plugins（build 不会拷！）
```
共用 dev 服务器（game 25605 / RCON 25606）。改代码→`copyToServer`→重启，别 `/reload`（watchdog exit 70）。

## 架构（已移植系统）

- **`WeatheringPlugin`**：每 10s 一轮 `tickAll`（1/3 区块轮转防卡）+ **离线补算队列**。`processChunk` 完整管线：能量积累（真实气候）→ 干旱压力 → 热度衰减 → 状态迁移 → 进度淡入 → 植物扩散 → 腐化 → 覆盖层 → 作物 → 仙人掌 → 密闭空间。
- **`MicroClimate`/`ClimateSampler`/`ClimateNms`**：真实气候采样（温度/湿度/降雨/水面/热源）。`ClimateNms` 是 NMS 反射 shim（Bukkit Biome 无气候 getter），按 biome key 懒加载缓存。
- **`EcoCell`**（chunk PDC）：state/transitionProgress/sunEnergy/humidityEnergy/moistureStress/protectionHeat/since/lastPassTick。
- **`PlantSpread`**：植物扩散（resolveTargets/本土过滤/密度上限/荣枯替换）。**`NaturalDecay`**：荣枯腐化。**`CoverLayers`**：苔藓/睡莲/藤蔓。**`CropNourishment`**：作物。**`CactusLifecycle`**：仙人掌。**`EnclosedSpace`/`EnclosedLogic`/`FloodReachability`**：密闭空间（温室/洞穴）。
- **`EcoBiomes`**：群系→原型（显式ID + 气候兜底）。**`TransitionEngine`**：状态迁移。**`PlantNms`**：原版类花判定。
- 命令：`/weathering rate|status|reload|spread|buildtest|catchuptest`。`status` 显示 temp/climHum 便于观察气候。

## 关键坑（实机踩过）

- **表面扫描从 `top+1` 起**（`getHighestBlockYAt` 不含植物层），三处漏植物→`rawTargets=[]`
- **26.2 Bukkit `Biome` 无 getDownfall/getBaseTemperature** → 走 NMS：getHandle→getBiomeManager（0参）→**getBiome(BlockPos)（1参）**→value()→getBaseTemperature/hasPrecipitation。findMethod 要支持参数个数
- **时间源用 `world.getFullTime()`**（持久游戏时间），别用 getCurrentTick（重启语义不清）；**离线补算守卫 `lastPassTick<=0` 跳过**（全新区块不补算）
- **改 config.yml 不自动同步到服务器**（saveDefaultConfig 只在不存在时写）→ 重建 jar + 删 plugins 配置 + 重启，或手动改 + `/weathering reload`（reload 失败会回滚到上次有效配置）
- `gradlew build` 只产出 jar，**必须 `copyToServer` 才更新服务器**（多次因漏跑让服务器跑旧 jar）
- RCON 中文乱码用 `%TEMP%\rcon_query.py` 写 UTF-8 再 Read

## 与 mod 差距（未移植）

- 配置校验已做（`validateConfig` + 原子回滚）；离线补算已做
- **未做**：动物层（AnimalSampler/PopulationController/animal/*）、EcoBiomes 第二级生物群系标签、Reachability 快路径缓存、GameTests（用 JUnit 替代）
