# 命令链路

本文覆盖两条命令链路:`/kurobridge reload`(服主本地管理命令)与 `command` 帧(平台侧来源的命令执行)。两者共用同一执行管线(`PaperCommandDispatcher`)。

## /kurobridge reload

- **注册**:经典 plugin.yml 的 commands 块声明 `kurobridge`(对齐主仓 ADR-038 universal 化,全版本可用),主类 onEnable 经 `getCommand(...).setExecutor/setTabCompleter` 挂载 `KurobridgeCommand`(实现 `CommandExecutor` + `TabCompleter`)。命令描述"KuroBridge 互通桥管理",无别名。
- **权限**:`kurobridge.reload`(plugin.yml commands 块声明,permissions 块 default op;控制台恒可);旧版 CraftBukkit 对 commands 块 permission 的执行口径不一,execute 内显式复查兜底。onCommand 由 Bukkit 在**主线程同步派发**。
- **行为**(`KurobridgeCommand.execute` → 插件主类 `performKurobridgeReload`):
  - 参数非 `["reload"]` → 回显 USAGE(命令现仅 reload 一个子命令);
  - 未启用守卫:插件未完成启用(配置非法或启动失败)→ 拒绝并说明;
  - 读盘重解析:`ConfigLoader.load` 失败 → **保留旧配置**,回显原因;文件缺失**不**重新生成(生成仅发生在启用期);
  - 成功 → 由 `BridgeRuntime.reload` 统一热更 `channels`（变化自动触发 `bindings_updated` 广播）、`admins` / `commands`（重建 `AdminTable` 原子换入）、`forward`（重建 `ForwardRules`）、`status`（重排周期上报与 `tpsAlert`）、`display`（重建 `MessageFormatter`）与 `whitelist` → 按 `ConfigReloadReport` 热冷矩阵输出回执（只列有变化项，见 [core-config.md](core-config.md)）。

## command 帧：分级权限判定与白名单路由

`BridgeRelay.onCommand`（主线程，经 `BukkitBusinessScheduler` 派发）：

1. 若命中 `whitelist` 自助/审批子命令（`whitelist bind/unbind/me/approve/reject/pending`），优先由 `WhitelistService` 按 `whitelist` 配置与管理员身份处理；
2. 其余命令经 `AdminTable.isAllowed(source.channel, source.userId, command)` 判定——按全局黑名单（`commands.denied` 最高优先级）→ 频道管理员（`admins[]`，支持 `allowedCommands`/`deniedCommands`）→ 命名权限组（`commands.groups`）→ 普通群友白名单（`commands.publicAllowed`）逐级判定（支持前缀、通配 `*` 与 `regex:`）；热重载 = 重建实例原子换入；
3. 未获放行 → warn 日志 + 同步返回 `failure("forbidden")`，不执行；
4. 放行 → 透传 `commandDispatcher.execute(command)`；结果以已完成 future 返回，`whenComplete` 回帧（超阈值输出由 `PeerSession` + `CommandOutputChunker` 自动分段回传）。

`command.command` 不含前导斜杠是**对端约定**(peer-guide),本层不校验不剥除。

## 命令执行管线(`PaperCommandDispatcher.execute`)

线程契约:仅在 Bukkit 主线程调用。执行完命令才组结果(同步完成 = 对端拿到真实执行结果)。双路径输出收集:

1. **常规路径**:创建 `CollectingCommandSender`(收集型 sender,控制台语义:`hasPermission`/`isOp` 恒 true、名为 Console;adventure 4.x 的 Audience 各 `sendMessage` 变体经默认方法链最终调用 `sendMessage(Component)`,虚分派先命中本类 override;不 override 三参 `(Identity, Component, MessageType)` 汇聚点——MessageType 在 adventure 5.x 已删除,保留 override 会在 26.x 类加载时抛 NoClassDefFoundError)→ `Bukkit.dispatchCommand(sender, command)` → 收集回显行;
2. **vanilla 回退路径**:Paper 的 `VanillaCommandWrapper` 只认内部 Craft* sender,自定义 sender 执行 vanilla 命令(如 `whitelist`)时抛"a vanilla command listener"拒绝——**只认消息文案不认异常类型**(`isVanillaListenerRejection` 遍历 Throwable 链;Paper 26.x 起连 tps/list 等 Paper 命令也走 Brigadier 统一拒绝,且包裹异常类型漂移、不再是 bukkit `CommandException`,主仓 2026-10-25 cleanroom 实证)后**回退真实 console sender 重派**;其反馈经 log4j 控制台流,由 `VanillaFeedbackCapture` 在执行窗口内挂载的收集型 appender 截取(**只收 `Server thread` 线程、attach/detach 窗口内的日志行**,两条路径互斥不重复);
3. 输出取收集行;Bukkit 路径为空则用 capture 行;命令本身抛异常(插件命令 bug 等)→ warn + `failure("命令执行异常:...")`,避免对端等到超时。

已知边界:`version` 等命令的异步余量输出直落控制台、不进回执(收集窗口设计边界)——见 [limits.md](../architecture/limits.md)。

## 白名单网关(`PaperWhitelistGateway`)

`WhitelistGateway` 接口的 Paper 实现:`whitelist list` / `whitelist add <player>` / `whitelist remove <player>` 组命令串经 `PaperCommandDispatcher` 以 CONSOLE 名义执行并收集输出,与 command 帧透传路径复用同一执行机制;结果以已完成 future 返回(失败回 `IllegalStateException(error)`)。

**现状**：已由 `BridgeRuntime` 注入 `WhitelistService`，供 `whitelist bind/unbind/me/approve/reject/pending` 自助与审批流调用；MC 原生白名单 SSOT 仍为 `whitelist.json`。
