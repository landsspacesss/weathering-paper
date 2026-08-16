# 树引擎：层放置 + 层内扩散（多树种通用）

日期：2026-08-17
分支：feat/tree-ca

## 背景

当前 `TreeCA` 是纯扩散元胞自动机：第一片叶在树干顶，每代把概率应用到当前叶子的面相邻格，靠 8 扇区平衡塑形。它只做了橡树一种，且只能从零生成一棵完整树，不能从任意状态继续生长。用户要做多树种（橡/桦/云杉/松/金合欢/深色橡木/丛林/红树），担心每树一套算法开发太慢。

研究 MC 原版源码（`foliageplacers` / `trunkplacers`）后确认：MC 的树冠是**一叠水平层**，每层一行叶、一个半径；不同树的差异只在一个很小的「每层半径状态机」+ 层数 + 四角 skip。MC 一棵树 = `TreeConfiguration` 拼 9 个字段（trunk_provider/trunk_placer/foliage_provider/foliage_placer/root_placer/minimum_size/decorators/ignore_vines/below_trunk_provider），树高归 trunk_placer、树冠形状归 foliage_placer。

## 设计

把 MC 的「层模型」和现有扩散随机感结合：

### 引擎 = 层放置 + 层内扩散

- **树冠 = 一叠层**，每层有目标半径 `r(y)`（由树的「半径-高度函数」决定）。
- 铺每层时从树冠中心**向外扩散**（沿用现有 H/V 概率、四角 skip），但扩散范围被 `r(y)` 约束 → 形状可控（锥/塔/平顶），内部保留随机不规则。
- **形状差异**来自每树一张「半径-高度函数 + 层数」表，**不重写算法**。
- **任意状态生长** = 树冠是一叠层，生长就是追加下一层，天然可续（接上「从任意状态继续生长」需求）。

### 每树 = 一张表（TreeSpec）

```java
TreeSpec spruce = TreeSpec.builder()
    .trunk(8, 10, SPRUCE_LOG)     // 树高范围 + 树干材质
    .crown(SpruceFoliage(...))    // 每层半径状态机
    .foliageHeight(8)             // 层数 → 锥形
    .skipCorner(SPRUCE)           // 抠四角方式
    .build();
```

新增树种 = 加一条 `TreeSpec`，不碰引擎。

### 取舍

- **纯 MC 层放置**：最简单、最接近原版，但较规整，丢扩散飘忽感。
- **层放置 + 层内扩散（采用）**：保留随机感、形状可控，实现略多。因用户多次要求保留扩散随机性。

### 数据/接口

- `TreeSpec`：一棵树的全部参数（树干范围/材质、树冠 radius 状态机、层数、skip、种子形态）。
- `TreeCA` 重构为层生成器：`treeAtStage(spec, stage)` 生成到指定生长阶段；生长 = 追加一层。
- `TreeGrowth` → 每树参数表（或多个 `TreeSpec` 常量）。
- 保留纯函数 + 确定性 seed，JUnit 可测。

## 范围

- 本 spec 只做**引擎 + 橡树 + 一个对比树种**（云杉）验证差异。
- 集成进生态引擎（真实野外生长）不在本次范围，后续另做。
- 红树根（RootPlacer）、装饰器（蜂巢/藤蔓）暂不做。
