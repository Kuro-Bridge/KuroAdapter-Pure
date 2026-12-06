# 已知边界与显式非目标

本文是行为边界与有意取舍的唯一清单，逐条附代码依据。改掉任何一条前，先更新本文。

## 传输层与协议能力边界（已落地）

| 能力 | 默认与可配行为 | 依据 |
| :--- | :--- | :--- |
| 原生 TLS（`wss://`） | 默认关闭（明文 `ws://`）；`ws.tls.enabled=true` 时支持 PKCS12/JKS Keystore 或 X.509 + PKCS#8 PEM（相对路径基于插件数据目录解析），启用 `DefaultSSLWebSocketServerFactory`。配置非法、文件缺失、密码错误或遇到未转换的 PKCS#1 私钥时启动期 fail-fast 抛 `ConfigException` 指路 | `PureConfig.WsTlsConfig`、`TlsContextFactory`、`PureWsServer`、`BridgeRuntime` |
| 单帧最大字节上限 | 默认 `ws.maxFrameSize = 1048576`（1 MiB），最小允许 `1024`（1 KiB），经 `Draft_6455` 帧上限生效；超限帧由服务端以 WS 关闭码 `1009`（Message Too Big）拒收，防止超大帧内存冲击 | `PureConfig.WsListen`、`PureWsServer` |
| 库级心跳保活 | 默认 `ws.connectionLostTimeoutSeconds = 60`（秒，0 = 关闭），经 Java-WebSocket `setConnectionLostTimeout` 启用协议层 ping/pong 保活检测，与应用层 30s 空闲超时（`IdleTracker`）形成互补 | `PureConfig.WsListen`、`PureWsServer`、`IdleTracker` |
| 长命令输出分段回传 | 默认 `ws.commandChunkThreshold = 1500` 字符（0 = 关闭分段）。短输出（<= 阈值）保持单帧直发且不附带分段字段（完全向后兼容）；超阈值按行/字符（避开 UTF-16 代理对撕裂）自动切分，复用同一请求 `id` 连续回传带 `chunkIndex`、`totalChunks`、`isFinal` 的 `command_result` 帧 | `CommandOutputChunker`、`PeerSession.sendCommandResult`、`Frames.commandResult`、`OutboundFrames.commandResult` |
| 转发策略与内容过滤（`ForwardRules`） | 支持双向独立开关（`gameToPlatform`/`platformToGame`）、12 类事件开关（`chat`/`join`/`leave`/`death`/`advancement`/`kick`/`ban`/`broadcast`/`server_switch`/`status`/`server_start`/`server_stop`）、`suppressLeaveOnKick` 踢出/封禁退服去重、关键词黑名单与正则表达式过滤，运行期可热更 | `ForwardRules`、`BridgeRelay`、`PureConfig.ForwardConfig` |
| 跨平台事件矩阵 | 已实现 Bukkit/Paper（`:plugins:bukkit`）、BungeeCord（`:plugins:bungee`）、Velocity（`:plugins:velocity`）插件端与 Fabric/NeoForge（`mods/`）模组端，各平台支持事件差异与字段口径见 [platform-events.md](platform-events.md) | `settings.gradle.kts`、[platform-events.md](platform-events.md) |
| 命令权限分级（`AdminTable`） | 支持全局黑名单（`commands.denied`，最高优先级）、普通群友安全命令白名单（`commands.publicAllowed`）、命名权限组（`commands.groups`）与按频道管理员配置（`admins[]` 含 `allowedCommands`/`deniedCommands`，支持前缀、通配 `*` 与 `regex:`），运行期可热更 | `AdminTable`、`PureConfig.CommandPolicyConfig`、`BridgeRelay.onCommand` |
| 状态周期上报与实时查询 | 默认 `status.intervalSeconds = 60`（0 = 关闭周期上报）、`status.liveQuery = true`（`query status`/`players` 优先实时采集，采集器未注册或关闭时回退缓存快照），并支持可选 `status.tpsAlert` TPS 异常 `broadcast` 告警 | `BridgeRuntime`、`BridgeRelay.latestStatus`、`TpsAlertMonitor` |

## 行为边界（接受语义，非缺陷）

| 边界 | 说明 | 依据 |
| :--- | :--- | :--- |
| `query status` 无快照兜底 | 全新起服且未配置实时采集器或尚未产生任何状态快照时，正确回 `{ok:false, error:"no status yet"}`；关闭 `liveQuery` 且事件稀疏时缓存可能滞后 | `PeerSession.answerQuery` + `BridgeRelay.latestStatus` |
| `version` 命令仅捕获同步首行输出 | vanilla 命令回退 console 执行后，反馈经 log4j appender 收集；只收 `Server thread` 在 attach/detach 窗口内的日志，异步余量直落控制台、不进回执 | `VanillaFeedbackCapture`（仅 `Server thread` + 窗口）、`PaperCommandDispatcher` |
| 代理端白名单与直踢边界 | BungeeCord / Velocity 无单服 `whitelist.json`：`WhitelistGateway` 动态探测代理端是否注册兼容 `/whitelist` 的插件命令，无则明确拒绝并指路后端或插件；代理直调 `disconnect` 不触发踢出事件，仍按 `leave` 上报 | `BungeeWhitelistGateway`、`VelocityWhitelistGateway`、`BungeeEventListener`、`VelocityEventListener` |
| `PeerSession.helloTimer` 跨线程良性竞态 | 计时器句柄仅 WS 线程持有，但定时器回调在调度线程触发；`Cancellable.cancel` 幂等，竞争结果仅为多余的空操作，判定为良性既有边界 | `PeerSession` 定时器字段注释 |
| 关停窗口任务丢弃 | 插件 disable 后业务回调调度必抛，处理为 warn + 丢弃；等待 command 回执的对端由其自身 10s 超时兜底，服务端无悬挂义务 | `BukkitBusinessScheduler.dispatch` |
| PEM 私钥格式边界 | 原生 PEM 模式仅依赖 JDK 8 标准库，要求无加密 PKCS#8（`-----BEGIN PRIVATE KEY-----`）；传统 PKCS#1/SEC1 私钥在启动期 fail-fast 提示转换为 PKCS#8 或改用 PKCS12 证书库 | `TlsContextFactory.parsePkcs8PrivateKey` |
| plain 序列化器 deprecation | paper-api 1.21.4 只暴露 `PlainComponentSerializer.plain()`（adventure 4.15 起 deprecated），局部压制使用；升级后换 `plainText()` | `PlainText` |

## 有意取舍（设计决策，勿当缺陷修）

- **空 token 拒绝启动监听**：对主仓“WARN 不阻断”的有意安全偏差（fail-fast 门禁，见 [core-config.md](../modules/core-config.md)）。
- **端口绑定失败不回退动态端口**：回退会静默破坏对端静态 url，SEVERE 指路改 `ws.port` 后重启。
- **reload 不重建配置文件**：运行期文件缺失直接报错保留旧配置，生成仅发生在启用期。
- **用户聊天内容不转换颜色码**：`display.translateColorCodes` 仅转换配置模板与前缀中的 `&` / `&#RRGGBB` 颜色码，不对平台用户发送的 `content` 转色，防止格式注入。
- **TLS / 帧上限 / 保活超时为冷配置**：`ws.*` 涉及服务端监听套接字与工厂初始化，修改后由 `ConfigReloadReport` 归入 `restartPending`，重启生效。

## 显式非目标

- **非玩家聊天源不转发为 `chat`**：控制台 `say` 等非玩家源不进 `chat` 事件（受控系统公告走独立 `broadcast` 事件帧，不破坏 `chat` 仅限玩家源约定）。
- **不引入重型加密/传输第三方库**：TLS 与 JSON/WS 能力均复用 JDK 标准库、Jackson 与 Java-WebSocket，不引入 Netty / BouncyCastle / Jetty / Gson。
- **无嵌入式协议端**：不做对端内嵌（全量线 embedded 形态的能力），由外部对端主动连入。

## 文档化时明确写“无”的项

Jetty / Gson / Netty / BouncyCastle 依赖（JSON = Jackson，WS = Java-WebSocket，TLS = JDK `javax.net.ssl`）、`runtime` / `embedded` 配置段、`/kurobridge` 的 `reload` / `broadcast` 以外子命令——以上均不存在于代码中，新增文档勿凭空补写。
