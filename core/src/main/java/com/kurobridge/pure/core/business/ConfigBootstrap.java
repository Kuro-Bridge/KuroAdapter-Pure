// 首启配置生成（D1/D3/D7）+ token 必配门禁（D2）：纯文件/纯函数逻辑，Bukkit 壳保持薄
package com.kurobridge.pure.core.business;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.SecureRandom;

/**
 * 配置引导（纯逻辑，无 Bukkit API；生成件即文档）：
 *
 * <ul>
 *   <li>{@link #resolveConfigFile(Path)}：配置路径解析（ADR-040）——<b>config.jsonc 优先</b>；
 *       缺失但存在旧版 config.json 时回退读取（JSONC 解析器是 JSON 超集，不迁移不重命名）；
 *       两者皆缺返回 config.jsonc（供首启生成）。
 *   <li>{@link #ensureConfigFile(Path)}：文件缺失时生成带注释的 JSONC 模板落盘（D7 形状：channels []、
 *       token 32 位 hex 随机、admins []、server.id 默认、ws 127.0.0.1:25580）。注释文案对齐主仓
 *       {@code defaultConfigJsonc}（ADR-040）。写入用 CREATE_NEW 语义防覆盖（等价主仓 wx）：并发竞争
 *       落到既有文件时静默退回，随后照常走 ConfigLoader 加载（单一权威，不为生成件开第二解析路径）。
 *       生成仅发生在启用期；运行期 reload 的文件缺失不在此处补写（调用方直接 load 并报错）。
 *   <li>{@link #requireToken(PureConfig, Path)}：token 空（缺失或 ""）→ ConfigException 指路后
 *       由调用方中止启用（D2 安全默认，对主仓「WARN 不阻断」的有意偏差）。
 * </ul>
 */
public final class ConfigBootstrap {

    /** 配置文件（JSONC，ADR-040）：首启生成注释模板，注释即文档。 */
    public static final String CONFIG_FILE_NAME = "config.jsonc";

    /** 旧版配置文件：仅回退读取，不迁移不重命名。 */
    public static final String LEGACY_CONFIG_FILE_NAME = "config.json";

    /** 生成件的 ws.host（环回 = 安全默认，也是对端静态 url 的开箱即用值）。 */
    public static final String DEFAULT_WS_HOST = "127.0.0.1";

    /** 生成件的 ws.port（与 koishi-dev 部署值及 SMOKE 登记一致的 25580）。 */
    public static final int DEFAULT_WS_PORT = 25580;

    /** D3：随机 token = 16 字节 SecureRandom → 32 位 hex。 */
    private static final int TOKEN_BYTES = 16;

    /** JSONC 模板（逐行；token/server/ws 值经占位符注入，避免与常量双份字面量）。 */
    private static final String[] TEMPLATE_LINES = {
        "// KuroAdapter-Pure 配置文件（JSONC：支持行注释、块注释与行尾逗号；VS Code 原生识别 .jsonc）",
        "// 字段权威参考：docs/modules/core-config.md（与代码不一致时以代码为准）",
        "// 可热更字段：channels、admins、forward、status、display、commands 与 whitelist（/kurobridge reload），其余字段改后需重启。",
        "{",
        "    // 绑定频道列表（必填，可为空数组）：群聊消息只有命中表内频道才进游戏，",
        "    // 游戏事件按此表逐频道 fan-out。重复项只保留首个。",
        "    // 例：\"channels\": [\"123456789\", \"987654321\"]",
        "    \"channels\": [],",
        "",
        "    // WS 握手鉴权 token：首启已自动生成随机值，对端连入时必须携带同一令牌。",
        "    // 清空（\"\"）= 不鉴权，但本线启动门禁拒绝空 token（安全默认，对齐主仓 ADR-040）。改后需重启。",
        "    \"token\": \"${token}\",",
        "",
        "    // 群管理员映射（缺省 [] = 无人可经 command 执行管理员命令）：",
        "    // 频道命中且用户 ID 在 users 内才放行；可选 allowedCommands / deniedCommands 支持前缀、通配（*）与 regex:。",
        "    // 例：\"admins\": [{ \"channel\": \"123456789\", \"users\": [\"10001\"], \"deniedCommands\": [\"stop\", \"op\"] }]",
        "    \"admins\": [],",
        "",
        "    // 服务器标识：经 hello_ack.serverId 上报给对端，缺省 \"kurobridge-pure\"。",
        "    \"server\": {",
        "        \"id\": \"${serverId}\"",
        "    },",
        "",
        "    // WS 监听段：对端连入点。整段缺省 = 动态端口 + 全部接口；只配 host 不配 port 也合法。",
        "    // 端口建议避开 25565（MC）与 25575（RCON）；端口被占则启动失败退出。",
        "    // maxFrameSize：单帧最大字节上限（默认 1048576 = 1 MiB，最小 1024），防止超大帧内存冲击。",
        "    // connectionLostTimeoutSeconds：Java-WebSocket 库级 ping/pong 保活检测超时（秒，默认 60，0 = 关闭），与应用层 30s 空闲超时互补。",
        "    // commandChunkThreshold：长命令输出自动分段回传的字符阈值（默认 1500，0 = 关闭分段）。",
        "    // tls：可选原生 wss:// TLS 配置（支持 PKCS12/JKS keystorePath+keystorePassword，或 PKCS#8 PEM certPath+keyPath）。",
        "    \"ws\": {",
        "        \"host\": \"${wsHost}\",",
        "        \"port\": ${wsPort},",
        "        \"maxFrameSize\": 1048576,",
        "        \"connectionLostTimeoutSeconds\": 60,",
        "        \"commandChunkThreshold\": 1500,",
        "        \"tls\": {",
        "            \"enabled\": false",
        "            // Keystore 模式：\"keystorePath\": \"certs/server.p12\", \"keystorePassword\": \"changeit\", \"keystoreType\": \"PKCS12\"",
        "            // PEM 模式：\"certPath\": \"certs/fullchain.pem\", \"keyPath\": \"certs/privkey.pem\"",
        "        }",
        "    },",
        "",
        "    // 转发策略与内容过滤（运行期可热载）：支持双向独立开关、按事件类型过滤、踢出退服去重、关键词黑名单与正则过滤。",
        "    \"forward\": {",
        "        \"gameToPlatform\": true,",
        "        \"platformToGame\": true,",
        "        \"suppressLeaveOnKick\": true,",
        "        \"events\": {",
        "            \"chat\": true,",
        "            \"join\": true,",
        "            \"leave\": true,",
        "            \"death\": true,",
        "            \"advancement\": true,",
        "            \"kick\": true,",
        "            \"ban\": true,",
        "            \"broadcast\": true,",
        "            \"server_switch\": true,",
        "            \"status\": true,",
        "            \"server_start\": true,",
        "            \"server_stop\": true",
        "        },",
        "        \"filter\": {",
        "            \"keywords\": [],",
        "            \"regexes\": []",
        "        }",
        "    },",
        "",
        "    // 状态上报配置（运行期可热载）：intervalSeconds 为周期上报间隔（秒，0 = 关闭）；",
        "    // liveQuery 为 true 时 query status/players 优先实时采集最新状态；",
        "    // tpsAlert 为可选 TPS 异常告警（TPS 持续低于 threshold 达到 durationSeconds 后触发 broadcast 告警）。",
        "    \"status\": {",
        "        \"intervalSeconds\": ${statusIntervalSeconds},",
        "        \"liveQuery\": true,",
        "        \"tpsAlert\": {",
        "            \"enabled\": false,",
        "            \"threshold\": 15.0,",
        "            \"durationSeconds\": 30,",
        "            \"cooldownSeconds\": 300",
        "        }",
        "    },",
        "",
        "    // 平台→游戏消息展示格式（运行期可热载）：",
        "    // 支持占位符：{prefix}、{channel}、{sender}、{content}；",
        "    // translateColorCodes 为 true 时自动转换模板与前缀中的 & 颜色码及 &#RRGGBB 十六进制色（不转换用户内容防注入）。",
        "    \"display\": {",
        "        \"prefix\": \"\",",
        "        \"platformChatFormat\": \"{prefix}<{sender}> {content}\",",
        "        \"translateColorCodes\": true",
        "    },",
        "",
        "    // 细粒度命令权限（运行期可热载）：",
        "    // publicAllowed：普通群友（无需在 admins 内）在绑定频道可执行的只读/自助安全命令白名单（如 [\"list\"]）；",
        "    // denied：全局命令黑名单（优先于所有白名单）；groups：命名权限组（支持 channels/users/allowedCommands/deniedCommands）。",
        "    \"commands\": {",
        "        \"publicAllowed\": [],",
        "        \"denied\": [],",
        "        \"groups\": []",
        "    },",
        "",
        "    // 白名单自助与审批配置（运行期可热载，需 Bukkit/Paper 端白名单网关支持）：",
        "    // selfService 为 true 时普通群友可用 whitelist bind/unbind/me 自助绑定；",
        "    // requireApproval 为 true 时 bind 进入待审批队列，由管理员执行 whitelist approve/reject/pending 处理。",
        "    \"whitelist\": {",
        "        \"selfService\": false,",
        "        \"requireApproval\": false,",
        "        \"maxBindingsPerUser\": 1,",
        "        \"usernameRegex\": \"^[A-Za-z0-9_]{3,16}$\"",
        "    }",
        "}",
        "",
    };

    private ConfigBootstrap() {}

    /**
     * 解析配置路径（ADR-040）：config.jsonc 优先；缺失时回退旧版 config.json；两者皆缺返回
     * config.jsonc（首启生成目标）。启用期与 reload 共用同一解析，避免双权威。
     */
    public static Path resolveConfigFile(Path dataFolder) {
        Path jsonc = dataFolder.resolve(CONFIG_FILE_NAME);
        if (Files.exists(jsonc)) {
            return jsonc;
        }
        Path legacy = dataFolder.resolve(LEGACY_CONFIG_FILE_NAME);
        if (Files.exists(legacy)) {
            return legacy;
        }
        return jsonc;
    }

    /** 是否落在旧版 config.json 上（调用方据此提示改名以获得注释模板）。 */
    public static boolean isLegacyConfig(Path file) {
        Path name = file.getFileName();
        return name != null && LEGACY_CONFIG_FILE_NAME.equals(name.toString());
    }

    /**
     * 文件缺失则生成带注释的默认配置（父目录一并创建），返回是否新生成（false = 既有文件原样不动）。
     * 目录创建失败/生成 IO 失败抛 ConfigException 指路；文件已存在（含 CREATE_NEW 并发竞争）不动字节。
     */
    public static boolean ensureConfigFile(Path file) {
        if (Files.exists(file)) {
            return false; // 既有文件不动（含 reload 语义：运行期不重新生成）
        }
        Path parent = file.toAbsolutePath().getParent();
        try {
            if (parent != null) {
                Files.createDirectories(parent);
            }
        } catch (IOException directoryFailure) {
            throw new ConfigException(
                    String.format("配置目录创建失败：%s（%s）——请检查写权限（父路径被同名文件阻挡也会导致）", parent, directoryFailure),
                    directoryFailure);
        }
        try {
            writeNewOnly(file);
            return true;
        } catch (FileAlreadyExistsException raced) {
            return false; // CREATE_NEW 竞争失败 = 别处已生成/已存在，退回正常加载既有文件
        } catch (IOException ioFailure) {
            throw new ConfigException(String.format("配置文件生成失败：%s（%s）——请检查目录写权限，或手工创建该文件", file, ioFailure), ioFailure);
        }
    }

    /** 生成带注释的默认配置文本（JSONC；公开供测试断言形状与回环解析）。 */
    public static String defaultConfigJsonc() {
        StringBuilder text = new StringBuilder();
        for (String line : TEMPLATE_LINES) {
            text.append(line).append('\n');
        }
        return text.toString()
                .replace("${token}", randomToken())
                .replace("${serverId}", PureConfig.DEFAULT_SERVER_ID)
                .replace("${wsHost}", DEFAULT_WS_HOST)
                .replace("${wsPort}", Integer.toString(DEFAULT_WS_PORT))
                .replace(
                        "${statusIntervalSeconds}", Integer.toString(PureConfig.StatusConfig.DEFAULT_INTERVAL_SECONDS));
    }

    /**
     * token 必配门禁（D2，PureWsServer 构造之前调用）：token 空（缺失或 ""）→ ConfigException，
     * 文案指路文件路径 + 设非空令牌 + 对端须一致 + 本机调试可用任意非空串。
     */
    public static void requireToken(PureConfig config, Path file) {
        if (!config.token().isEmpty()) {
            return;
        }
        throw new ConfigException(String.format(
                "token 未配置（缺失或空串），拒绝启动 WS 监听：%s%n" + "指路：在 token 字段设置非空令牌；对端须配置同一令牌；仅本机调试可用任意非空串（如 dev）。", file));
    }

    /** CREATE_NEW 落盘（防覆盖）；原子性交给 CREATE_NEW 语义本身。 */
    private static void writeNewOnly(Path file) throws IOException {
        // 不用 Files.writeString（Java 11）：Java 8 基线（ADR-038 对齐主仓 universal）走字节写入
        Files.write(
                file,
                defaultConfigJsonc().getBytes(StandardCharsets.UTF_8),
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE);
    }

    /** 16 字节 SecureRandom → 32 位小写 hex（D3；只落盘不回显）。不用 HexFormat（Java 17）。 */
    private static String randomToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        new SecureRandom().nextBytes(bytes);
        StringBuilder hex = new StringBuilder(TOKEN_BYTES * 2);
        for (byte item : bytes) {
            hex.append(String.format("%02x", item));
        }
        return hex.toString();
    }
}
