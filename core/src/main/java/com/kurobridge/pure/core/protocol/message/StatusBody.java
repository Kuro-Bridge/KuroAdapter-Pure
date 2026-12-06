// 服务器状态事件体（无 channel——全服状态；支持事件驱动与可配置周期上报）
package com.kurobridge.pure.core.protocol.message;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** 状态 body：tps 为任意非负数值；onlinePlayers/uptimeSeconds 为非负整数；players/serverId/serverName/timestamp 可选。 */
public final class StatusBody {

    private final double tps;
    private final long onlinePlayers;
    private final long uptimeSeconds;
    private final List<String> players;
    private final String serverId;
    private final String serverName;
    private final Long timestamp;

    public StatusBody(double tps, long onlinePlayers, long uptimeSeconds) {
        this(tps, onlinePlayers, uptimeSeconds, null, null, null, null);
    }

    public StatusBody(double tps, long onlinePlayers, long uptimeSeconds, List<String> players) {
        this(tps, onlinePlayers, uptimeSeconds, players, null, null, null);
    }

    public StatusBody(
            double tps,
            long onlinePlayers,
            long uptimeSeconds,
            List<String> players,
            String serverId,
            String serverName) {
        this(tps, onlinePlayers, uptimeSeconds, players, serverId, serverName, null);
    }

    public StatusBody(
            double tps,
            long onlinePlayers,
            long uptimeSeconds,
            List<String> players,
            String serverId,
            String serverName,
            Long timestamp) {
        this.tps = tps;
        this.onlinePlayers = onlinePlayers;
        this.uptimeSeconds = uptimeSeconds;
        this.players = players == null ? null : Collections.unmodifiableList(new ArrayList<>(players));
        this.serverId = serverId;
        this.serverName = serverName;
        this.timestamp = timestamp;
    }

    public double tps() {
        return tps;
    }

    public long onlinePlayers() {
        return onlinePlayers;
    }

    public long uptimeSeconds() {
        return uptimeSeconds;
    }

    /** 当前在线玩家名列表（可选；null 表示未上报该字段）。 */
    public List<String> players() {
        return players;
    }

    public String serverId() {
        return serverId;
    }

    public String serverName() {
        return serverName;
    }

    public Long timestamp() {
        return timestamp;
    }

    /** 返回注入了 serverId（若原值为空）的新副本。 */
    public StatusBody withServerIdIfAbsent(String fallbackServerId) {
        if (this.serverId != null || fallbackServerId == null || fallbackServerId.isEmpty()) {
            return this;
        }
        return new StatusBody(tps, onlinePlayers, uptimeSeconds, players, fallbackServerId, serverName, timestamp);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof StatusBody)) {
            return false;
        }
        StatusBody other = (StatusBody) obj;
        return Double.doubleToLongBits(tps) == Double.doubleToLongBits(other.tps)
                && onlinePlayers == other.onlinePlayers
                && uptimeSeconds == other.uptimeSeconds
                && Objects.equals(players, other.players)
                && Objects.equals(serverId, other.serverId)
                && Objects.equals(serverName, other.serverName)
                && Objects.equals(timestamp, other.timestamp);
    }

    @Override
    public int hashCode() {
        return Objects.hash(tps, onlinePlayers, uptimeSeconds, players, serverId, serverName, timestamp);
    }

    @Override
    public String toString() {
        return "StatusBody[tps=" + tps + ", onlinePlayers=" + onlinePlayers + ", uptimeSeconds=" + uptimeSeconds
                + ", players=" + players + ", serverId=" + serverId + ", serverName=" + serverName + ", timestamp="
                + timestamp + "]";
    }
}
