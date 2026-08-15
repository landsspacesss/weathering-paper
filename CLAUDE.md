# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 项目定位

weathering 生态引擎（Fabric `D:\weathering`）→ **Purpur 插件**移植。植物扩散（`applyVegetation`）先行。细节见 `README.md`。

## 构建（Windows，JDK26）

```powershell
$env:JAVA_HOME = "C:/Program Files/Java/jdk-26.0.1"
cd D:\weathering-paper
.\gradlew.bat build / copyToServer   # 部署到 D:\purpur-dev\run\plugins
```
共用 dev 服务器（game 25605 / RCON 25606）。改代码→`buildAndDeploy`→重启，别 `/reload`。

## 架构

- **`PlantSpread`**：植物扩散核心（对应原版 `EcosystemEngine.applyVegetation`）：resolveTargets（类选择器检测本地品种+具体ID）、本土过滤、密度上限、荣枯替换、findGrowthSpot、placeTarget、snowinessScale。
- **`PlantCategories`**：纯函数 Material→类别（flower/grass/fern/vine/cactus/moss/cave）。
- **`PlantLogic`**：纯决策（decideGrowth/pickWeighted）。
- **`Archetype`**：群系原型配置（targetPattern/targetDensity/nativePlants/scale）。
- **`WeatheringPlugin`**：每 5s 遍历 `world.getLoadedChunks()` 处理；`transitionProgress` 存 chunk PDC；`/weathering spread|buildtest` 调试命令。

## 关键坑（实机踩过）

- **表面扫描必须从 `top+1` 起**（`getHighestBlockYAt` 返回实体高度，不含植物层）——detectLocalFlora/countFlora/findExistingFlora 三处都从 `top` 起会漏植物 → `rawTargets=[]`
- **RCON setblock/fill 在未加载区块上失败**——测试先用 `buildtest`（`getChunkAt` 加载）再操作
- 26.2 无 `DoublePlant` block data → 双格植物对上下两格直接 `setType`；无 `SNOWY_CHERRY_GROVE` 等 Biome 常量

## 待移植

覆盖层/作物/腐化/仙人掌/密闭空间/可达性/群系分类/动物层；多群系原型配置。
