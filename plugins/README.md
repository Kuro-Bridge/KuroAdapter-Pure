# plugins/ —— 插件端家族

本目录存放所有 **Java 插件端与代理端** 适配模块（无混淆映射、纯标准 Gradle，构建与运行不依赖 Mod 工具链），统一由 `:plugins:universal` 聚合为单一可分发 JAR。

## 模块布局

| 模块 | 目标服务端 | 字节码基线 | 状态 |
| :--- | :--- | :---: | :--- |
| `:plugins:bukkit` | Paper / Purpur / Leaves / Spigot / CraftBukkit / Folia（1.12.2 ~ 26.x） | Java 8 | 已实现（含原生 TPS 探测 + 20-tick 采样回退、Folia `GlobalRegionScheduler` 适配） |
| `:plugins:bungee` | BungeeCord / Waterfall | Java 8 | 已实现（聊天/进退服/状态快照/代理广播/控制台命令回执 + `/kurobridge reload`） |
| `:plugins:velocity` | Velocity 3.x | Java 17 | 已实现（聊天/进退服/状态快照/Adventure 广播/控制台异步命令回执 + `/kurobridge reload`） |
| `:plugins:universal` | 上述全部插件端合包产物（`kuroadapter-pure-plugins-<version>.jar`） | 聚合 | 已就绪（含 `plugin.yml` / `bungee.yml` / `velocity-plugin.json` 及依赖重定位） |
