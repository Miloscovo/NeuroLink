# NeuroLink

[简体中文](#简体中文) | [English](#english)

---

## 简体中文

### 项目简介

**NeuroLink** 是一个面向 Minecraft 1.20.1（Fabric）的原版增强（Vanilla+）模组，提供 T1–T3 脑机接口、内置生命扫描、60+ 原版生物意识投射、悬空工作工具、远程交互终端、弹射物追踪与被动战术危险预警。

- **脑机接口（T1–T3）**：独立神经槽位穿戴（兼容所有头盔），提供带宽容量、NL 电池、3D 穿戴模型与内置生命扫描
- **功能芯片（7 枚）**：
  - `远程拾取`（T1）：瞄准掉落物并牵引至身边
  - `远程工作`（T1）：部署/召回悬空工具，单格远程挖掘、剪毛、耕地与点火
  - `危险预警`（T1）：零耗电被动战术雷达（需供电），AR 弧标预警敌对/发怒生物与来袭弹射物，并提示前方岩浆与悬崖落差
  - `轻型链路`（T2）：解锁全系列原版非敌对生物意识投射
  - `远程交互`（T2）：视线远程交互方块，配合神经链路连接器绑定最多 6 个容器/界面方块并在背包「远程终端」分页信号半径内访问
  - `强袭劫持`（T3）：解锁铁傀儡、苦力怕及主世界/下界/袭击/深暗之域非 Boss 敌对生物意识投射
  - `弹射物追踪`（T3）：手持弹射武器时在 45° 视锥内自动锁定并追踪目标
- **配套设施与工具**：脑机充能台（支持红石/紫水晶燃料与漏斗自动化）、神经链路连接器（潜行+右键绑定/解绑容器与 GUI 方块，终端支持右键重命名）
- **配置与扩展**：JSON 配置文件 `config/neurolink.json`（含 `interfaces` / `energy` / `overload` / `abilities` / `client` 5 个分区）、数据包 Tags（黑名单与额外白名单扩展）、数据包自定义生物投射配置（`data/<namespace>/neurolink/projection_profiles/*.json`），以及可选 ModMenu 配置界面（`/neurolink config` 命令同样可直接打开）
- **默认快捷键**：`N` 打开脑机配置面板（装有远程交互芯片时可在 `E` 背包顶部切换「远程终端」分页），`R` / `Shift+R` 触发统一神经能力、切换弹射锁定目标或断开意识投射

### 数据包自定义投射配置

在任意数据包中创建 `data/<namespace>/neurolink/projection_profiles/<name>.json` 并执行 `/reload`，即可为模组生物新增意识投射支持，或局部覆盖原版内置生物参数（服务端会自动通过 S2C 同步至客户端）：

- **优先级**：`projection_blacklist` 标签 > 数据包自定义配置 > 内置原版配置 > `light_link_extra` / `assault_hijack_extra` 标签回退
- **主要字段**：`entityType`（必填 `namespace:path`）、`requiredChip`（`light_link` / `assault_hijack`，新增生物必填，覆盖原版可省略）、`energyCostPerSecond`（`1..500`）、`movementKind`（如 `AERIAL_3D` / `GROUND_AGILE` / `AQUATIC_3D` / `AMPHIBIOUS_3D` / `LAVA_STRIDER` / `GROUND_GLIDE` / `GROUND_HEAVY`）、`moveSpeed`（`0.05..1.5`）、`verticalSpeed`（`0.0..1.0`）、`jumpVelocity`（`0.0..1.5`）、`immuneToFallDamage`、`abilityCooldownTicks`（`0..1200`）、`abilityKey`、`abilityInput`（`PASSIVE` / `ATTACK` / `USE` / `ATTACK_OR_USE`）
- **声明式技能 `ability`**：支持 `type`（`BUILTIN` / `NONE` / `MELEE` / `LUNGE` / `DASH`）及参数 `reach`、`damageMultiplier`、`knockback`、`dashSpeed`、`dashLift`

### 环境与依赖

- **Java**：JDK 17+
- **Minecraft**：1.20.1
- **构建工具**：Gradle Wrapper（`gradlew` / `gradlew.bat`，Fabric Loom `1.10.5`）
- **运行依赖**：
  - Fabric Loader `>= 0.16.0`（当前配置：`0.16.14`）
  - Fabric API（当前配置：`0.92.12+1.20.1`）
  - Cardinal Components API Base & Entity `>= 5.2.0`（当前配置：`5.2.3`，已内嵌打包）
- **可选集成**：
  - ModMenu `>= 7.0.0`（提供图形化配置入口）

### 构建与运行

**Windows（PowerShell 7 / `pwsh`）**：

```powershell
# 运行单元测试
.\gradlew.bat test

# 构建模组 JAR（产物位于 build/libs/）
.\gradlew.bat build

# 启动开发客户端
.\gradlew.bat runClient
```

**Linux / macOS**:

```bash
# 运行单元测试
./gradlew test

# 构建模组 JAR（产物位于 build/libs/）
./gradlew build

# 启动开发客户端
./gradlew runClient
```

### 开源协议

本项目基于 [GNU General Public License v3.0 or later (GPL-3.0-or-later)](LICENSE) 开源。

---

## English

### Overview

**NeuroLink** is a lightweight Vanilla+ Minecraft 1.20.1 (Fabric) mod featuring Tier 1–3 neural interfaces, built-in vital scanning, 60+ vanilla mob consciousness projection, floating remote work tools, remote container terminals, projectile tracking, and passive danger warnings.

- **Neural Interfaces (Tier 1–3)**: Equipped in a dedicated neural slot alongside any helmet, providing 3D wearable models, chip bandwidth, NL energy, and built-in vital scanning
- **Neural Chips (7 types)**:
  - `Remote Pull` (T1): Highlights and pulls aimed dropped items toward you
  - `Remote Work` (T1): Deploys/recalls a floating tool for single-block remote mining, shearing, tilling, and ignition
  - `Danger Warning` (T1): Passive zero-drain tactical radar (requires power) with directional AR arcs for hostile/angered mobs and incoming projectiles, plus ahead lava and cliff drop alerts
  - `Light Link` (T2): Unlocks consciousness projection for all non-hostile vanilla mobs
  - `Remote Interact` (T2): Gaze interaction plus up to 6 bound containers/GUI blocks linked via the Neural Link Connector and accessed from the Inventory screen's Remote Terminal tab within signal range
  - `Assault Hijack` (T3): Unlocks hijacking of Iron Golems, Creepers, and non-boss hostile mobs across the Overworld, Nether, Raids, and Deep Dark
  - `Projectile Tracking` (T3): Auto-locks targets in a 45° cone while holding ranged weapons for homing projectiles
- **Support Blocks & Tools**: Neural Charger (Redstone/Amethyst fueling with hopper & comparator support) and Neural Link Connector (Sneak + Right-Click to bind/unbind containers & GUI blocks, with right-click renaming in the Remote Terminal)
- **Configuration & Datapacks**: JSON config at `config/neurolink.json` (`interfaces` / `energy` / `overload` / `abilities` / `client` sections), datapack tags for blacklists/allowlists, custom datapack projection profiles (`data/<namespace>/neurolink/projection_profiles/*.json`), and optional ModMenu integration (also accessible via `/neurolink config`)
- **Default Keybinds**: `N` opens the Neural Interface panel (with a top Remote Terminal tab inside `[E]` Inventory when the Remote Interact Chip is installed); `R` / `Shift+R` triggers context-aware neural abilities, cycles projectile locks, or disconnects projection

### Datapack Projection Profiles

Place JSON files under `data/<namespace>/neurolink/projection_profiles/<name>.json` and run `/reload` to add modded mob projection support or override built-in mob stats (automatically synced to clients over S2C):

- **Resolution Priority**: `projection_blacklist` tag > datapack profile > built-in vanilla profile > `light_link_extra` / `assault_hijack_extra` tag fallback
- **Fields**: `entityType` (required `namespace:path`), `requiredChip` (`light_link` / `assault_hijack`; required for new mobs, optional when overriding built-ins), `energyCostPerSecond` (`1..500`), `movementKind` (`AERIAL_3D` / `GROUND_AGILE` / `AQUATIC_3D` / `AMPHIBIOUS_3D` / `LAVA_STRIDER` / `GROUND_GLIDE` / `GROUND_HEAVY`), `moveSpeed` (`0.05..1.5`), `verticalSpeed` (`0.0..1.0`), `jumpVelocity` (`0.0..1.5`), `immuneToFallDamage`, `abilityCooldownTicks` (`0..1200`), `abilityKey`, `abilityInput` (`PASSIVE` / `ATTACK` / `USE` / `ATTACK_OR_USE`)
- **Declarative `ability` object**: `type` (`BUILTIN` / `NONE` / `MELEE` / `LUNGE` / `DASH`), plus optional `reach`, `damageMultiplier`, `knockback`, `dashSpeed`, and `dashLift`

### Requirements & Dependencies

- **Java**: JDK 17+
- **Minecraft**: 1.20.1
- **Build Tool**: Gradle Wrapper (`gradlew` / `gradlew.bat`, Fabric Loom `1.10.5`)
- **Runtime Dependencies**:
  - Fabric Loader `>= 0.16.0` (configured: `0.16.14`)
  - Fabric API (configured: `0.92.12+1.20.1`)
  - Cardinal Components API Base & Entity `>= 5.2.0` (configured: `5.2.3`, bundled via `include`)
- **Optional Integration**:
  - ModMenu `>= 7.0.0` (in-game config screen button)

### Build & Run

**Windows (PowerShell 7 / `pwsh`)**:

```powershell
# Run unit tests
.\gradlew.bat test

# Build mod JAR (output in build/libs/)
.\gradlew.bat build

# Launch development client
.\gradlew.bat runClient
```

**Linux / macOS**:

```bash
# Run unit tests
./gradlew test

# Build mod JAR (output in build/libs/)
./gradlew build

# Launch development client
./gradlew runClient
```

### License

Licensed under the [GNU General Public License v3.0 or later (GPL-3.0-or-later)](LICENSE).
