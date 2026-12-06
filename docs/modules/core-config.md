# 配置体系

配置文件为 **JSONC**：`plugins/KuroBridgePure/config.jsonc`（JSON 超集，支持行注释、块注释与行尾逗号，VS Code 原生识别；对齐主仓 ADR-040，解析机关为 Jackson `JsonReadFeature`，非自写剥离器）。插件数据目录名即插件名；无 YAML 配置。旧版 `config.json` 仅回退读取（JSONC 解析器天然兼容），不迁移不重命名；`config.jsonc` 优先，两者皆缺才生成。逻辑位于 `:core` 的 `com.kurobridge.pure.core.business` 包（纯 Java，零平台 API）：`PureConfig`（形状）、`ConfigLoader`（解析）、`ConfigBootstrap`（首启注释模板 + 路径解析 + token 门禁）、`ConfigBindingStore`（绑定存储）、`ConfigReloadReport`（热重载对比）。

## 文件形状与逐字段语义

| 字段 | 缺省（不写时） | 解析语义（`ConfigLoader`） | 热重载 |
| :--- | :--- | :--- | :--- |
| `channels` | 无（**必填**，可为空数组） | 字符串数组，元素非空，**去重保序** | 热更 |
| `token` | `""` | 字符串；缺省空串 = 不鉴权（解析层向后兼容，但启动受门禁拒绝） | 冷 |
| `admins` | `[]` | `{channel, users[], allowedCommands?, deniedCommands?}` 数组；channel 与 users 各自去重保序；channel 重复保留首个；命令规则支持前缀、通配 `*` 与 `regex:` | 热更 |
| `server.id` | `kurobridge-pure` | 非空字符串；`hello_ack` 与多服事件上报用，进程固定 | 冷 |
| `ws.host` | 全部接口 | 非空字符串 | 冷 |
| `ws.port` | 动态端口 | 1-65535 的**数学整数**（`25580.5` 非法、`25580.0` 合法） | 冷 |
| `ws.maxFrameSize` | `1048576`（1 MiB） | >= `1024` 的整数；单帧最大字节上限，超限帧以 close `1009` 拒绝 | 冷 |
| `ws.connectionLostTimeoutSeconds` | `60` | >= `0` 的整数（秒）；Java-WebSocket 库级 ping/pong 保活检测超时，`0` = 关闭 | 冷 |
| `ws.commandChunkThreshold` | `1500` | >= `0` 的整数（字符数）；命令输出超过此阈值自动分段回传，`0` = 关闭分段 | 冷 |
| `ws.tls` | `{enabled: false}` | 原生 `wss://` TLS 配置段；`enabled=true` 时须二选一配置 Keystore 模式（`keystorePath` + `keystorePassword`，可选 `keyPassword` / `keystoreType` 默认 `PKCS12`）或 PEM 模式（`certPath` + `keyPath`，X.509 证书链 + PKCS#8 无加密私钥）；相对路径基于插件数据目录解析 | 冷 |
| `forward` | 双向与全部事件开启、过滤空 | `{gameToPlatform?, platformToGame?, suppressLeaveOnKick?, events?, filter?: {keywords?, regexes?}}`；正则编译失败抛 `ConfigException` | 热更 |
| `status` | `intervalSeconds=60`, `liveQuery=true`, `tpsAlert.enabled=false` | 周期上报间隔（`0` = 关闭）、`query` 实时采集开关与可选 `tpsAlert`（`threshold` ∈ `(0, 20]`、`durationSeconds >= 1`、`cooldownSeconds >= 0`） | 热更 |
| `display` | `prefix=""`, `platformChatFormat="{prefix}<{sender}> {content}"`, `translateColorCodes=true` | 平台→游戏聊天格式模板（仅转换模板与前缀颜色码，不转换用户消息防注入） | 热更 |
| `commands` | 均为空列表 | `{publicAllowed?, denied?, groups?: [{name, channels?, users, allowedCommands?, deniedCommands?}]}` | 热更 |
| `whitelist` | `selfService=false`, `requireApproval=false`, `maxBindingsPerUser=1` | 白名单自助绑定/审批配置与 `usernameRegex` 校验规则 | 热更 |

- **JSONC 语法**：行注释 `//`、块注释 `/* */`、行尾逗号均合法；注释不参与解析，未闭合注释/非法 JSON 照常抛 `ConfigException`。
- **路径解析**（`ConfigBootstrap.resolveConfigFile`）：`config.jsonc` 优先；缺失且存在旧版 `config.json` 时回退读取；两者皆缺返回 `config.jsonc` 作为首启生成目标。
- `ws` 整段缺省 = 全部接口 + 动态端口 + 默认安全边界（1 MiB 帧上限 / 60s 库级心跳 / 1500 字符分段阈值 / 明文 `ws://`）；只配 `host` 不配 `port` 合法。
- 根、段上的多余字段一律剥离；任何形状/内容非法抛类型化 `ConfigException`（不静默吞），启动期收到即中止启用。
- 无 `runtime` / `embedded` 配置段（纯 Java 线无子进程/无嵌入）。

## 首启引导（`ConfigBootstrap`）

- **生成**（`ensureConfigFile`）：文件缺失时生成带注释的 JSONC 模板并落盘（父目录一并创建）。写入用 `CREATE_NEW` 语义防覆盖；并发竞争落败静默退回，照常走 `ConfigLoader` 加载。生成仅发生在启用期；运行期 reload 时文件缺失**不**重新生成。
- **随机 token**：16 字节 `SecureRandom` → 32 位小写 hex，拼入模板 `token` 字段，只落盘不回显。
- **token 门禁**（`requireToken`，WS 监听启动前）：token 为空（缺失或 `""`）→ `ConfigException` 指路并中止启动。

## 绑定存储（`ConfigBindingStore`）

`BindingStore` 接口（`boundChannels()` / `isBound()` / `addChangeListener()`）的配置驱动实现，SSOT = 服主配置的 `channels`：

- `channels` 为 volatile；监听器持于 `CopyOnWriteArrayList`。
- `replace(next)`：集合相同 = no-op 返回 false；变化则替换并在替换线程上同步通知全部监听（“变化才推”语义）——触发 `bindings_updated` 广播。

## 热重载对比（`ConfigReloadReport`）

`ConfigReloadReport.diff(previous, next)` 是 reload 回执的唯一事实来源（机械对比，纯函数）：

| 分组 | 字段 | 生效方式 |
| :--- | :--- | :--- |
| `hotApplied`（已热更） | `channels`（变化自动广播 `bindings_updated`）、`admins`、`forward`、`status`、`display`、`commands`、`whitelist` | 立即生效 |
| `restartPending`（待重启） | `token`、`ws.host`、`ws.port`、`ws.tls`、`ws.maxFrameSize`、`ws.connectionLostTimeoutSeconds`、`ws.commandChunkThreshold`、`server.id` | 进程固定，重启生效 |

`ws` 整段缺省按各字段默认值参与对比；回执只列有变化项。reload 命令的注册与执行流程见 [paper-commands.md](paper-commands.md)。
