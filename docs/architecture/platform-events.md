# 各平台事件支持矩阵与降级说明

本文档说明 KuroBridge Pure 在不同服务端、模组端与代理端平台（Paper / Spigot / Folia / Fabric / NeoForge / Velocity / BungeeCord）下对 `kurobridge-ws` 全部出站事件的支持情况、多服标识注入规则与跨版本降级策略。

## 平台事件支持矩阵

| 事件帧 (`type`) | Paper 1.19+ / Purpur / Leaves | Paper 1.12~1.18 / Spigot / CraftBukkit | Folia | Fabric (`1.20.1~1.21.11` / `26.1+`) | NeoForge (`1.21.1~1.21.11` / `26.1+`) | Velocity 3.x | BungeeCord / Waterfall |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `chat`（游戏→平台） | 支持（`AsyncChatEvent`） | 支持（`AsyncPlayerChatEvent`） | 支持（`AsyncChatEvent`） | 支持（`ServerMessageEvents.CHAT_MESSAGE`） | 支持（`ServerChatEvent`） | 支持（`PlayerChatEvent`，附带 `serverName`） | 支持（`ChatEvent`，附带 `serverName`） |
| `join` | 支持（`PlayerJoinEvent`） | 支持（`PlayerJoinEvent`） | 支持（`PlayerJoinEvent`） | 支持（`ServerPlayConnectionEvents.JOIN`） | 支持（`PlayerLoggedInEvent`） | 支持（`PostLoginEvent`，附带可选 `serverName`） | 支持（`PostLoginEvent`，附带可选 `serverName`） |
| `leave` | 支持（`PlayerQuitEvent`，踢出可去重） | 支持（`PlayerQuitEvent`，踢出可去重） | 支持（`PlayerQuitEvent`，踢出可去重） | 支持（`ServerPlayConnectionEvents.DISCONNECT`，踢出可去重） | 支持（`PlayerLoggedOutEvent`，踢出可去重） | 支持（`DisconnectEvent`，踢出可去重，附带 `serverName`） | 支持（`PlayerDisconnectEvent`，踢出可去重，附带 `serverName`） |
| `death` | 支持（`PlayerDeathEvent`） | 支持（`PlayerDeathEvent`） | 支持（`PlayerDeathEvent`） | 支持（`ALLOW_DEATH` 预抓取 + `AFTER_DEATH`） | 支持（`LivingDeathEvent`） | 不适用（代理端无死亡事件） | 不适用（代理端无死亡事件） |
| `advancement` | 完整支持（标题 + `frameType` + 过滤配方与非广播进度） | 降级支持（见下方降级说明） | 完整支持 | 完整支持（`PlayerAdvancementsMixin` 拦截进度达成并过滤配方与非广播进度） | 完整支持（`AdvancementEvent.AdvancementEarnEvent`，过滤配方与非广播进度） | 不适用（代理端无进度事件） | 不适用（代理端无进度事件） |
| `kick` | 支持（`PlayerKickEvent`） | 支持（`PlayerKickEvent`） | 支持（`PlayerKickEvent`） | 支持（`ServerCommonPacketListenerImplMixin#disconnect`） | 支持（`ServerCommonPacketListenerImplMixin#disconnect`） | 受限支持（`KickedFromServerEvent`，仅后端踢出且断离代理；直踢见下方说明） | 受限支持（`ServerKickEvent`，仅未取消的踢出；直踢见下方说明） |
| `ban` | 支持（`PlayerKickEvent` + `Player#isBanned()` 判定） | 支持（`PlayerKickEvent` + `Player#isBanned()` 判定） | 支持（`PlayerKickEvent` + `Player#isBanned()` 判定） | 支持（`disconnect` + `UserBanList` 判定） | 支持（`disconnect` + `UserBanList` 判定） | 不适用（代理端无原版封禁列表） | 不适用（代理端无原版封禁列表） |
| `broadcast` | 支持（API 入口、`/kurobridge broadcast`、TPS 告警） | 支持（API 入口、`/kurobridge broadcast`、TPS 告警） | 支持（API 入口、`/kurobridge broadcast`、TPS 告警） | 支持（API 入口、`/kurobridge broadcast`、TPS 告警） | 支持（API 入口、`/kurobridge broadcast`、TPS 告警） | 支持（`BridgeRelay#systemBroadcast` + `/kurobridge broadcast`） | 支持（`BridgeRelay#systemBroadcast` + `/kurobridge broadcast`） |
| `server_switch` | 不适用（单子服端） | 不适用（单子服端） | 不适用（单子服端） | 不适用（单子服端） | 不适用（单子服端） | 支持（`ServerConnectedEvent`，跳过首次进服） | 支持（`ServerSwitchEvent`，跳过首次进服） |
| `status` | 完整支持（原生 `Server#getTPS()` + 在线玩家列表） | 降级支持（`TpsSampler` 20-tick 滑动窗口） | 降级支持（`GlobalRegionScheduler` + `TpsSampler`） | 支持（`TpsSampler` 1 分钟滑动窗口 + 在线玩家列表，支持周期上报与 `liveQuery`） | 支持（`TpsSampler` 1 分钟滑动窗口 + 在线玩家列表，支持周期上报与 `liveQuery`） | 支持（`tps = 0.0` + 全代理在线玩家列表） | 支持（`tps = 0.0` + 全代理在线玩家列表） |
| `server_start` / `server_stop` | 支持 | 支持 | 支持 | 支持 | 支持 | 支持 | 支持 |

## 多服标识规范与代理端聚合

所有服务端出站事件（`chat`、`join`、`leave`、`death`、`advancement`、`kick`、`ban`、`broadcast`、`server_switch`、`status`、`server_start`、`server_stop`）均由 `BridgeRelay` 统一注入可选字段：

- `serverId`：取自 `config.jsonc` 的 `server.id`（缺省 `kurobridge-pure`），用于下游多服聚合、来源标识与事件去重。
- `serverName`：仅在代理端（Velocity / BungeeCord）场景下填充玩家当前所在后端子服名称（如 `lobby`、`survival`）；单子服部署时不输出该字段（`null` 省略）。

新字段均为可选（optional），旧版对端依据协议「未知键剥离」与「未知事件帧忽略」规则完全向后兼容，不会引发断连或解析错误。

## 平台降级与去重策略

### 1. 进度/成就事件（`advancement`）降级

`AdvancementListener`（Bukkit）与模组端进度监听按以下规则处理：

1. **配方过滤**：任何 `recipes/*`（或命名空间键包含 `:recipes/`）的配方解锁进度均直接忽略，防止配方书解锁刷屏。
2. **现代路径（Paper / Spigot 1.19+ / Fabric / NeoForge）**：
   - Paper / Spigot 通过反射调用 `Advancement#getDisplay()`；NeoForge 监听 `AdvancementEvent.AdvancementEarnEvent`；Fabric 通过 `PlayerAdvancementsMixin` 拦截 `award(...)` 并检测由未完成变为完成。
   - 若 `doesAnnounceToChat()` / `shouldAnnounceChat()` 返回 `false`，直接忽略（过滤隐藏/技术/根进度）。
   - 提取展示标题（剥离格式/颜色码）及框类型（`task` / `goal` / `challenge`）。
3. **旧版降级（Bukkit 1.12.2 ~ 1.18.2）**：服务端无 `getDisplay()` API 时：
   - 自动跳过 `root` / `*/root` 根进度；
   - `title` 回退为进度键路径（如 `story/mine_diamond`）；
   - `frameType` 省略（`null`），下游按通用进度展示即可。

### 2. 踢出/封禁与退服去重（`kick` / `ban` vs `leave`）

- **Bukkit/Paper/Folia**：踢出或封禁玩家时先触发 `PlayerKickEvent`（通过 `Player#isBanned()` 区分 `ban` 与 `kick`），紧接着触发 `PlayerQuitEvent`。`ConnectionListener` 在 5 秒窗口内记录该玩家 UUID，若 `forward.suppressLeaveOnKick` 为 `true`（默认开启），则抑制重复 `leave` 并照常推送更新后的 `status` 快照。
- **Fabric / NeoForge**：通过 `ServerCommonPacketListenerImplMixin#disconnect` 拦截服务端断开调用，识别 `ServerGamePacketListenerImpl` 并查询 `UserBanList` 区分 `ban` 与 `kick`，接入 `ModBridge.onPlayerKickOrBan` 并在 `onPlayerLeave` 消费 5 秒去重窗口（同样受 `forward.suppressLeaveOnKick` 控制并保持 `status` 在线人数准确）。
- **Velocity / BungeeCord（代理端客观限制）**：
  - **Velocity**：`VelocityEventListener` 监听 `KickedFromServerEvent`（`PostOrder.LAST`），仅当玩家已登录且最终结果为 `DisconnectPlayer`（即确实被踢出代理，而非转入 fallback 子服）时上报 `kick` 并记入 5 秒去重窗口，`DisconnectEvent` 据此去重 `leave`。
  - **BungeeCord / Waterfall**：`BungeeEventListener` 监听 `ServerKickEvent`（`EventPriority.HIGHEST`），仅当玩家已登录且事件未被取消（非切回 fallback 子服）时上报 `kick` 并记入 5 秒去重窗口，`PlayerDisconnectEvent` 据此去重 `leave`。
  - **客观边界**：若代理端其他插件直接调用 `Player#disconnect(...)` / `ProxiedPlayer#disconnect(...)` 强制断连，代理平台不会触发 `KickedFromServerEvent` / `ServerKickEvent`，因此仍会按普通 `leave` 上报。
- 若配置关闭 `forward.suppressLeaveOnKick: false`，则 `kick`/`ban` 与 `leave` 均正常发送。

### 3. 跨服切换防刷屏（`server_switch`）

- **Velocity**：监听 `ServerConnectedEvent`，仅在 `event.getPreviousServer()` 非空且目标子服名与来源子服名不同时上报 `server_switch`；首次进服连接不重复发送 `server_switch`（由 `PostLoginEvent` 发送 `join`）。
- **BungeeCord / Waterfall**：监听 `ServerSwitchEvent`，仅在 `event.getFrom()` 非空且目标子服名与来源子服名不同时上报 `server_switch`。
- 若希望多服群聊仅由代理端统一桥接，建议只在代理端部署本插件，或在子服端按 `forward.events` 关闭重复事件开关。

### 4. TPS 采集与异常告警降级

- **Paper 1.19+ / Purpur / Leaves**：直接使用原生 `Server#getTPS()[0]`（1 分钟均值）。
- **Spigot / CraftBukkit / Folia / Fabric / NeoForge**：原生 `getTPS()` 缺失或不可用时，统一使用 20-tick 滑动窗口 `TpsSampler`（Folia 走 `GlobalRegionScheduler`，模组端由服务端 tick 结束回调驱动）。
- **TPS 异常告警**：在 `status.tpsAlert` 中配置 `enabled: true`、`threshold`（默认 `15.0`）、`durationSeconds`（默认 `30`）与 `cooldownSeconds`（默认 `300`）后，当 TPS 持续低于阈值达到配置时长即通过 `broadcast` 事件（`source: "tps_monitor"`, `level: "warn"`）推送告警，受 `forward.events.broadcast` 开关与内容过滤规则控制。
- **Velocity / BungeeCord**：代理端无游戏 tick 概念，`status.tps` 固定上报 `0.0`；`TpsAlertMonitor` 将 `tps <= 0.0` 视为无有效 TPS 数据，自动跳过告警，不会产生误报。

### 5. 白名单网关与代理端行为

- **Paper / Spigot / Folia / Fabric / NeoForge**：分别通过 `PaperWhitelistGateway` 与 `ModWhitelistGateway` 经服务端控制台执行 `whitelist list/add/remove`，对接 MC 原生 `whitelist.json`（SSOT）及 `WhitelistService` 群内自助绑定与审批流。
- **Velocity / BungeeCord**：代理端本身无单服 `whitelist.json`。`VelocityWhitelistGateway` 与 `BungeeWhitelistGateway` 动态探测代理端是否注册了兼容 `/whitelist` 的插件命令：若存在则委派执行并完整打通 `WhitelistService`；若不存在则返回明确错误提示，指引在代理端安装兼容 `/whitelist` 的白名单插件或在后端子服部署 PureJE，避免静默失败。
