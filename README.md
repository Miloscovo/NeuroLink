# NeuroLink

[简体中文](#简体中文) | [English](#english)

---

## 简体中文

### 项目简介

**NeuroLink** 是一个面向 Minecraft 1.20.1（Fabric）的原版增强（Vanilla+）模组工程，提供神经接口、远程生物意识投射、念动工具与功能晶片等机制。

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

**NeuroLink** is a Minecraft 1.20.1 (Fabric) mod project featuring Vanilla+ neural link interfaces, remote mob projection, telekinetic tools, and utility chips.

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
