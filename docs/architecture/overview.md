# 架构总览

KuroBridge Pure（KuroBridge 纯净线，仓库名 KuroAdapter-Pure）是**纯 Java 实现的 `kurobridge-ws` WS 服务端**——零 Node、零子进程、零 IPC、零嵌入式胶水。生态位置与双线选型见根 [README](../../README.md)；工程红线（零胶水、依赖白名单、`:core` 零平台 API、适配层不做协议）见 [AGENTS.md](../../AGENTS.md)，本文不重复。

## 模块划分

```text
:core              com.kurobridge.pure.core      协议层 + 业务骨架 + WS/WSS 服务端；零平台 API，可独立 JUnit 测试
:plugins:bukkit    com.kurobridge.pure(.paper)   Bukkit/Paper/Purpur/Folia 适配薄壳（universal Java 8 单包）
:plugins:bungee    com.kurobridge.pure.bungee    BungeeCord/Waterfall 代理端适配薄壳
:plugins:velocity  com.kurobridge.pure.velocity  Velocity 代理端适配薄壳
mods/fabric/*      com.kurobridge.pure.mod.*     Fabric 模组端（独立 Composite Build，消费 :core）
mods/neoforge/*    com.kurobridge.pure.mod.*     NeoForge 模组端（独立 Composite Build，消费 :core）
```

- 依赖方向：各平台适配模块 → `:core`（implementation）；`:core` 不依赖任何 Minecraft 平台 API。
- `:core` 内部分三包：
  - `protocol` — 帧编解码、消息体、收发校验、版本兼容（[wire-format.md](../protocol/wire-format.md) / [messages.md](../protocol/messages.md)）；
  - `server` — WS/WSS 服务端、TLS 上下文工厂、帧上限与库级心跳、每连接状态机、长输出分段器、调度与超时抽象（[core-server.md](../modules/core-server.md) / [session.md](../protocol/session.md) / [threading.md](threading.md)）；
  - `business` — 配置模型与 JSONC 解析、热重载报告、统一生命周期协调器 `BridgeRuntime`、业务中继 `BridgeRelay`、绑定存储、转发规则 `ForwardRules`、分级命令权限 `AdminTable`、消息格式化 `MessageFormatter`、白名单服务 `WhitelistService`、TPS 告警监控 `TpsAlertMonitor`（[core-config.md](../modules/core-config.md)）。

## 与全量线（KuroAdapter）的差异

| 维度 | 全量线 | 本仓（纯净线） |
| :--- | :--- | :--- |
| 架构 | Paper JAR 看护内嵌 Node 子进程，stdin/stdout JSON-lines IPC | 纯 Java 单体，业务与协议同 JVM |
| WS 服务端 | Node `ws` 库（引导层） | Java-WebSocket（`:core` 内 `PureWsServer`，支持原生 `wss://` TLS、帧上限与库级心跳） |
| 协议一致性 | TS 直接消费 zod schema（npm 包） | 金样本门禁逐帧对表（[testing.md](../development/testing.md)） |
| 配置 | 含 `runtime` / `embedded` 段 | 去掉两段，其余形状对齐并扩展转发/展示/权限/TLS 段（[core-config.md](../modules/core-config.md)） |
| 嵌入式 | 可内置协议端 | 无——外部对端主动连入 |

保留不变：Gradle 多模块形态、工具链（Java 25）、Spotless（palantir）、shadow fat JAR 产物。universal 基线（对齐主仓 ADR-038）：`:core`/`:plugins:bukkit` main 源集 `--release 8` + 经典 `plugin.yml`，单 jar 兼容 Paper 1.12.2 ~ 26.3。

## 业务核心组件

`:core` 的 `business` 包已提供完整可热更业务骨架，供各平台适配层经 `BridgeRuntime` 统一复用：

| 组件 | 职责 | 现状说明 |
| :--- | :--- | :--- |
| `BridgeRuntime` | 通用插件生命周期协调器（启停 / reload / 周期 status / TPS 告警） | Bukkit / Bungee / Velocity / Mod 统一复用，失败自动回收资源 |
| `BridgeRelay` | 实现 `BusinessHooks`，负责双向事件 fan-out、命令分级鉴权与白名单路由 | 替代早期 Paper 专用 `PaperRelay`，平台无关 |
| `ConfigBindingStore` | `BindingStore` 配置驱动实现（SSOT = `channels`） | `replace` 变化即触发 `bindings_updated` 广播 |
| `ForwardRules` | 双向开关、12 事件开关、踢出退服去重、关键词与正则过滤 | 已配置化并支持热重载 |
| `AdminTable` | 全局黑名单、普通群友白名单、权限组与频道管理员规则判定 | 支持前缀 / 通配 `*` / `regex:`，可热重载 |
| `WhitelistService` | 白名单自助绑定与审批队列（经 `WhitelistGateway` 落盘到 MC 原生白名单或代理白名单命令） | Bukkit/Paper（`PaperWhitelistGateway`）、Mod（`ModWhitelistGateway`）、Bungee/Velocity（探测 `/whitelist` 插件命令）均已接线 |

## 代码导航速查

```text
core/src/main/java/com/kurobridge/pure/core/
├── protocol/            帧模型与编解码（Frame/FrameCodec/Frames）、收发校验（In/OutboundFrames）、
│                        版本（ProtocolVersions/VersionCompat）、消息体（message/）
├── server/              PureWsServer、TlsContextFactory、PeerSession、CommandOutputChunker、
│                        SessionContext、调度/超时/日志抽象、IdleTracker
└── business/            BridgeRuntime、BridgeRelay、PureConfig/ConfigLoader/ConfigBootstrap/ConfigReloadReport、
                         ConfigBindingStore、ForwardRules、AdminTable、MessageFormatter、WhitelistService、TpsAlertMonitor
plugins/bukkit/          KuroBridgePurePlugin、聊天双路径监听 + 进退服/死亡/进度监听、命令与执行管线、PaperWhitelistGateway
plugins/bungee/          KuroBridgeBungeePlugin、代理端事件/命令/调度适配、BungeeWhitelistGateway
plugins/velocity/        KuroBridgeVelocityPlugin、代理端事件/命令/调度适配、VelocityWhitelistGateway
mods/                    Fabric（v1_20_21 / v26）与 NeoForge（v1_21 / v26）模组端、ModBridge、ModWhitelistGateway
```
