# weathering-paper

weathering 生态引擎（Fabric）→ **Purpur 插件**移植。**植物扩散先行**（`applyVegetation` 系统）。

## 已移植（Purpur 26.2 实机验证）

- **植物扩散 `PlantSpread`**（对应原版 `EcosystemEngine.applyVegetation`）：
  - 类选择器（`flower`/`grass`/`fern`/`vine`/`cactus`）检测本区块+8邻区块地表已有的品种（种子传播）
  - 本土植物过滤（`nativePlants`）+ 密度上限 + 荣枯替换（超上限 REPLACE 现有植物）
  - `findGrowthSpot`（找 dirt/grass 支撑 + 空气/可替换/苔藓目标格）
  - `snowinessScale`（区域性雪地压生长上限）、类别倍率加权选种
- 按区块每 5s 处理一次（`world.getLoadedChunks()`），`transitionProgress` 存 chunk PDC
- 纯逻辑（`PlantCategories`/`PlantLogic`）可 JUnit

## 实机验证

- 扩散逻辑找到草种源 → 在实心 dirt 平台上放草（`changes=2`/pass）→ 到密度上限停。全链路通。

## 构建 / 部署（Windows，JDK26）

```powershell
$env:JAVA_HOME = "C:/Program Files/Java/jdk-26.0.1"
cd D:\weathering-paper
.\gradlew.bat build / copyToServer    # 部署到 D:\purpur-dev\run\plugins
```
共用 dev 服务器（game 25605 / RCON 25606 密码 `eco_test_2026`）。改代码→`buildAndDeploy`→重启。

## 调试命令

```
/weathering spread <x> <z>      # (op) 直接对指定区块跑一次扩散，报告 changes/targets
/weathering buildtest <x> <z>   # (op) 先加载区块并建实心 dirt 平台+草种，再跑扩散（测试用）
```

## 移植要点 / 坑

- **`getHighestBlockYAt` 返回实体方块高度（不含植物层）**——原版扫描是从 `top+1` 开始（地表带上方的植物层），移植时三处表面扫描（detectLocalFlora/countFlora/findExistingFlora）都要从 `top+1` 起，否则漏掉植物（实机踩过：`rawTargets=[]`）
- **RCON setblock/fill 在未加载区块上会失败**（"That position is not loaded"）——测试要先用命令加载区块（`/weathering buildtest` 里 `getChunkAt` 加载）
- 26.2 无 `org.bukkit.block.data.type.DoublePlant`（被移除）——双格植物直接对上下两格 `setType`
- 26.2 无 `Biome.SNOWY_CHERRY_GROVE`/`DEEP_FROZEN_OCEAN`；雪地用 Biome 枚举集合判
- 声音用 `Registry.SOUNDS.get(NamespacedKey.minecraft(id))`（minecraft 注册表 id）

## 未移植

覆盖层（苔藓/藤蔓）、作物滋养、自然腐化、仙人掌生命周期、密闭空间、可达性、群系分类（`EcoBiomes`）、动物交互/遗传。config 目前是单一原型（grass+flower），多群系配置未做。
