# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 文档约定

**每个独立项目的介绍文档都写在它自己项目文件夹的 `CLAUDE.md` 里**（如本文件），不集中写到别处。其他仓库（weathering/coppergolem/horror/mapupload 等）同理，各自在 `D:\<项目>\CLAUDE.md` 维护自己的介绍。

## 项目定位

weathering 生态引擎（Fabric `D:\weathering`）→ **Purpur 插件**移植。已移植：完整植物生态 + **树生长元胞自动机（当前活跃方向）**。不含动物层/stealth（用户判定不重要）。细节见 `README.md`。

## 分支结构（重要）

- **`master`**（已发布 v1.0~v1.2.1）：植物生态 + 性能修复（FloodReachability 杜绝 syncLoad）。
- **`feat/tree-ca`**（当前，已 tag tree-ca-v1.0~v1.2）：树生长纯扩散元胞自动机 + `/weathering treedemo|trees` 演示。
- **`feat/climate-3d-field`**：16³ 子区块 3D 温湿度场（WIP，未并入 master）。

## 构建（Windows，JDK26）

```powershell
$env:JAVA_HOME = "C:/Program Files/Java/jdk-26.0.1"
cd D:\weathering-paper
.\gradlew.bat build          # 编译 + 测试 + 打包 build/libs（63 个 JUnit）
.\gradlew.bat test --tests "dev.servercontent.weathering.TreeCATest"  # 单个测试
.\gradlew.bat copyToServer   # 部署到 D:\purpur-dev\run\plugins（build 不会拷！）
```
共用 dev 服务器（game 25605 / RCON 25606）。改代码→`copyToServer`→重启，别 `/reload`（watchdog exit 70）。
**基岩端**连 Geyser UDP **19133**（生产占 19132，dev 换端口），Floodgate 认证，离线名带 `.` 前缀（如 `.landspaceDeb`）。

## 架构

### 生态引擎（eco，master）
- **`WeatheringPlugin`**：每 10s `tickAll`（1/3 区块轮转）+ 离线补算。`processChunk` 管线：能量（真实气候）→ 干旱 → 热度 → 状态迁移 → 植物扩散 → 腐化 → 覆盖层 → 作物 → 仙人掌 → 密闭空间。
- **`MicroClimate`/`ClimateSampler`/`ClimateNms`**：真实气候（NMS 反射 shim，Bukkit Biome 无气候 getter，按 biome key 懒加载缓存）。
- **`EcoCell`**（chunk PDC）：state/energy/stress/heat。
- **`PlantSpread`/`NaturalDecay`/`CoverLayers`/`CropNourishment`/`CactusLifecycle`/`EnclosedSpace`**：植物生态各系统。
- **`FloodReachability`**：密闭洪泛，**所有方块读取走 isChunkLoaded+getChunkAt（未加载=墙），杜绝 syncLoad**（生产服曾卡 10-25s）。

**生态引擎关键设计（读多个文件才懂）**：
- **本地品种模型**：`targetPattern` 的类选择器（`flower`/`grass`/`fern`/`vine`/`cactus`）检测本区块+8 邻区块地表已有品种，只扩散本地已有的（种子传播）；具体 ID 也须附近有（`PlantSpread.hasLocalMaterial`）。**所有扩散基于附近区块有该植物，不凭空长**。
- **密度上限 + 荣枯替换**：`existing >= densityTarget` → 不新增，转 REPLACE（用本地品种替换现有植物，净零）；`NaturalDecay` 过密时腐化（长满→腐化→再长振荡）。
- **密闭空间 `EnclosedSpace`**：洪泛密闭检测（`FloodReachability`，未加载=墙）+ 光/湿度图案（亮干→草原/亮湿→花海/暗湿→洞穴）+ 种源扩散（只长腔体内已有品种）。默认 `growCaves=false`（天然洞穴不长地衣/蘑菇）。
- **群系气候兜底 `EcoBiomes`**：显式 biome ID → 气候最近距离（未列群系自动归类）。
- **配置校验 + 原子回滚**：`validateConfig`，`/reload` 失败回滚到 `lastGoodConfig`（上次校验通过的快照）。
- **离线补算**：`ChunkLoadEvent` 入队，远离玩家的区块按游戏分钟逐步演化（用 `world.getFullTime()` 时间源）。

### 树 CA（当前活跃，feat/tree-ca）
- **`TreeCA`**：树的纯扩散元胞自动机。
- **`TreeGrowth`**：树参数（seed→树高/树冠半径）+ 材质。
- **`TreeDemo`**：演示（自清空+固定 Y 建平台+摆树，oak_log 干 + persistent 叶）。

`TreeGrowth` 参数：`height(seed)=5+seed%3`（5-7）、`radius(seed)=2+(seed>>>7)%2`（2-3）、`trunkIsLog(h)=h>=3`。

**TreeCA 算法（核心，很独特）**：
1. 起点：树干顶上方 **1 片叶**（幼苗 stage1 正好 1 叶）
2. 每代扩散：对当前叶子的 6 个面相邻格掷概率
   - **竖直(0.50) < 水平(0.70)** → 树冠更宽略扁
   - **xz 近柱概率低**（近柱 0.7x，边缘 1.0x）→ 树冠稍微变方
3. **8 扇区平衡**（围绕原木柱 8 个 45° 方位）：叶最少扇区 ×1.9、空扇区 ×2.8，**每代强制给空扇区种入一片叶**（从相邻叶子）→ 八方位全覆盖、不圆
4. 传播代数 = stage-1（stage1 只起点叶，之后每阶段扩散一圈），cap 5（长满各阶段）
5. 树冠**不往下长**（限在树顶及以上）；非幼苗阶段兜底 ≥6 叶防退化
6. **随机性由每棵树一个 seed 驱动**：`new Random(seed)`，同 seed 同树、异 seed 异树

命令：`/weathering treedemo <x> <z>`（6 棵生长阶段）、`/weathering trees <x> <z>`（6 棵不同 seed 树，3×2 方形）、`/weathering rate|status|reload|spread|buildtest|catchuptest`。

## 关键坑（实机踩过）

- **表面扫描从 `top+1` 起**（`getHighestBlockYAt` 不含植物层）
- **26.2 Bukkit `Biome` 无 getDownfall/getBaseTemperature** → 走 NMS 反射（getHandle→getBiomeManager(0参)→getBiome(BlockPos 1参)→value()）；findMethod 要支持参数个数
- **时间源用 `world.getFullTime()`**；离线补算守卫 `lastPassTick<=0` 跳过
- **改 config.yml 不自动同步** → 重建 jar + 删 plugins 配置 + 重启，或手动改 + `/weathering reload`（失败回滚）
- `gradlew build` 只产出 jar，**必须 `copyToServer`** 才更新服务器
- **树叶会腐烂**：栅栏不算原木，幼苗叶会腐 → 树干用 oak_log + 叶设 `Leaves.setPersistent(true)`
- **`getChunkIfLoaded` 在 26.2 paper-api 不存在** → 用 `isChunkLoaded ? getChunkAt : null`
- RCON 中文乱码用 `%TEMP%\rcon_query.py` 写 UTF-8 再 Read
- dev 服务器 Geyser 端口是 **19133**（不是默认 19132，生产占着）

## 与 mod 差距（未移植）

动物层、EcoBiomes 第二级群系标签、Reachability 快路径缓存、GameTests（用 JUnit 替代）。
