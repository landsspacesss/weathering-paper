# weathering-paper

weathering 生态引擎（Fabric 版：[landsspacesss/weathering](https://github.com/landsspacesss/weathering)）→ **Purpur 插件**移植。植物生态基本完整，纯服务端，只用原版方块，Geyser/基岩客户端兼容。

## 安装

- 服务端：Purpur/Paper 26.2（Java 25+）
- 把 `weathering-paper.jar` 放进 `plugins/` 后重启服务器
- 首次启动生成 `plugins/WeatheringPaper/config.yml`；改配置后可用 `/weathering reload` 热重载

## 已移植（Purpur 26.2 实机验证）

- **状态机**：`EcoCell`（chunk PDC）+ `TransitionEngine`（状态迁移，纯函数）+ 能量积累（阳光/湿度）+ 干旱压力 + 热度衰减 + 进度淡入
- **完整群系映射**：95 群系（含 41 个 terralith）→ 原型（nativePlants/密度/scale）；花类用**原版方块类**判定（`instanceof FlowerBlock/TallFlowerBlock`，PlantNms）
- **植物扩散** `PlantSpread`：类选择器检测本地品种（种子传播）、本土过滤、密度上限、荣枯替换、`findGrowthSpot`、`snowinessScale`
- **荣枯腐化** `NaturalDecay`：过密凋零、优先腐化 alien（非本土）
- **密闭空间（温室）** `EnclosedSpace`：洪泛密闭检测 + 光/湿度 → 图案匹配 → 种源扩散
- **覆盖层** `CoverLayers`：苔藓/睡莲/藤蔓
- **作物滋养** `CropNourishment`：开放农田按群系 crop 倍率，温室不受限制
- **仙人掌生命周期** `CactusLifecycle`：荒漠/恶地严格控量 + 随机开花

## 命令

```
/weathering rate [N]        # 全局速率 0-10，缩放生态速度
/weathering status [x z]    # 区块状态：群系/state/进度/阳光/湿度/干旱
/weathering reload          # 热重载 config.yml
/weathering spread <x> <z>  # 调试：对指定区块跑一次扩散
/weathering buildtest <x> <z> # 调试：建地皮+草种+扩散
```

## 构建 / 部署（Windows，JDK26）

```powershell
$env:JAVA_HOME = "C:/Program Files/Java/jdk-26.0.1"
cd D:\weathering-paper
.\gradlew.bat build / copyToServer    # 部署到 D:\purpur-dev\run\plugins
```
开发时共用本地 dev 服务器。改代码→`buildAndDeploy`→重启（不要 `/reload`，Paper 会 watchdog 掉线）。

## 移植要点 / 坑

- **改 `src/main/resources/config.yml` 不会自动同步**：`saveDefaultConfig` 只在文件不存在时写入。要重建 jar + 删服务器 config + 重启，或手动改 + `/weathering reload`
- **`getHighestBlockYAt` 不含植物层**：表面扫描从 `top+1` 起（否则漏植物）
- **26.2 移除 `DoublePlant`/`Vine`/`Replaceable` block data**：双格植物用 `Bisected` 接口设 BOTTOM/TOP；藤蔓简化贴墙
- **花类判定用原版类**（`instanceof FlowerBlock`，PlantNms 反射注册表 + 兜底）
- **TPS**：每 10s 一轮 + 每轮 1/3 区块轮转 + 小洪泛半径（5）——避免每 5s 全区块洪泛拖低 TPS
- **RCON setblock/fill 在未加载区块上失败**：测试先 `buildtest`（getChunkAt 加载）

## 未移植

动物层（grazing/pollination 调密度——低优先）；温度/具体气候采样（湿度简化 0.4）。

## AI 辅助开发

本项目在 [Claude Code](https://claude.com/claude-code)（Anthropic Claude）协助下完成设计、
实现与测试，所有改动均经人工审阅并在真实服务器环境中实机验证。
