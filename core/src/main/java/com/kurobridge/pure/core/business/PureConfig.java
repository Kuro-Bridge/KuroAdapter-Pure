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
 * channel 与 users 各自去重保序）、ws（整段缺省 = null，即动态端口 + 全部接口）、
 * serverId（server.id 缺省 {@link #DEFAULT_SERVER_ID}，进程固定，改后须重启）、
 * forward（转发策略与内容过滤，可热更）、status（周期上报间隔与实时查询开关，可热更）。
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

    public PureConfig(List<String> channels, String token, List<AdminMapping> admins, WsListen ws, String serverId) {
        this(channels, token, admins, ws, serverId, ForwardConfig.defaults(), StatusConfig.defaults());
    }

    public PureConfig(
            List<String> channels,
            String token,
            List<AdminMapping> admins,
            WsListen ws,
            String serverId,
            ForwardConfig forward,
            StatusConfig status) {
        this.channels = Collections.unmodifiableList(new ArrayList<>(channels));
        this.token = token;
        this.admins = Collections.unmodifiableList(new ArrayList<>(admins));
        this.ws = ws;
        this.serverId = serverId == null ? DEFAULT_SERVER_ID : serverId; // 空串由 ConfigLoader 解析期拒绝，此处只兜 null
        this.forward = forward == null ? ForwardConfig.defaults() : forward;
        this.status = status == null ? StatusConfig.defaults() : status;
    }

    /** 解析层缺省：无绑定、不鉴权、无管理员、无 ws 段、serverId 默认、转发全开、status 默认。 */
    public static PureConfig defaults() {
        return new PureConfig(
                Collections.emptyList(),
                "",
                Collections.emptyList(),
                null,
                DEFAULT_SERVER_ID,
                ForwardConfig.defaults(),
                StatusConfig.defaults());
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
                && Objects.equals(status, other.status);
    }

    @Override
    public int hashCode() {
        return Objects.hash(channels, token, admins, ws, serverId, forward, status);
    }

    @Override
    public String toString() {
        return "PureConfig[channels=" + channels + ", token=" + token + ", admins=" + admins + ", ws=" + ws
                + ", serverId=" + serverId + ", forward=" + forward + ", status=" + status + "]";
    }

    /** 群管理员映射：channel 命中且 userId 在 users 内 → command 放行。 */
    public static final class AdminMapping {

        private final String channel;
        private final List<String> users;

        public AdminMapping(String channel, List<String> users) {
            this.channel = channel;
            this.users = users;
        }

        public String channel() {
            return channel;
        }

        public List<String> users() {
            return users;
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
            return Objects.equals(channel, other.channel) && Objects.equals(users, other.users);
        }

        @Override
        public int hashCode() {
            return Objects.hash(channel, users);
        }

        @Override
        public String toString() {
            return "AdminMapping[channel=" + channel + ", users=" + users + "]";
        }
    }

    /** WS 监听段：host null = 全部接口；port null = 动态端口（只配 host 合法）。 */
    public static final class WsListen {

        private final String host;
        private final Integer port;

        public WsListen(String host, Integer port) {
            this.host = host;
            this.port = port;
        }

        public String host() {
            return host;
        }

        public Integer port() {
            return port;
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
            return Objects.equals(host, other.host) && Objects.equals(port, other.port);
        }

        @Override
        public int hashCode() {
            return Objects.hash(host, port);
        }

        @Override
        public String toString() {
            return "WsListen[host=" + host + ", port=" + port + "]";
        }
    }

    /** 转发策略配置：双向独立开关 + 事件类型开关 + 内容过滤（关键词黑名单 & 正则）。可热更。 */
    public static final class ForwardConfig {

        public static final List<String> SUPPORTED_EVENTS = Collections.unmodifiableList(
                Arrays.asList("chat", "join", "leave", "death", "status", "server_start", "server_stop"));

        private final boolean gameToPlatform;
        private final boolean platformToGame;
        private final Map<String, Boolean> events;
        private final List<String> keywords;
        private final List<String> regexes;

        public ForwardConfig(
                boolean gameToPlatform,
                boolean platformToGame,
                Map<String, Boolean> events,
                List<String> keywords,
                List<String> regexes) {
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
        }

        public static ForwardConfig defaults() {
            return new ForwardConfig(
                    true, true, Collections.emptyMap(), Collections.emptyList(), Collections.emptyList());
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
                    && Objects.equals(events, other.events)
                    && Objects.equals(keywords, other.keywords)
                    && Objects.equals(regexes, other.regexes);
        }

        @Override
        public int hashCode() {
            return Objects.hash(gameToPlatform, platformToGame, events, keywords, regexes);
        }

        @Override
        public String toString() {
            return "ForwardConfig[gameToPlatform=" + gameToPlatform + ", platformToGame=" + platformToGame + ", events="
                    + events + ", keywords=" + keywords + ", regexes=" + regexes + "]";
        }
    }

    /** 服务器状态上报配置：周期上报间隔（秒，0 = 关闭）与 query 实时采集开关。可热更。 */
    public static final class StatusConfig {

        public static final int DEFAULT_INTERVAL_SECONDS = 60;

        private final int intervalSeconds;
        private final boolean liveQuery;

        public StatusConfig(int intervalSeconds, boolean liveQuery) {
            this.intervalSeconds = intervalSeconds;
            this.liveQuery = liveQuery;
        }

        public static StatusConfig defaults() {
            return new StatusConfig(DEFAULT_INTERVAL_SECONDS, true);
        }

        public int intervalSeconds() {
            return intervalSeconds;
        }

        public boolean liveQuery() {
            return liveQuery;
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
            return intervalSeconds == other.intervalSeconds && liveQuery == other.liveQuery;
        }

        @Override
        public int hashCode() {
            return Objects.hash(intervalSeconds, liveQuery);
        }

        @Override
        public String toString() {
            return "StatusConfig[intervalSeconds=" + intervalSeconds + ", liveQuery=" + liveQuery + "]";
        }
    }
}
