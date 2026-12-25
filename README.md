# NeuroLink

[简体中文](#简体中文) | [English](#english)

---

## 简体中文

### 项目简介

**NeuroLink** 是一个面向 Minecraft 1.20.1（**Fabric + Forge MultiLoader**）的原版增强（Vanilla+）模组，零额外强制前置框架，一套核心代码（`common/`）同时构建 Fabric 与 Forge 双端发行包，提供 T1–T3 脑机接口、内置生命扫描、60+ 原版生物意识投射、意识潜行与回放、悬空工作工具、远程交互终端、弹射物追踪与被动战术危险预警。

- **脑机接口（T1–T3）**：独立神经槽位穿戴（兼容所有头盔），提供带宽容量、NL 电池、3D 穿戴模型与内置生命扫描
- **功能芯片（8 枚）**：
  - `远程拾取`（T1）：瞄准掉落物并牵引至身边
  - `远程工作`（T1）：部署/召回悬空工具，单格远程挖掘、剪毛、耕地与点火
  - `危险预警`（T1）：零耗电被动战术雷达（需供电），AR 弧标预警敌对/发怒生物与来袭弹射物，并提示前方岩浆与悬崖落差
  - `轻型链路`（T2）：解锁全系列原版非敌对生物意识投射
  - `远程交互`（T2）：视线远程交互方块，配合神经链路连接器绑定最多 6 个容器/界面方块并在背包「远程终端」分页信号半径内访问
  - `意识潜行`（T2）：脱离躯体进行侦察并标定危险源与敌对目标，结束后沿轨迹回放归位
  - `强袭劫持`（T3）：解锁铁傀儡、苦力怕及主世界/下界/袭击/深暗之域非 Boss 敌对生物意识投射
  - `弹射物追踪`（T3）：手持弹射武器时在 45° 视锥内自动锁定并追踪目标
- **配套设施与工具**：脑机充能台（支持红石/紫水晶燃料与漏斗自动化）、神经链路连接器（潜行+右键绑定/解绑容器与 GUI 方块，终端支持右键重命名）
- **配置与扩展**：JSON 配置文件 `config/neurolink.json`（含 `interfaces` / `energy` / `overload` / `abilities` / `client` 5 个分区）、数据包 Tags（黑名单与额外白名单扩展）、数据包自定义生物投射配置（`data/<namespace>/neurolink/projection_profiles/*.json`），以及原生配置界面（Fabric 可选 ModMenu 入口，Forge 集成原生 `ConfigScreenFactory`，`/neurolink config` 命令双端均可直接打开）
- **默认快捷键**：`N` 打开脑机配置面板（装有远程交互芯片时可在 `E` 背包顶部切换「远程终端」分页），`R` / `Shift+R` 触发统一神经能力、切换弹射锁定目标或断开意识投射，`X` 进入/退出意识潜行

### 数据包自定义投射配置

在任意数据包中创建 `data/<namespace>/neurolink/projection_profiles/<name>.json` 并执行 `/reload`，即可为模组生物新增意识投射支持，或局部覆盖原版内置生物参数（服务端会自动通过 S2C 同步至客户端）：

- **优先级**：`projection_blacklist` 标签 > 数据包自定义配置 > 内置原版配置 > `light_link_extra` / `assault_hijack_extra` 标签回退
- **主要字段**：`entityType`（必填 `namespace:path`）、`requiredChip`（`light_link` / `assault_hijack`，新增生物必填，覆盖原版可省略）、`energyCostPerSecond`（`1..500`）、`movementKind`（如 `AERIAL_3D` / `GROUND_AGILE` / `AQUATIC_3D` / `AMPHIBIOUS_3D` / `LAVA_STRIDER` / `GROUND_GLIDE` / `GROUND_HEAVY`）、`moveSpeed`（`0.05..1.5`）、`verticalSpeed`（`0.0..1.0`）、`jumpVelocity`（`0.0..1.5`）、`immuneToFallDamage`、`abilityCooldownTicks`（`0..1200`）、`abilityKey`、`abilityInput`（`PASSIVE` / `ATTACK` / `USE` / `ATTACK_OR_USE`）
- **声明式技能 `ability`**：支持 `type`（`BUILTIN` / `NONE` / `MELEE` / `LUNGE` / `DASH`）及参数 `reach`、`damageMultiplier`、`knockback`、`dashSpeed`、`dashLift`

### MultiLoader 目录结构

- `common/`：VanillaGradle `0.2.2`（Official Mojang Mappings），共享核心逻辑、组件 POJO、网络编解码、注册表持有者、客户端 UI/HUD/渲染器、33 个共享 Mixin、资源与数据包，以及全部 28 个 JUnit 5 单元测试
- `fabric/`：Fabric Loom `1.10.5`，Fabric 入口、注册器、CCA `5.2.3` 轻量包装（已内嵌）、Fabric 网络/事件桥、ModMenu 可选适配、Fabric 专属 `InventoryCanUseMixin` 与 `InGameHudMixin`
- `forge/`：ForgeGradle `6.0.54` + MixinGradle `0.7.38` + `jarJar`，Forge `@Mod` 入口、`DeferredRegister`、Forge Capability 双层同步、`SimpleChannel` 桥接、事件桥（含 `RenderGuiOverlayEvent.Pre` 底部 HUD 隐藏）、原生 `ConfigScreenFactory`、内嵌 `mixinextras-forge:0.4.1` 及 Forge 具体容器类 Mixin

### 环境与依赖

- **Java**：JDK 17+
- **Minecraft**：1.20.1（Official Mojang Mappings）
- **构建工具**：Gradle `8.13` Wrapper（`gradlew` / `gradlew.bat`）
- **Fabric 运行依赖**：
  - Fabric Loader `>= 0.16.14`
  - Fabric API（当前配置：`0.92.12+1.20.1`）
  - Cardinal Components API Base & Entity `5.2.3`（已内嵌打包）
  - ModMenu `>= 7.0.0`（可选）
- **Forge 运行依赖**：
  - Minecraft Forge `>= 47.3.0`（当前配置：`1.20.1-47.3.0`）
  - MixinExtras Forge `0.4.1`（已通过 `jarJar` 内嵌打包）

### 构建与运行

**Windows（PowerShell 7 / `pwsh`）**：

```powershell
# 运行全仓单元测试并同时构建 Fabric 与 Forge 发行包
.\gradlew.bat clean test build

# 分别构建单端发行包
.\gradlew.bat :fabric:build
.\gradlew.bat :forge:build

# 产物路径
#   fabric/build/libs/neurolink-fabric-1.20.1-1.1.0.jar
#   forge/build/libs/neurolink-forge-1.20.1-1.1.0.jar

# 启动开发客户端 / 专用服务器
.\gradlew.bat :fabric:runClient
.\gradlew.bat :fabric:runServer
.\gradlew.bat :forge:runClient
.\gradlew.bat :forge:runServer
```

**Linux / macOS**：

```bash
./gradlew clean test build
./gradlew :fabric:runClient
./gradlew :forge:runClient
```

### 开源协议

本项目基于 [GNU General Public License v3.0 or later (GPL-3.0-or-later)](LICENSE) 开源。

---

## English

### Overview

**NeuroLink** is a lightweight Vanilla+ Minecraft 1.20.1 (**Fabric + Forge MultiLoader**) mod with zero extra mandatory framework dependencies. A single shared `common/` codebase builds both Fabric and Forge release JARs, featuring Tier 1–3 neural interfaces, built-in vital scanning, 60+ vanilla mob consciousness projection, consciousness stealth & replay, floating remote work tools, remote container terminals, projectile tracking, and passive danger warnings.

- **Neural Interfaces (Tier 1–3)**: Equipped in a dedicated neural slot alongside any helmet, providing 3D wearable models, chip bandwidth, NL energy, and built-in vital scanning
- **Neural Chips (8 types)**:
  - `Remote Pull` (T1): Highlights and pulls aimed dropped items toward you
  - `Remote Work` (T1): Deploys/recalls a floating tool for single-block remote mining, shearing, tilling, and ignition
  - `Danger Warning` (T1): Passive zero-drain tactical radar (requires power) with directional AR arcs for hostile/angered mobs and incoming projectiles, plus ahead lava and cliff drop alerts
  - `Light Link` (T2): Unlocks consciousness projection for all non-hostile vanilla mobs
  - `Remote Interact` (T2): Gaze interaction plus up to 6 bound containers/GUI blocks linked via the Neural Link Connector and accessed from the Inventory screen's Remote Terminal tab within signal range
  - `Consciousness Stealth` (T2): Detaches consciousness for scouting and marking hazards/hostiles, then replays the path back to the body
  - `Assault Hijack` (T3): Unlocks hijacking of Iron Golems, Creepers, and non-boss hostile mobs across the Overworld, Nether, Raids, and Deep Dark
  - `Projectile Tracking` (T3): Auto-locks targets in a 45° cone while holding ranged weapons for homing projectiles
- **Support Blocks & Tools**: Neural Charger (Redstone/Amethyst fueling with hopper & comparator support) and Neural Link Connector (Sneak + Right-Click to bind/unbind containers & GUI blocks, with right-click renaming in the Remote Terminal)
- **Configuration & Datapacks**: JSON config at `config/neurolink.json` (`interfaces` / `energy` / `overload` / `abilities` / `client` sections), datapack tags for blacklists/allowlists, custom datapack projection profiles (`data/<namespace>/neurolink/projection_profiles/*.json`), and native config screen (optional ModMenu on Fabric, native `ConfigScreenFactory` on Forge, plus `/neurolink config` on both loaders)
- **Default Keybinds**: `N` opens the Neural Interface panel (with a top Remote Terminal tab inside `[E]` Inventory when the Remote Interact Chip is installed); `R` / `Shift+R` triggers context-aware neural abilities, cycles projectile locks, or disconnects projection; `X` toggles Consciousness Stealth

### MultiLoader Layout

- `common/`: VanillaGradle `0.2.2` (Official Mojang Mappings) — shared gameplay, POJO components, networking codecs/dispatchers, `Supplier<T>` registry holders, client UI/HUD/renderers, 33 shared mixins, assets/data, and all 28 JUnit 5 test classes
- `fabric/`: Fabric Loom `1.10.5` — entrypoint, registries, thin bundled CCA `5.2.3` wrappers, Fabric event/network bridges, optional ModMenu integration, Fabric-only `InventoryCanUseMixin` and `InGameHudMixin`
- `forge/`: ForgeGradle `6.0.54` + MixinGradle `0.7.38` + `jarJar` — `@Mod` entrypoint, `DeferredRegister`, Forge Capabilities with owner/tracking dual sync, `SimpleChannel` bridge, event bridge (including `RenderGuiOverlayEvent.Pre` HUD suppression), native `ConfigScreenFactory`, bundled `mixinextras-forge:0.4.1`, and concrete container mixins

### Build & Run

**Windows (PowerShell 7 / `pwsh`)**:

```powershell
# Run unit tests and build both Fabric & Forge release JARs
.\gradlew.bat clean test build

# Outputs:
#   fabric/build/libs/neurolink-fabric-1.20.1-1.1.0.jar
#   forge/build/libs/neurolink-forge-1.20.1-1.1.0.jar

# Launch dev client or dedicated server
.\gradlew.bat :fabric:runClient
.\gradlew.bat :fabric:runServer
.\gradlew.bat :forge:runClient
.\gradlew.bat :forge:runServer
```

**Linux / macOS**:

```bash
./gradlew clean test build
./gradlew :fabric:runClient
./gradlew :forge:runClient
```

### License

Licensed under the [GNU General Public License v3.0 or later (GPL-3.0-or-later)](LICENSE).
