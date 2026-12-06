# mods/ —— 模组端家族（独立 Gradle 子工程）

本目录存放所有 **Java 模组端（Fabric + NeoForge）** 两档 Universal 实现，通过 Gradle Composite Build（`includeBuild("..")`）直接源码消费根仓的 `com.kurobridge:core`，与插件端构建完全隔离（根仓 `mise run build:quiet` 不会加载 Loom / ModDevGradle）。

## 两档 Universal 产物矩阵

| 模块 | Loader | 覆盖 MC 版本 | 映射 / 字节码基线 | 最终可分发产物路径 |
| :--- | :--- | :--- | :--- | :--- |
| `:common` | 跨 Loader 公共层 | 全版本 | 纯 Java 17（零 MC 依赖，含单测） | 内部复用，打入各档 Mod JAR |
| `:fabric:v1_20_21` | Fabric（档位 1） | `1.20.1 ~ 1.21.11`（`>=1.20.1 <26.0`） | Intermediary 重映射 / Java 17 | `mods/fabric/v1_20_21/build/libs/kuroadapter-pure-fabric-1.20-1.21-<version>.jar` |
| `:fabric:v26` | Fabric（档位 2） | `26.1+`（`>=26.1`） | 原生 Mojmap（去混淆）/ Java 25 | `mods/fabric/v26/build/libs/kuroadapter-pure-fabric-26-<version>.jar` |
| `:neoforge:v1_21` | NeoForge（档位 1） | `1.21.1 ~ 1.21.11`（`[1.21.1,26.0)`） | ModDevGradle / Java 21 | `mods/neoforge/v1_21/build/libs/kuroadapter-pure-neoforge-1.21-<version>.jar` |
| `:neoforge:v26` | NeoForge（档位 2） | `26.1+`（`[26.1,)`） | ModDevGradle / Java 25 | `mods/neoforge/v26/build/libs/kuroadapter-pure-neoforge-26-<version>.jar` |

> 所有可分发 Mod JAR 均已完成第三方依赖重定位（`com.fasterxml.jackson` → `com.kurobridge.pure.libs.jackson`、`org.java_websocket` → `com.kurobridge.pure.libs.websocket`），并排除了服务端运行期自带的 `slf4j-api`。

## 功能契约（对齐插件端）

- **配置路径**：`<服务器根>/config/kurobridge-pure/config.jsonc`（存在旧版 `config.json` 时自动回退读取），复用 `:core` 配置引导、空 token fail-fast 与热重载 diff。
- **生命周期**：`SERVER_STARTED` 拉起 `PureWsServer`，`SERVER_STOPPING` 优雅关闭（已握手对端 `close 1001`）；接入周期 `status` 上报、`liveQuery` 实时查询与 `TpsAlertMonitor` 异常告警。
- **游戏 → 平台事件**：玩家聊天（仅玩家源）、玩家进/退服（附带 1 分钟滑动窗口 `TpsSampler` + 真实在线人数 + 在线玩家名列表 + JVM uptime；退服按 UUID 剔除）、玩家死亡（剥离 `§` 色码，空消息兜空串）、玩家进度/成就（过滤 `recipes/*` 与非广播进度，含标题与 `frameType`）、玩家踢出/封禁（通过 `ServerCommonPacketListenerImpl` Mixin 识别 `UserBanList` 并配合 `suppressLeaveOnKick` 去重）。
- **平台 → 游戏**：绑定频道过滤后，主线程全服广播纯文本；支持 `ModWhitelistGateway` 打通群内 `whitelist` 自助绑定与审批流。
- **命令链路**：群 `command` 帧经 `:core` 管理员表鉴权后在主线程以控制台身份执行并回传输出行；游戏内/控制台注册 `/kurobridge reload` 与 `/kurobridge broadcast <公告内容>`（权限节点 `kurobridge.reload` / `kurobridge.broadcast` 或 OP >= 2 / 控制台，Fabric 软兼容 `fabric-permissions-api-v0`，NeoForge 兼容 `PermissionAPI`）。

## 构建命令

在仓库根目录执行（复用根仓 Gradle Wrapper 与 JDK 25）：

```bash
mise run mods:build    # 全量编译 + Spotless 门禁 + :common 单测 + 4 档可分发 Mod JAR 打包
mise run mods:format   # Spotless 格式化修复（palantirJavaFormat 2.71.0）
```

单档按需构建示例：

```bash
mise exec java@25 -- ./gradlew -p mods :fabric:v1_20_21:build
mise exec java@25 -- ./gradlew -p mods :fabric:v26:build
mise exec java@25 -- ./gradlew -p mods :neoforge:v1_21:build
mise exec java@25 -- ./gradlew -p mods :neoforge:v26:build
```
