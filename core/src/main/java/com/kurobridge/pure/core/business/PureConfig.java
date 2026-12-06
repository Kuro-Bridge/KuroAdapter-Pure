// 配置形状：对齐主仓 docs/config-schema.md 但去掉 runtime 与 embedded 段（纯 Java 线无子进程/无嵌入）
package com.kurobridge.pure.core.business;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 配置模型：channels（必填可空，去重保序）、token（缺省 "" = 不鉴权）、admins（缺省 []，
 * channel 与 users 各自去重保序，支持可选 allowedCommands/deniedCommands）、ws（整段缺省 = null，
 * 即动态端口 + 全部接口）、serverId（server.id 缺省 {@link #DEFAULT_SERVER_ID}，进程固定，改后须重启）、
 * forward（转发策略与内容过滤，可热更）、status（周期上报间隔与实时查询开关，可热更）、
 * display（平台→游戏消息展示格式，可热更）、commands（细粒度命令权限与普通群友白名单，可热更）、
 * whitelist（白名单自助/审批配置，可热更）。
 */
public final class PureConfig {

    /** server.id 缺省值（与主仓 ADR-034 字段形状对齐，默认值保留 Pure 运行时辨识度）。 */
    public static final String DEFAULT_SERVER_ID = "kurobridge-pure";

    private final List<String> channels;
    private final String token;
    private final List<AdminMapping> admins;
    private final WsListen ws;
    private final String serverId;
    private final ForwardConfig forward;
    private final StatusConfig status;
    private final DisplayConfig display;
    private final CommandPolicyConfig commands;
    private final WhitelistConfig whitelist;

    public PureConfig(List<String> channels, String token, List<AdminMapping> admins, WsListen ws, String serverId) {
        this(
                channels,
                token,
                admins,
                ws,
                serverId,
                ForwardConfig.defaults(),
                StatusConfig.defaults(),
                DisplayConfig.defaults(),
                CommandPolicyConfig.defaults(),
                WhitelistConfig.defaults());
    }

    public PureConfig(
            List<String> channels,
            String token,
            List<AdminMapping> admins,
            WsListen ws,
            String serverId,
            ForwardConfig forward,
            StatusConfig status) {
        this(
                channels,
                token,
                admins,
                ws,
                serverId,
                forward,
                status,
                DisplayConfig.defaults(),
                CommandPolicyConfig.defaults(),
                WhitelistConfig.defaults());
    }

    public PureConfig(
            List<String> channels,
            String token,
            List<AdminMapping> admins,
            WsListen ws,
            String serverId,
            ForwardConfig forward,
            StatusConfig status,
            DisplayConfig display,
            CommandPolicyConfig commands,
            WhitelistConfig whitelist) {
        this.channels = Collections.unmodifiableList(new ArrayList<>(channels));
        this.token = token;
        this.admins = Collections.unmodifiableList(new ArrayList<>(admins));
        this.ws = ws;
        this.serverId = serverId == null ? DEFAULT_SERVER_ID : serverId; // 空串由 ConfigLoader 解析期拒绝，此处只兜 null
        this.forward = forward == null ? ForwardConfig.defaults() : forward;
        this.status = status == null ? StatusConfig.defaults() : status;
        this.display = display == null ? DisplayConfig.defaults() : display;
        this.commands = commands == null ? CommandPolicyConfig.defaults() : commands;
        this.whitelist = whitelist == null ? WhitelistConfig.defaults() : whitelist;
    }

    /** 解析层缺省：无绑定、不鉴权、无管理员、无 ws 段、serverId 默认、转发全开、status/display/commands/whitelist 默认。 */
    public static PureConfig defaults() {
        return new PureConfig(
                Collections.emptyList(),
                "",
                Collections.emptyList(),
                null,
                DEFAULT_SERVER_ID,
                ForwardConfig.defaults(),
                StatusConfig.defaults(),
                DisplayConfig.defaults(),
                CommandPolicyConfig.defaults(),
                WhitelistConfig.defaults());
    }

    public List<String> channels() {
        return channels;
    }

    public String token() {
        return token;
    }

    public List<AdminMapping> admins() {
        return admins;
    }

    public WsListen ws() {
        return ws;
    }

    public String serverId() {
        return serverId;
    }

    public ForwardConfig forward() {
        return forward;
    }

    public StatusConfig status() {
        return status;
    }

    public DisplayConfig display() {
        return display;
    }

    public CommandPolicyConfig commands() {
        return commands;
    }

    public WhitelistConfig whitelist() {
        return whitelist;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof PureConfig)) {
            return false;
        }
        PureConfig other = (PureConfig) obj;
        return Objects.equals(channels, other.channels)
                && Objects.equals(token, other.token)
                && Objects.equals(admins, other.admins)
                && Objects.equals(ws, other.ws)
                && Objects.equals(serverId, other.serverId)
                && Objects.equals(forward, other.forward)
                && Objects.equals(status, other.status)
                && Objects.equals(display, other.display)
                && Objects.equals(commands, other.commands)
                && Objects.equals(whitelist, other.whitelist);
    }

    @Override
    public int hashCode() {
        return Objects.hash(channels, token, admins, ws, serverId, forward, status, display, commands, whitelist);
    }

    @Override
    public String toString() {
        return "PureConfig[channels=" + channels + ", token=" + token + ", admins=" + admins + ", ws=" + ws
                + ", serverId=" + serverId + ", forward=" + forward + ", status=" + status + ", display=" + display
                + ", commands=" + commands + ", whitelist=" + whitelist + "]";
    }

    /** 群管理员映射：channel 命中且 userId 在 users 内 → 按 allowedCommands/deniedCommands 放行。 */
    public static final class AdminMapping {

        private final String channel;
        private final List<String> users;
        private final List<String> allowedCommands;
        private final List<String> deniedCommands;

        public AdminMapping(String channel, List<String> users) {
            this(channel, users, Collections.emptyList(), Collections.emptyList());
        }

        public AdminMapping(
                String channel, List<String> users, List<String> allowedCommands, List<String> deniedCommands) {
            this.channel = channel;
            this.users = users == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(users));
            this.allowedCommands = allowedCommands == null
                    ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(allowedCommands));
            this.deniedCommands = deniedCommands == null
                    ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(deniedCommands));
        }

        public String channel() {
            return channel;
        }

        public List<String> users() {
            return users;
        }

        public List<String> allowedCommands() {
            return allowedCommands;
        }

        public List<String> deniedCommands() {
            return deniedCommands;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof AdminMapping)) {
                return false;
            }
            AdminMapping other = (AdminMapping) obj;
            return Objects.equals(channel, other.channel)
                    && Objects.equals(users, other.users)
                    && Objects.equals(allowedCommands, other.allowedCommands)
                    && Objects.equals(deniedCommands, other.deniedCommands);
        }

        @Override
        public int hashCode() {
            return Objects.hash(channel, users, allowedCommands, deniedCommands);
        }

        @Override
        public String toString() {
            return "AdminMapping[channel=" + channel + ", users=" + users + ", allowedCommands=" + allowedCommands
                    + ", deniedCommands=" + deniedCommands + "]";
        }
    }

    /**
     * WS TLS 配置段（可选，缺省 disabled）：
     *
     * <ul>
     *   <li>Keystore 模式：{@code keystorePath} + {@code keystorePassword}（可选 {@code keyPassword} / {@code keystoreType}，默认 PKCS12）；
     *   <li>PEM 模式：{@code certPath}（X.509 PEM 证书链）+ {@code keyPath}（PKCS#8 PEM 私钥）。
     * </ul>
     */
    public static final class WsTlsConfig {

        public static final String DEFAULT_KEYSTORE_TYPE = "PKCS12";

        private final boolean enabled;
        private final String keystorePath;
        private final String keystorePassword;
        private final String keyPassword;
        private final String keystoreType;
        private final String certPath;
        private final String keyPath;

        public WsTlsConfig(
                boolean enabled,
                String keystorePath,
                String keystorePassword,
                String keyPassword,
                String keystoreType,
                String certPath,
                String keyPath) {
            this.enabled = enabled;
            this.keystorePath = keystorePath;
            this.keystorePassword = keystorePassword;
            this.keyPassword = keyPassword;
            this.keystoreType = keystoreType == null || keystoreType.isEmpty() ? DEFAULT_KEYSTORE_TYPE : keystoreType;
            this.certPath = certPath;
            this.keyPath = keyPath;
        }

        public static WsTlsConfig defaults() {
            return new WsTlsConfig(false, null, null, null, DEFAULT_KEYSTORE_TYPE, null, null);
        }

        public static WsTlsConfig keystore(
                String keystorePath, String keystorePassword, String keyPassword, String keystoreType) {
            return new WsTlsConfig(true, keystorePath, keystorePassword, keyPassword, keystoreType, null, null);
        }

        public static WsTlsConfig pem(String certPath, String keyPath) {
            return new WsTlsConfig(true, null, null, null, DEFAULT_KEYSTORE_TYPE, certPath, keyPath);
        }

        public boolean enabled() {
            return enabled;
        }

        public String keystorePath() {
            return keystorePath;
        }

        public String keystorePassword() {
            return keystorePassword;
        }

        public String keyPassword() {
            return keyPassword;
        }

        public String keystoreType() {
            return keystoreType;
        }

        public String certPath() {
            return certPath;
        }

        public String keyPath() {
            return keyPath;
        }

        public boolean isPemMode() {
            return certPath != null && !certPath.isEmpty();
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof WsTlsConfig)) {
                return false;
            }
            WsTlsConfig other = (WsTlsConfig) obj;
            return enabled == other.enabled
                    && Objects.equals(keystorePath, other.keystorePath)
                    && Objects.equals(keystorePassword, other.keystorePassword)
                    && Objects.equals(keyPassword, other.keyPassword)
                    && Objects.equals(keystoreType, other.keystoreType)
                    && Objects.equals(certPath, other.certPath)
                    && Objects.equals(keyPath, other.keyPath);
        }

        @Override
        public int hashCode() {
            return Objects.hash(enabled, keystorePath, keystorePassword, keyPassword, keystoreType, certPath, keyPath);
        }

        @Override
        public String toString() {
            return "WsTlsConfig[enabled=" + enabled + ", keystorePath=" + keystorePath + ", keystoreType="
                    + keystoreType + ", certPath=" + certPath + ", keyPath=" + keyPath + "]";
        }
    }

    /**
     * WS 监听段：host null = 全部接口；port null = 动态端口（只配 host 合法）；
     * tls 默认关闭（明文 ws://）；maxFrameSize 默认 1 MiB；connectionLostTimeoutSeconds 默认 60s（0 = 关闭库级 ping/pong）；
     * commandChunkThreshold 默认 1500 字符（0 = 关闭分段回传）。
     */
    public static final class WsListen {

        /** 默认最大帧大小（1 MiB），防止超大帧内存冲击。 */
        public static final int DEFAULT_MAX_FRAME_SIZE = 1024 * 1024;

        /** 允许配置的最小帧上限（1 KiB），防止误配导致正常握手帧无法通过。 */
        public static final int MIN_MAX_FRAME_SIZE = 1024;

        /** 默认库级 ping/pong 保活检测超时（秒；0 = 关闭，与应用层 30s 空闲超时互补）。 */
        public static final int DEFAULT_CONNECTION_LOST_TIMEOUT_SECONDS = 60;

        /** 默认长命令输出自动分段字符阈值（0 = 关闭分段，单帧直发）。 */
        public static final int DEFAULT_COMMAND_CHUNK_THRESHOLD = 1500;

        private final String host;
        private final Integer port;
        private final WsTlsConfig tls;
        private final int maxFrameSize;
        private final int connectionLostTimeoutSeconds;
        private final int commandChunkThreshold;

        public WsListen(String host, Integer port) {
            this(
                    host,
                    port,
                    WsTlsConfig.defaults(),
                    DEFAULT_MAX_FRAME_SIZE,
                    DEFAULT_CONNECTION_LOST_TIMEOUT_SECONDS,
                    DEFAULT_COMMAND_CHUNK_THRESHOLD);
        }

        public WsListen(
                String host,
                Integer port,
                WsTlsConfig tls,
                int maxFrameSize,
                int connectionLostTimeoutSeconds,
                int commandChunkThreshold) {
            this.host = host;
            this.port = port;
            this.tls = tls == null ? WsTlsConfig.defaults() : tls;
            this.maxFrameSize = maxFrameSize;
            this.connectionLostTimeoutSeconds = connectionLostTimeoutSeconds;
            this.commandChunkThreshold = commandChunkThreshold;
        }

        public static WsListen defaults() {
            return new WsListen(null, null);
        }

        public String host() {
            return host;
        }

        public Integer port() {
            return port;
        }

        public WsTlsConfig tls() {
            return tls;
        }

        public int maxFrameSize() {
            return maxFrameSize;
        }

        public int connectionLostTimeoutSeconds() {
            return connectionLostTimeoutSeconds;
        }

        public int commandChunkThreshold() {
            return commandChunkThreshold;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof WsListen)) {
                return false;
            }
            WsListen other = (WsListen) obj;
            return maxFrameSize == other.maxFrameSize
                    && connectionLostTimeoutSeconds == other.connectionLostTimeoutSeconds
                    && commandChunkThreshold == other.commandChunkThreshold
                    && Objects.equals(host, other.host)
                    && Objects.equals(port, other.port)
                    && Objects.equals(tls, other.tls);
        }

        @Override
        public int hashCode() {
            return Objects.hash(host, port, tls, maxFrameSize, connectionLostTimeoutSeconds, commandChunkThreshold);
        }

        @Override
        public String toString() {
            return "WsListen[host=" + host + ", port=" + port + ", tls=" + tls + ", maxFrameSize=" + maxFrameSize
                    + ", connectionLostTimeoutSeconds=" + connectionLostTimeoutSeconds + ", commandChunkThreshold="
                    + commandChunkThreshold + "]";
        }
    }

    /** 转发策略配置：双向独立开关 + 事件类型开关 + 踢出/封禁退服去重 + 内容过滤（关键词黑名单 & 正则）。可热更。 */
    public static final class ForwardConfig {

        public static final List<String> SUPPORTED_EVENTS = Collections.unmodifiableList(Arrays.asList(
                "chat",
                "join",
                "leave",
                "death",
                "advancement",
                "kick",
                "ban",
                "broadcast",
                "server_switch",
                "status",
                "server_start",
                "server_stop"));

        private final boolean gameToPlatform;
        private final boolean platformToGame;
        private final Map<String, Boolean> events;
        private final List<String> keywords;
        private final List<String> regexes;
        private final boolean suppressLeaveOnKick;

        public ForwardConfig(
                boolean gameToPlatform,
                boolean platformToGame,
                Map<String, Boolean> events,
                List<String> keywords,
                List<String> regexes) {
            this(gameToPlatform, platformToGame, events, keywords, regexes, true);
        }

        public ForwardConfig(
                boolean gameToPlatform,
                boolean platformToGame,
                Map<String, Boolean> events,
                List<String> keywords,
                List<String> regexes,
                boolean suppressLeaveOnKick) {
            this.gameToPlatform = gameToPlatform;
            this.platformToGame = platformToGame;
            Map<String, Boolean> normalizedEvents = new LinkedHashMap<>();
            for (String eventName : SUPPORTED_EVENTS) {
                Boolean configured = events == null ? null : events.get(eventName);
                normalizedEvents.put(eventName, configured == null ? Boolean.TRUE : configured);
            }
            this.events = Collections.unmodifiableMap(normalizedEvents);
            this.keywords = keywords == null
                    ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(keywords));
            this.regexes =
                    regexes == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(regexes));
            this.suppressLeaveOnKick = suppressLeaveOnKick;
        }

        public static ForwardConfig defaults() {
            return new ForwardConfig(
                    true, true, Collections.emptyMap(), Collections.emptyList(), Collections.emptyList(), true);
        }

        public boolean gameToPlatform() {
            return gameToPlatform;
        }

        public boolean platformToGame() {
            return platformToGame;
        }

        public Map<String, Boolean> events() {
            return events;
        }

        public boolean isEventEnabled(String eventType) {
            Boolean enabled = events.get(eventType);
            return enabled == null || enabled.booleanValue();
        }

        public List<String> keywords() {
            return keywords;
        }

        public List<String> regexes() {
            return regexes;
        }

        /** 玩家被踢出/封禁时是否抑制紧随其后的普通 leave 事件（默认 true）。 */
        public boolean suppressLeaveOnKick() {
            return suppressLeaveOnKick;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof ForwardConfig)) {
                return false;
            }
            ForwardConfig other = (ForwardConfig) obj;
            return gameToPlatform == other.gameToPlatform
                    && platformToGame == other.platformToGame
                    && suppressLeaveOnKick == other.suppressLeaveOnKick
                    && Objects.equals(events, other.events)
                    && Objects.equals(keywords, other.keywords)
                    && Objects.equals(regexes, other.regexes);
        }

        @Override
        public int hashCode() {
            return Objects.hash(gameToPlatform, platformToGame, events, keywords, regexes, suppressLeaveOnKick);
        }

        @Override
        public String toString() {
            return "ForwardConfig[gameToPlatform=" + gameToPlatform + ", platformToGame=" + platformToGame + ", events="
                    + events + ", keywords=" + keywords + ", regexes=" + regexes + ", suppressLeaveOnKick="
                    + suppressLeaveOnKick + "]";
        }
    }

    /** TPS 异常告警配置（当 TPS 持续低于 threshold 达到 durationSeconds 后触发 broadcast 告警）。可热更。 */
    public static final class TpsAlertConfig {

        public static final double DEFAULT_THRESHOLD = 15.0;
        public static final int DEFAULT_DURATION_SECONDS = 30;
        public static final int DEFAULT_COOLDOWN_SECONDS = 300;

        private final boolean enabled;
        private final double threshold;
        private final int durationSeconds;
        private final int cooldownSeconds;

        public TpsAlertConfig(boolean enabled, double threshold, int durationSeconds, int cooldownSeconds) {
            this.enabled = enabled;
            this.threshold = threshold;
            this.durationSeconds = durationSeconds;
            this.cooldownSeconds = cooldownSeconds;
        }

        public static TpsAlertConfig defaults() {
            return new TpsAlertConfig(false, DEFAULT_THRESHOLD, DEFAULT_DURATION_SECONDS, DEFAULT_COOLDOWN_SECONDS);
        }

        public boolean enabled() {
            return enabled;
        }

        public double threshold() {
            return threshold;
        }

        public int durationSeconds() {
            return durationSeconds;
        }

        public int cooldownSeconds() {
            return cooldownSeconds;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof TpsAlertConfig)) {
                return false;
            }
            TpsAlertConfig other = (TpsAlertConfig) obj;
            return enabled == other.enabled
                    && Double.doubleToLongBits(threshold) == Double.doubleToLongBits(other.threshold)
                    && durationSeconds == other.durationSeconds
                    && cooldownSeconds == other.cooldownSeconds;
        }

        @Override
        public int hashCode() {
            return Objects.hash(enabled, threshold, durationSeconds, cooldownSeconds);
        }

        @Override
        public String toString() {
            return "TpsAlertConfig[enabled=" + enabled + ", threshold=" + threshold + ", durationSeconds="
                    + durationSeconds + ", cooldownSeconds=" + cooldownSeconds + "]";
        }
    }

    /** 服务器状态上报配置：周期上报间隔（秒，0 = 关闭）、query 实时采集开关与可选 TPS 异常告警。可热更。 */
    public static final class StatusConfig {

        public static final int DEFAULT_INTERVAL_SECONDS = 60;

        private final int intervalSeconds;
        private final boolean liveQuery;
        private final TpsAlertConfig tpsAlert;

        public StatusConfig(int intervalSeconds, boolean liveQuery) {
            this(intervalSeconds, liveQuery, TpsAlertConfig.defaults());
        }

        public StatusConfig(int intervalSeconds, boolean liveQuery, TpsAlertConfig tpsAlert) {
            this.intervalSeconds = intervalSeconds;
            this.liveQuery = liveQuery;
            this.tpsAlert = tpsAlert == null ? TpsAlertConfig.defaults() : tpsAlert;
        }

        public static StatusConfig defaults() {
            return new StatusConfig(DEFAULT_INTERVAL_SECONDS, true, TpsAlertConfig.defaults());
        }

        public int intervalSeconds() {
            return intervalSeconds;
        }

        public boolean liveQuery() {
            return liveQuery;
        }

        public TpsAlertConfig tpsAlert() {
            return tpsAlert;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof StatusConfig)) {
                return false;
            }
            StatusConfig other = (StatusConfig) obj;
            return intervalSeconds == other.intervalSeconds
                    && liveQuery == other.liveQuery
                    && Objects.equals(tpsAlert, other.tpsAlert);
        }

        @Override
        public int hashCode() {
            return Objects.hash(intervalSeconds, liveQuery, tpsAlert);
        }

        @Override
        public String toString() {
            return "StatusConfig[intervalSeconds=" + intervalSeconds + ", liveQuery=" + liveQuery + ", tpsAlert="
                    + tpsAlert + "]";
        }
    }

    /** 平台→游戏消息展示格式配置（支持 {prefix}/{channel}/{sender}/{content} 与 &/&#RRGGBB 颜色代码）。可热更。 */
    public static final class DisplayConfig {

        public static final String DEFAULT_PREFIX = "";
        public static final String DEFAULT_PLATFORM_CHAT_FORMAT = "{prefix}<{sender}> {content}";

        private final String prefix;
        private final String platformChatFormat;
        private final boolean translateColorCodes;

        public DisplayConfig(String prefix, String platformChatFormat, boolean translateColorCodes) {
            this.prefix = prefix == null ? DEFAULT_PREFIX : prefix;
            this.platformChatFormat = platformChatFormat == null || platformChatFormat.isEmpty()
                    ? DEFAULT_PLATFORM_CHAT_FORMAT
                    : platformChatFormat;
            this.translateColorCodes = translateColorCodes;
        }

        public static DisplayConfig defaults() {
            return new DisplayConfig(DEFAULT_PREFIX, DEFAULT_PLATFORM_CHAT_FORMAT, true);
        }

        public String prefix() {
            return prefix;
        }

        public String platformChatFormat() {
            return platformChatFormat;
        }

        public boolean translateColorCodes() {
            return translateColorCodes;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof DisplayConfig)) {
                return false;
            }
            DisplayConfig other = (DisplayConfig) obj;
            return translateColorCodes == other.translateColorCodes
                    && Objects.equals(prefix, other.prefix)
                    && Objects.equals(platformChatFormat, other.platformChatFormat);
        }

        @Override
        public int hashCode() {
            return Objects.hash(prefix, platformChatFormat, translateColorCodes);
        }

        @Override
        public String toString() {
            return "DisplayConfig[prefix=" + prefix + ", platformChatFormat=" + platformChatFormat
                    + ", translateColorCodes=" + translateColorCodes + "]";
        }
    }

    /** 命名权限组：可跨频道或按频道列表授予指定用户 allowedCommands/deniedCommands。 */
    public static final class CommandGroup {

        private final String name;
        private final List<String> channels;
        private final List<String> users;
        private final List<String> allowedCommands;
        private final List<String> deniedCommands;

        public CommandGroup(
                String name,
                List<String> channels,
                List<String> users,
                List<String> allowedCommands,
                List<String> deniedCommands) {
            this.name = name;
            this.channels = channels == null
                    ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(channels));
            this.users = users == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(users));
            this.allowedCommands = allowedCommands == null
                    ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(allowedCommands));
            this.deniedCommands = deniedCommands == null
                    ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(deniedCommands));
        }

        public String name() {
            return name;
        }

        public List<String> channels() {
            return channels;
        }

        public List<String> users() {
            return users;
        }

        public List<String> allowedCommands() {
            return allowedCommands;
        }

        public List<String> deniedCommands() {
            return deniedCommands;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof CommandGroup)) {
                return false;
            }
            CommandGroup other = (CommandGroup) obj;
            return Objects.equals(name, other.name)
                    && Objects.equals(channels, other.channels)
                    && Objects.equals(users, other.users)
                    && Objects.equals(allowedCommands, other.allowedCommands)
                    && Objects.equals(deniedCommands, other.deniedCommands);
        }

        @Override
        public int hashCode() {
            return Objects.hash(name, channels, users, allowedCommands, deniedCommands);
        }

        @Override
        public String toString() {
            return "CommandGroup[name=" + name + ", channels=" + channels + ", users=" + users + ", allowedCommands="
                    + allowedCommands + ", deniedCommands=" + deniedCommands + "]";
        }
    }

    /** 细粒度命令权限配置：普通群友安全命令白名单 + 全局命令黑名单 + 权限组。可热更。 */
    public static final class CommandPolicyConfig {

        private final List<String> publicAllowed;
        private final List<String> denied;
        private final List<CommandGroup> groups;

        public CommandPolicyConfig(List<String> publicAllowed, List<String> denied, List<CommandGroup> groups) {
            this.publicAllowed = publicAllowed == null
                    ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(publicAllowed));
            this.denied =
                    denied == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(denied));
            this.groups =
                    groups == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(groups));
        }

        public static CommandPolicyConfig defaults() {
            return new CommandPolicyConfig(Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        }

        public List<String> publicAllowed() {
            return publicAllowed;
        }

        public List<String> denied() {
            return denied;
        }

        public List<CommandGroup> groups() {
            return groups;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof CommandPolicyConfig)) {
                return false;
            }
            CommandPolicyConfig other = (CommandPolicyConfig) obj;
            return Objects.equals(publicAllowed, other.publicAllowed)
                    && Objects.equals(denied, other.denied)
                    && Objects.equals(groups, other.groups);
        }

        @Override
        public int hashCode() {
            return Objects.hash(publicAllowed, denied, groups);
        }

        @Override
        public String toString() {
            return "CommandPolicyConfig[publicAllowed=" + publicAllowed + ", denied=" + denied + ", groups=" + groups
                    + "]";
        }
    }

    /** 白名单自助/审批配置。可热更。 */
    public static final class WhitelistConfig {

        public static final int DEFAULT_MAX_BINDINGS_PER_USER = 1;
        public static final String DEFAULT_USERNAME_REGEX = "^[A-Za-z0-9_]{3,16}$";

        private final boolean selfService;
        private final boolean requireApproval;
        private final int maxBindingsPerUser;
        private final String usernameRegex;

        public WhitelistConfig(
                boolean selfService, boolean requireApproval, int maxBindingsPerUser, String usernameRegex) {
            this.selfService = selfService;
            this.requireApproval = requireApproval;
            this.maxBindingsPerUser = maxBindingsPerUser;
            this.usernameRegex =
                    usernameRegex == null || usernameRegex.isEmpty() ? DEFAULT_USERNAME_REGEX : usernameRegex;
        }

        public static WhitelistConfig defaults() {
            return new WhitelistConfig(false, false, DEFAULT_MAX_BINDINGS_PER_USER, DEFAULT_USERNAME_REGEX);
        }

        public boolean selfService() {
            return selfService;
        }

        public boolean requireApproval() {
            return requireApproval;
        }

        public int maxBindingsPerUser() {
            return maxBindingsPerUser;
        }

        public String usernameRegex() {
            return usernameRegex;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof WhitelistConfig)) {
                return false;
            }
            WhitelistConfig other = (WhitelistConfig) obj;
            return selfService == other.selfService
                    && requireApproval == other.requireApproval
                    && maxBindingsPerUser == other.maxBindingsPerUser
                    && Objects.equals(usernameRegex, other.usernameRegex);
        }

        @Override
        public int hashCode() {
            return Objects.hash(selfService, requireApproval, maxBindingsPerUser, usernameRegex);
        }

        @Override
        public String toString() {
            return "WhitelistConfig[selfService=" + selfService + ", requireApproval=" + requireApproval
                    + ", maxBindingsPerUser=" + maxBindingsPerUser + ", usernameRegex=" + usernameRegex + "]";
        }
    }
}
