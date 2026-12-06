# mods/ —— 模组端家族（独立 Gradle 子工程）

本目录存放所有 **Java 模组端** 适配模块，通过 Gradle Composite Build（`includeBuild("..")`）直接源码消费根仓的 `com.kurobridge:core`，同时与插件端构建完全隔离（根仓 `./gradlew build` 不会加载 Loom / ModDevGradle）。

## 模块布局

| 模块 | 定位 | 状态 |
| :--- | :--- | :--- |
| `:common` | 跨 Loader 公共桥接层（基于原版 `MinecraftServer` / `ServerPlayer`） | 骨架预留 |
| `:fabric` | Fabric Loader 入口与 Fabric API 事件/命令绑定 | 骨架预留 |
| `:neoforge` | NeoForge 入口与事件总线/命令绑定 | 骨架预留 |

## 构建命令

在仓库根目录执行（复用根仓 Gradle Wrapper）：

```bash
mise exec java@25 -- ./gradlew -p mods build
```
