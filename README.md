# GT6RadShield — GregTech 6 辐射屏蔽附属

给 GregTech 6（Minecraft 1.7.10）补上核反应堆辐射的**射线屏蔽**——补完 GT6 源码里那个
`// TODO Raycasting through Lead, Water and similar Blocks`。辐射从堆芯到玩家沿直线穿过的方块
会按材料衰减，而不是无视墙壁，于是反应堆可以安全地建在基地旁。

## 功能

- **辐射屏蔽**：反应堆施加辐射时，按堆芯→实体直线上所有方块的屏蔽能力衰减剂量；完全挡住的实体
  不受任何影响。常规辐射与熔毁辐射都屏蔽。
- **`/dose` 命令 + 手持辐射剂量计**：读当前位置的入射剂量、屏蔽前后对比、体内辐射值；手持剂量计
  还会在屏幕左下角常显 HUD。
- **物品屏蔽词条**：悬停任意方块物品显示 `核辐射屏蔽 X%`（仿爆炸抗性），建墙时当场比材料。
- **安全壳完整性检测仪**（方块）：测本方块位置的泄漏，输出 0–15 红石，可接警报灯 / 联动停堆。

## 工作原理

材料屏蔽用**半值层（HVL）**模型：每种方块有一个 HVL 值，透射率 = `0.5^(路径 HVL 之和)`。方块的
HVL 由其材料密度换算（高原子序数、含氢、中子吸收体另有加成），数据直接取自 GT6 的材料系统，所以
致密壁板 / 存储块 / 覆盖板等自动正确。射线用 Amanatides–Woo 体素 DDA 从堆芯中心走到玩家眼位。
绝对尺度做了游戏化（1 个铅块 = 1.0 HVL），校准的是材料之间的相对关系，不是真实绝对值。

屏蔽通过一个 **Mixin** 拦在 GT6 反应堆施加辐射的调用点，先算屏蔽再施加，因此常规与熔毁辐射一并
生效。可用配置 `takeoverRadiation=false` 关掉接管、回退到纯公开 API 的补偿式实现。

## 安装

jar 放进 `mods/`，同目录需有 **GregTech 6** 与 **UniMixins**（GTNH 整合包一般自带）。
多人游戏服务端和客户端都要装。

## 配置（`config/gt6radshield.cfg`）

- `takeoverRadiation`（默认 true）：Mixin 接管式屏蔽；false 回退补偿式。
- `radiationDecay`（默认 false）：恢复 GT6 被注释掉的辐射自然衰减（见下）。
- `showShieldingTooltip`（默认 true）：物品屏蔽词条。
- 物理系数（HVL 定标、高 Z / 吸收体加成、材料密度修正、兜底值等）均可在配置里调。

## ⚠️ GT6 辐射是「棘轮」，屏蔽 ≠ 解毒

GT6 玩家辐射值只涨不落，≥25 后会持续中毒。**建墙之前**沾到的辐射会永久锁存——哪怕墙完全有效、
新剂量为 0，中毒也会继续（这不是屏蔽失效，是历史剂量）。用 `/dose` 可确认。清除办法任选：吃
Radaway（碘药丸）、死亡重生、或开配置 `radiationDecay=true`。

## 配方

剂量计与检测仪用 GT6 元件（`P`铅板 `A`铝板 `C`电路 `R`红石 `G`玻璃板）：

```
剂量计            检测仪
 G                RCR
LCR               ALA
 P                 A
```

## 穿墙电缆

不需要专用方块：辐射是**直线**，把电缆用 Z / 迷宫走线错开缆孔、让直线打在厚墙上即可；或在电缆上
贴**铅覆盖板**（射线会计入覆盖板的 HVL）。

## 已知限制

- 接触辐射（站上运行中的堆芯）与背包放射物不走反应堆发射路径，无法屏蔽（本也不该被墙挡）。
- 视线穿过未加载区块 / 世界上下边界的段按不透明处理（偏保护）。
- 覆盖板计入为整块近似；2x2 堆芯以单角块中心为射线源（≤1 格偏差）。

## 构建

用 GTNH 的 RetroFuturaGradle 工具链（产物运行时只依赖 Forge 1.7.10 + GT6，与 GTNH 无关）：

1. 克隆 [ExampleMod1.7.10](https://github.com/GTNewHorizons/ExampleMod1.7.10) 模板。
2. `gradle.properties`：`modName=GT6RadShield` / `modId=gt6radshield` / `modGroup=gt6radshield` /
   `generateGradleTokenClass=gt6radshield.Tags` / `usesMixins=true` / `mixinsPackage=mixins`。
3. 把本仓库 `src/` 拷入。GT6 jar 放 `libs/` 并在 `dependencies.gradle` 里 `compileOnly` 声明；
   GT6 的 TileEntity 继承链引用了 IC2/AE2 接口，需要空接口编译桩（见 `stubs-src/`）。
4. `gradlew spotlessApply build`，产物在 `build/libs/`（用不带 `-dev`/`-sources` 后缀的 jar）。

> 国内网络：把 `build-support/aliyun-mirrors.gradle` 复制到 `~/.gradle/init.d/` 可走阿里云镜像。

## 许可

[MIT](LICENSE)。本 mod 只链接 GregTech 6（LGPL-3.0）的公开 API，不含也不修改其代码。
