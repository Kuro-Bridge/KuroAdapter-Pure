// 配置加载（Jackson，JSONC）：多余字段剥离、缺字段补缺省、非法值抛类型化 ConfigException
package com.kurobridge.pure.core.business;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.json.JsonReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 配置解析（纯函数）。行为对齐主仓 bridge/core/src/business/config.ts 的 parseConfig
 * （剔除 runtime/embedded 段）：channels/admins 各自去重保序；server.id 缺省兜底
 * {@link PureConfig#DEFAULT_SERVER_ID}；非法形状/内容抛 ConfigException。
 *
 * <p>JSONC（ADR-040 对齐）：允许行注释（{@code //}）、块注释（C 风格）与行尾逗号
 * （Jackson {@link JsonReadFeature} 机关，非自写剥离器）——生成模板以注释即文档。
 */
public final class ConfigLoader {

    private static final ObjectMapper MAPPER = JsonMapper.builder()
            // Jackson 的 ALLOW_JAVA_COMMENTS 映射 JsonParser.Feature.ALLOW_COMMENTS，同时覆盖
            // `//` 与 `/* */` 两种注释（2.22 无独立 ALLOW_C_STYLE_COMMENTS 常量）
            .enable(JsonReadFeature.ALLOW_JAVA_COMMENTS)
            .enable(JsonReadFeature.ALLOW_TRAILING_COMMA)
            .build();

    private static final String EXPECTED_SHAPE =
            "配置不合法（期望 { channels: string[], token?: string, admins?: {channel, users}[], "
                    + "ws?: { host?: string, port?: 1-65535 }, server?: { id?: 非空字符串 }, "
                    + "forward?: { gameToPlatform?: boolean, platformToGame?: boolean, events?: object, "
                    + "filter?: { keywords?: string[], regexes?: string[] } }, "
                    + "status?: { intervalSeconds?: >=0整数, liveQuery?: boolean } }）";

    private ConfigLoader() {}

    /** 从文件加载；文件读不出/解析失败抛 ConfigException。 */
    public static PureConfig load(Path file) {
        String json;
        try {
            // 不用 Files.readString（Java 11）：Java 8 基线（ADR-038 对齐主仓 universal）
            json = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            throw new ConfigException(String.format("配置文件读取失败：%s", file), unreadable);
        }
        return parse(json);
    }

    /** 解析 JSON 文本；非法 JSON 抛 ConfigException。 */
    public static PureConfig parse(String json) {
        JsonNode root;
        try {
            root = MAPPER.readTree(json);
        } catch (JsonProcessingException invalid) {
            throw new ConfigException(EXPECTED_SHAPE, invalid);
        }
        return parse(root);
    }

    /** 解析配置树（根必须为 object，null/数组/标量均拒绝）。 */
    public static PureConfig parse(JsonNode root) {
        if (root == null || !root.isObject()) {
            throw new ConfigException(EXPECTED_SHAPE);
        }
        List<String> channels = parseChannels(root.get("channels"));
        String token = parseToken(root.get("token"));
        List<PureConfig.AdminMapping> admins = parseAdmins(root.get("admins"));
        PureConfig.WsListen ws = parseWs(root.get("ws"));
        String serverId = parseServer(root.get("server"));
        PureConfig.ForwardConfig forward = parseForward(root.get("forward"));
        PureConfig.StatusConfig status = parseStatus(root.get("status"));
        PureConfig.DisplayConfig display = parseDisplay(root.get("display"));
        PureConfig.CommandPolicyConfig commands = parseCommands(root.get("commands"));
        PureConfig.WhitelistConfig whitelist = parseWhitelist(root.get("whitelist"));
        return new PureConfig(channels, token, admins, ws, serverId, forward, status, display, commands, whitelist);
    }

    private static List<String> parseChannels(JsonNode node) {
        if (node == null || !node.isArray()) {
            throw new ConfigException("channels 必须是字符串数组（必填，可空）");
        }
        List<String> channels = new ArrayList<>(node.size());
        for (JsonNode element : node) {
            if (!element.isTextual() || element.asText().isEmpty()) {
                throw new ConfigException("channels 的元素必须是非空字符串");
            }
            if (!channels.contains(element.asText())) {
                channels.add(element.asText()); // 去重保序
            }
        }
        return channels;
    }

    private static String parseToken(JsonNode node) {
        if (node == null || node.isNull()) {
            return ""; // 缺省 = 不鉴权（向后兼容）
        }
        if (!node.isTextual()) {
            throw new ConfigException("token 必须是字符串");
        }
        return node.asText();
    }

    private static List<PureConfig.AdminMapping> parseAdmins(JsonNode node) {
        if (node == null || node.isNull()) {
            return Collections.emptyList(); // 缺省 = 无人可经 command 执行命令
        }
        if (!node.isArray()) {
            throw new ConfigException("admins 必须是 {channel, users} 数组");
        }
        Map<String, PureConfig.AdminMapping> byChannel = new LinkedHashMap<>(); // channel 去重保序（保留首个）
        for (JsonNode element : node) {
            if (!element.isObject()) {
                throw new ConfigException("admins 的条目必须是 {channel, users}");
            }
            JsonNode channelNode = element.get("channel");
            if (channelNode == null
                    || !channelNode.isTextual()
                    || channelNode.asText().isEmpty()) {
                throw new ConfigException("admins[].channel 必须是非空字符串");
            }
            JsonNode usersNode = element.get("users");
            if (usersNode == null || !usersNode.isArray()) {
                throw new ConfigException("admins[].users 必须是字符串数组");
            }
            List<String> users = new ArrayList<>(usersNode.size());
            for (JsonNode user : usersNode) {
                if (!user.isTextual() || user.asText().isEmpty()) {
                    throw new ConfigException("admins[].users 的元素必须是非空字符串");
                }
                if (!users.contains(user.asText())) {
                    users.add(user.asText()); // users 去重保序
                }
            }
            List<String> allowedCommands =
                    parseCommandRules(element.get("allowedCommands"), "admins[].allowedCommands");
            List<String> deniedCommands = parseCommandRules(element.get("deniedCommands"), "admins[].deniedCommands");
            byChannel.putIfAbsent(
                    channelNode.asText(),
                    new PureConfig.AdminMapping(channelNode.asText(), users, allowedCommands, deniedCommands));
        }
        return Collections.unmodifiableList(new ArrayList<>(byChannel.values()));
    }

    private static PureConfig.WsListen parseWs(JsonNode node) {
        if (node == null || node.isNull()) {
            return null; // 整段缺省 = 动态端口 + 全部接口
        }
        if (!node.isObject()) {
            throw new ConfigException("ws 必须是 { host?: string, port?: 1-65535 }");
        }
        String host = null;
        JsonNode hostNode = node.get("host");
        if (hostNode != null && !hostNode.isNull()) {
            if (!hostNode.isTextual() || hostNode.asText().isEmpty()) {
                throw new ConfigException("ws.host 必须是非空字符串");
            }
            host = hostNode.asText();
        }
        Integer port = null;
        JsonNode portNode = node.get("port");
        if (portNode != null && !portNode.isNull()) {
            // Jackson canConvertToLong 对浮点恒真，数学整性须自判（25580.5 非法、25580.0 合法）
            boolean integral = portNode.isIntegralNumber()
                    || portNode.isFloatingPointNumber()
                            && !Double.isInfinite(portNode.doubleValue())
                            && portNode.doubleValue() == Math.rint(portNode.doubleValue());
            if (!portNode.isNumber() || !integral) {
                throw new ConfigException("ws.port 必须是 1-65535 的整数");
            }
            long value = portNode.longValue();
            if (value < 1 || value > 65535) {
                throw new ConfigException("ws.port 必须是 1-65535 的整数");
            }
            port = (int) value;
        }
        int maxFrameSize = parseOptionalNonNegativeInt(
                node.get("maxFrameSize"),
                "ws.maxFrameSize",
                PureConfig.WsListen.DEFAULT_MAX_FRAME_SIZE,
                PureConfig.WsListen.MIN_MAX_FRAME_SIZE);
        int connectionLostTimeoutSeconds = parseOptionalNonNegativeInt(
                node.get("connectionLostTimeoutSeconds"),
                "ws.connectionLostTimeoutSeconds",
                PureConfig.WsListen.DEFAULT_CONNECTION_LOST_TIMEOUT_SECONDS,
                0);
        int commandChunkThreshold = parseOptionalNonNegativeInt(
                node.get("commandChunkThreshold"),
                "ws.commandChunkThreshold",
                PureConfig.WsListen.DEFAULT_COMMAND_CHUNK_THRESHOLD,
                0);
        PureConfig.WsTlsConfig tls = parseWsTls(node.get("tls"));
        return new PureConfig.WsListen(
                host, port, tls, maxFrameSize, connectionLostTimeoutSeconds, commandChunkThreshold);
    }

    private static PureConfig.WsTlsConfig parseWsTls(JsonNode node) {
        if (node == null || node.isNull()) {
            return PureConfig.WsTlsConfig.defaults();
        }
        if (!node.isObject()) {
            throw new ConfigException("ws.tls 必须是对象");
        }
        boolean enabled = parseOptionalBoolean(node.get("enabled"), "ws.tls.enabled", false);
        String keystorePath = parseOptionalNonEmptyString(node.get("keystorePath"), "ws.tls.keystorePath");
        String keystorePassword = parseOptionalString(node.get("keystorePassword"), "ws.tls.keystorePassword");
        String keyPassword = parseOptionalString(node.get("keyPassword"), "ws.tls.keyPassword");
        String keystoreType = parseOptionalNonEmptyString(node.get("keystoreType"), "ws.tls.keystoreType");
        String certPath = parseOptionalNonEmptyString(node.get("certPath"), "ws.tls.certPath");
        String keyPath = parseOptionalNonEmptyString(node.get("keyPath"), "ws.tls.keyPath");

        if (enabled) {
            boolean hasKeystore = keystorePath != null;
            boolean hasPem = certPath != null || keyPath != null;
            if (hasKeystore && hasPem) {
                throw new ConfigException("ws.tls 不能同时配置 keystorePath 与 certPath/keyPath，请二选一");
            }
            if (hasKeystore) {
                if (keystorePassword == null) {
                    throw new ConfigException("ws.tls.enabled=true 且使用 keystore 模式时，必须提供 ws.tls.keystorePassword");
                }
            } else if (hasPem) {
                if (certPath == null || keyPath == null) {
                    throw new ConfigException(
                            "ws.tls.enabled=true 且使用 PEM 模式时，必须同时提供 ws.tls.certPath 与 ws.tls.keyPath");
                }
            } else {
                throw new ConfigException(
                        "ws.tls.enabled=true 时必须配置 keystorePath+keystorePassword，或配置 certPath+keyPath");
            }
        }
        return new PureConfig.WsTlsConfig(
                enabled, keystorePath, keystorePassword, keyPassword, keystoreType, certPath, keyPath);
    }

    private static String parseOptionalNonEmptyString(JsonNode node, String field) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isTextual() || node.asText().isEmpty()) {
            throw new ConfigException(field + " 必须是非空字符串");
        }
        return node.asText();
    }

    private static String parseOptionalString(JsonNode node, String field) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isTextual()) {
            throw new ConfigException(field + " 必须是字符串");
        }
        return node.asText();
    }

    /**
     * server 段（可选根字段，对齐主仓 ADR-034 字段形状）：缺省/段内无 id → {@link PureConfig#DEFAULT_SERVER_ID}；
     * 段非对象 / id 非字符串 / id 空串 → 抛 ConfigException（id 进程固定，改后须重启）。
     */
    private static String parseServer(JsonNode node) {
        if (node == null || node.isNull()) {
            return PureConfig.DEFAULT_SERVER_ID;
        }
        if (!node.isObject()) {
            throw new ConfigException("server 必须是 { id?: 非空字符串 }");
        }
        JsonNode idNode = node.get("id");
        if (idNode == null || idNode.isNull()) {
            return PureConfig.DEFAULT_SERVER_ID;
        }
        if (!idNode.isTextual() || idNode.asText().isEmpty()) {
            throw new ConfigException("server.id 必须是非空字符串");
        }
        return idNode.asText();
    }

    private static PureConfig.ForwardConfig parseForward(JsonNode node) {
        if (node == null || node.isNull()) {
            return PureConfig.ForwardConfig.defaults();
        }
        if (!node.isObject()) {
            throw new ConfigException("forward 必须是对象");
        }
        boolean gameToPlatform = parseOptionalBoolean(node.get("gameToPlatform"), "forward.gameToPlatform", true);
        boolean platformToGame = parseOptionalBoolean(node.get("platformToGame"), "forward.platformToGame", true);
        boolean suppressLeaveOnKick =
                parseOptionalBoolean(node.get("suppressLeaveOnKick"), "forward.suppressLeaveOnKick", true);
        Map<String, Boolean> events = parseForwardEvents(node.get("events"));
        List<String> keywords = Collections.emptyList();
        List<String> regexes = Collections.emptyList();
        JsonNode filterNode = node.get("filter");
        if (filterNode != null && !filterNode.isNull()) {
            if (!filterNode.isObject()) {
                throw new ConfigException("forward.filter 必须是对象");
            }
            keywords = parseOptionalNonEmptyStringArray(filterNode.get("keywords"), "forward.filter.keywords");
            regexes = parseOptionalNonEmptyStringArray(filterNode.get("regexes"), "forward.filter.regexes");
            for (String regex : regexes) {
                try {
                    Pattern.compile(regex);
                } catch (PatternSyntaxException invalid) {
                    throw new ConfigException("forward.filter.regexes 包含非法正则表达式：" + regex, invalid);
                }
            }
        }
        return new PureConfig.ForwardConfig(
                gameToPlatform, platformToGame, events, keywords, regexes, suppressLeaveOnKick);
    }

    private static Map<String, Boolean> parseForwardEvents(JsonNode node) {
        if (node == null || node.isNull()) {
            return Collections.emptyMap();
        }
        if (!node.isObject()) {
            throw new ConfigException("forward.events 必须是对象");
        }
        Map<String, Boolean> events = new LinkedHashMap<>();
        for (String eventName : PureConfig.ForwardConfig.SUPPORTED_EVENTS) {
            JsonNode flagNode = node.get(eventName);
            if (flagNode != null && !flagNode.isNull()) {
                if (!flagNode.isBoolean()) {
                    throw new ConfigException("forward.events." + eventName + " 必须是布尔值");
                }
                events.put(eventName, flagNode.asBoolean());
            }
        }
        return events;
    }

    private static PureConfig.StatusConfig parseStatus(JsonNode node) {
        if (node == null || node.isNull()) {
            return PureConfig.StatusConfig.defaults();
        }
        if (!node.isObject()) {
            throw new ConfigException("status 必须是对象");
        }
        int intervalSeconds = PureConfig.StatusConfig.DEFAULT_INTERVAL_SECONDS;
        JsonNode intervalNode = node.get("intervalSeconds");
        if (intervalNode != null && !intervalNode.isNull()) {
            boolean integral = intervalNode.isIntegralNumber()
                    || intervalNode.isFloatingPointNumber()
                            && !Double.isInfinite(intervalNode.doubleValue())
                            && intervalNode.doubleValue() == Math.rint(intervalNode.doubleValue());
            if (!intervalNode.isNumber()
                    || !integral
                    || intervalNode.longValue() < 0
                    || intervalNode.longValue() > Integer.MAX_VALUE) {
                throw new ConfigException("status.intervalSeconds 必须是 >=0 的整数");
            }
            intervalSeconds = (int) intervalNode.longValue();
        }
        boolean liveQuery = parseOptionalBoolean(node.get("liveQuery"), "status.liveQuery", true);
        PureConfig.TpsAlertConfig tpsAlert = parseTpsAlert(node.get("tpsAlert"));
        return new PureConfig.StatusConfig(intervalSeconds, liveQuery, tpsAlert);
    }

    private static PureConfig.TpsAlertConfig parseTpsAlert(JsonNode node) {
        if (node == null || node.isNull()) {
            return PureConfig.TpsAlertConfig.defaults();
        }
        if (!node.isObject()) {
            throw new ConfigException("status.tpsAlert 必须是对象");
        }
        boolean enabled = parseOptionalBoolean(node.get("enabled"), "status.tpsAlert.enabled", false);
        double threshold = PureConfig.TpsAlertConfig.DEFAULT_THRESHOLD;
        JsonNode thresholdNode = node.get("threshold");
        if (thresholdNode != null && !thresholdNode.isNull()) {
            if (!thresholdNode.isNumber()
                    || Double.isNaN(thresholdNode.doubleValue())
                    || Double.isInfinite(thresholdNode.doubleValue())
                    || thresholdNode.doubleValue() <= 0.0
                    || thresholdNode.doubleValue() > 20.0) {
                throw new ConfigException("status.tpsAlert.threshold 必须是 (0, 20] 区间内的数值");
            }
            threshold = thresholdNode.doubleValue();
        }
        int durationSeconds = parseOptionalNonNegativeInt(
                node.get("durationSeconds"),
                "status.tpsAlert.durationSeconds",
                PureConfig.TpsAlertConfig.DEFAULT_DURATION_SECONDS,
                1);
        int cooldownSeconds = parseOptionalNonNegativeInt(
                node.get("cooldownSeconds"),
                "status.tpsAlert.cooldownSeconds",
                PureConfig.TpsAlertConfig.DEFAULT_COOLDOWN_SECONDS,
                0);
        return new PureConfig.TpsAlertConfig(enabled, threshold, durationSeconds, cooldownSeconds);
    }

    private static int parseOptionalNonNegativeInt(JsonNode node, String field, int defaultValue, int minValue) {
        if (node == null || node.isNull()) {
            return defaultValue;
        }
        boolean integral = node.isIntegralNumber()
                || node.isFloatingPointNumber()
                        && !Double.isInfinite(node.doubleValue())
                        && node.doubleValue() == Math.rint(node.doubleValue());
        if (!node.isNumber() || !integral || node.longValue() < minValue || node.longValue() > Integer.MAX_VALUE) {
            throw new ConfigException(field + " 必须是 >=" + minValue + " 的整数");
        }
        return (int) node.longValue();
    }

    private static PureConfig.DisplayConfig parseDisplay(JsonNode node) {
        if (node == null || node.isNull()) {
            return PureConfig.DisplayConfig.defaults();
        }
        if (!node.isObject()) {
            throw new ConfigException("display 必须是对象");
        }
        String prefix = PureConfig.DisplayConfig.DEFAULT_PREFIX;
        JsonNode prefixNode = node.get("prefix");
        if (prefixNode != null && !prefixNode.isNull()) {
            if (!prefixNode.isTextual()) {
                throw new ConfigException("display.prefix 必须是字符串");
            }
            prefix = prefixNode.asText();
        }
        String platformChatFormat = PureConfig.DisplayConfig.DEFAULT_PLATFORM_CHAT_FORMAT;
        JsonNode formatNode = node.get("platformChatFormat");
        if (formatNode != null && !formatNode.isNull()) {
            if (!formatNode.isTextual() || formatNode.asText().isEmpty()) {
                throw new ConfigException("display.platformChatFormat 必须是非空字符串");
            }
            platformChatFormat = formatNode.asText();
        }
        boolean translateColorCodes =
                parseOptionalBoolean(node.get("translateColorCodes"), "display.translateColorCodes", true);
        return new PureConfig.DisplayConfig(prefix, platformChatFormat, translateColorCodes);
    }

    private static PureConfig.CommandPolicyConfig parseCommands(JsonNode node) {
        if (node == null || node.isNull()) {
            return PureConfig.CommandPolicyConfig.defaults();
        }
        if (!node.isObject()) {
            throw new ConfigException("commands 必须是对象");
        }
        List<String> publicAllowed = parseCommandRules(node.get("publicAllowed"), "commands.publicAllowed");
        List<String> denied = parseCommandRules(node.get("denied"), "commands.denied");
        List<PureConfig.CommandGroup> groups = parseCommandGroups(node.get("groups"));
        return new PureConfig.CommandPolicyConfig(publicAllowed, denied, groups);
    }

    private static List<PureConfig.CommandGroup> parseCommandGroups(JsonNode node) {
        if (node == null || node.isNull()) {
            return Collections.emptyList();
        }
        if (!node.isArray()) {
            throw new ConfigException("commands.groups 必须是权限组对象数组");
        }
        List<PureConfig.CommandGroup> groups = new ArrayList<>(node.size());
        for (JsonNode element : node) {
            if (!element.isObject()) {
                throw new ConfigException("commands.groups 的条目必须是对象");
            }
            JsonNode nameNode = element.get("name");
            if (nameNode == null || !nameNode.isTextual() || nameNode.asText().isEmpty()) {
                throw new ConfigException("commands.groups[].name 必须是非空字符串");
            }
            List<String> channels =
                    parseOptionalNonEmptyStringArray(element.get("channels"), "commands.groups[].channels");
            JsonNode usersNode = element.get("users");
            if (usersNode == null || !usersNode.isArray()) {
                throw new ConfigException("commands.groups[].users 必须是字符串数组");
            }
            List<String> users = parseOptionalNonEmptyStringArray(usersNode, "commands.groups[].users");
            List<String> allowedCommands =
                    parseCommandRules(element.get("allowedCommands"), "commands.groups[].allowedCommands");
            List<String> deniedCommands =
                    parseCommandRules(element.get("deniedCommands"), "commands.groups[].deniedCommands");
            groups.add(
                    new PureConfig.CommandGroup(nameNode.asText(), channels, users, allowedCommands, deniedCommands));
        }
        return groups;
    }

    private static List<String> parseCommandRules(JsonNode node, String field) {
        List<String> rules = parseOptionalNonEmptyStringArray(node, field);
        for (String rule : rules) {
            if (rule.startsWith("regex:")) {
                String expr = rule.substring("regex:".length());
                if (expr.isEmpty()) {
                    throw new ConfigException(field + " 包含空的正则表达式规则：" + rule);
                }
                try {
                    Pattern.compile(expr);
                } catch (PatternSyntaxException invalid) {
                    throw new ConfigException(field + " 包含非法正则表达式：" + rule, invalid);
                }
            }
        }
        return rules;
    }

    private static PureConfig.WhitelistConfig parseWhitelist(JsonNode node) {
        if (node == null || node.isNull()) {
            return PureConfig.WhitelistConfig.defaults();
        }
        if (!node.isObject()) {
            throw new ConfigException("whitelist 必须是对象");
        }
        boolean selfService = parseOptionalBoolean(node.get("selfService"), "whitelist.selfService", false);
        boolean requireApproval = parseOptionalBoolean(node.get("requireApproval"), "whitelist.requireApproval", false);
        int maxBindingsPerUser = PureConfig.WhitelistConfig.DEFAULT_MAX_BINDINGS_PER_USER;
        JsonNode maxNode = node.get("maxBindingsPerUser");
        if (maxNode != null && !maxNode.isNull()) {
            boolean integral = maxNode.isIntegralNumber()
                    || maxNode.isFloatingPointNumber()
                            && !Double.isInfinite(maxNode.doubleValue())
                            && maxNode.doubleValue() == Math.rint(maxNode.doubleValue());
            if (!maxNode.isNumber()
                    || !integral
                    || maxNode.longValue() < 0
                    || maxNode.longValue() > Integer.MAX_VALUE) {
                throw new ConfigException("whitelist.maxBindingsPerUser 必须是 >=0 的整数");
            }
            maxBindingsPerUser = (int) maxNode.longValue();
        }
        String usernameRegex = PureConfig.WhitelistConfig.DEFAULT_USERNAME_REGEX;
        JsonNode regexNode = node.get("usernameRegex");
        if (regexNode != null && !regexNode.isNull()) {
            if (!regexNode.isTextual() || regexNode.asText().isEmpty()) {
                throw new ConfigException("whitelist.usernameRegex 必须是非空字符串");
            }
            try {
                Pattern.compile(regexNode.asText());
            } catch (PatternSyntaxException invalid) {
                throw new ConfigException("whitelist.usernameRegex 不是合法正则表达式：" + regexNode.asText(), invalid);
            }
            usernameRegex = regexNode.asText();
        }
        return new PureConfig.WhitelistConfig(selfService, requireApproval, maxBindingsPerUser, usernameRegex);
    }

    private static boolean parseOptionalBoolean(JsonNode node, String field, boolean defaultValue) {
        if (node == null || node.isNull()) {
            return defaultValue;
        }
        if (!node.isBoolean()) {
            throw new ConfigException(field + " 必须是布尔值");
        }
        return node.asBoolean();
    }

    private static List<String> parseOptionalNonEmptyStringArray(JsonNode node, String field) {
        if (node == null || node.isNull()) {
            return Collections.emptyList();
        }
        if (!node.isArray()) {
            throw new ConfigException(field + " 必须是字符串数组");
        }
        List<String> values = new ArrayList<>(node.size());
        for (JsonNode element : node) {
            if (!element.isTextual() || element.asText().isEmpty()) {
                throw new ConfigException(field + " 的元素必须是非空字符串");
            }
            if (!values.contains(element.asText())) {
                values.add(element.asText());
            }
        }
        return values;
    }
}
