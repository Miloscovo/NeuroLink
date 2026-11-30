# NeuroLink

[简体中文](#简体中文) | [English](#english)

---

## 简体中文

### 项目简介

**NeuroLink** 是一个面向 Minecraft 1.20.1（Fabric）的原版增强（Vanilla+）模组工程，提供神经接口、远程生物意识投射、远程工作工具与功能神经芯片等机制。

- **脑机接口（T1–T3）**：独立神经槽位穿戴（不占用头盔），提供带宽容量、NL 电池与内置生命扫描
- **功能芯片（6 枚）**：远程拾取、远程工作、轻型链路（悦灵）、远程交互（T2 容器/工作台/功能与红石方块）、强袭劫持（铁傀儡/苦力怕）、弹射物追踪（T3 锥形锁定/切锁）
- **配套设施**：紫铜中继器（多跳扩展意识投射信号半径）、脑机充能台（支持红石/紫水晶燃料与漏斗自动化）
- **默认快捷键**：`N` 打开脑机配置面板，`R` / `Shift+R` 触发统一神经能力、切换弹射锁定目标或断开意识投射

### 环境与依赖

- **Java**：JDK 17+
- **Minecraft**：1.20.1
- **构建工具**：Gradle Wrapper（`gradlew` / `gradlew.bat`，Fabric Loom `1.10.5`）
- **运行依赖**：
  - Fabric Loader `>= 0.16.0`（当前配置：`0.16.14`）
  - Fabric API（当前配置：`0.92.12+1.20.1`）
  - Cardinal Components API Base & Entity `>= 5.2.0`（当前配置：`5.2.3`，已内嵌打包）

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

**Linux / macOS**：

```bash
# 运行单元测试
./gradlew test

# 构建模组 JAR（产物位于 build/libs/）
./gradlew build

# 启动开发客户端
./gradlew runClient
```

### 开源协议

本项目基于 [MIT License](LICENSE) 开源。

---

## English

### Overview

**NeuroLink** is a Minecraft 1.20.1 (Fabric) mod project featuring Vanilla+ neural link interfaces, remote mob projection, remote work tools, and neural chips.

- **Neural Interfaces (Tier 1–3)**: Equipped in a dedicated neural slot alongside any helmet, providing bandwidth, NL energy, and built-in vital scanning
- **Neural Chips (6 types)**: Remote Pull, Remote Work, Light Link (Allay), Remote Interact (Tier 2 containers, workstations, functional blocks & redstone switches), Assault Hijack (Iron Golem / weakened Creeper), and Projectile Tracking (Tier 3 homing lock-on)
- **Support Blocks**: Copper-Amethyst Relay (multi-hop projection range extension) and Neural Charger (Redstone/Amethyst fueling with hopper & comparator support)
- **Default Keybinds**: `N` opens the Neural Interface panel; `R` / `Shift+R` triggers context-aware neural abilities, cycles projectile locks, or disconnects projection

### Requirements & Dependencies

- **Java**: JDK 17+
- **Minecraft**: 1.20.1
- **Build Tool**: Gradle Wrapper (`gradlew` / `gradlew.bat`, Fabric Loom `1.10.5`)
- **Runtime Dependencies**:
  - Fabric Loader `>= 0.16.0` (configured: `0.16.14`)
  - Fabric API (configured: `0.92.12+1.20.1`)
  - Cardinal Components API Base & Entity `>= 5.2.0` (configured: `5.2.3`, bundled via `include`)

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

Licensed under the [MIT License](LICENSE).
