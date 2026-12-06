// 玩家被踢出事件体（与正常主动 leave 区分）
package com.kurobridge.pure.core.protocol.message;

import java.util.Objects;

/** 踢出 body（channel/playerName 非空；reason 允许空串；playerUuid/operator/serverId/serverName/timestamp 可选）。 */
public final class KickBody {

    private final String channel;
    private final String playerName;
    private final String playerUuid;
    private final String reason;
    private final String operator;
    private final String serverId;
    private final String serverName;
    private final Long timestamp;

    public KickBody(
            String channel, String playerName, String reason, String operator, String serverId, String serverName) {
        this(channel, playerName, null, reason, operator, serverId, serverName, null);
    }

    public KickBody(
            String channel,
            String playerName,
            String playerUuid,
            String reason,
            String operator,
            String serverId,
            String serverName,
            Long timestamp) {
        this.channel = channel;
        this.playerName = playerName;
        this.playerUuid = playerUuid;
        this.reason = reason == null ? "" : reason;
        this.operator = operator;
        this.serverId = serverId;
        this.serverName = serverName;
        this.timestamp = timestamp;
    }

    public String channel() {
        return channel;
    }

    public String playerName() {
        return playerName;
    }

    public String playerUuid() {
        return playerUuid;
    }

    public String reason() {
        return reason;
    }

    public String operator() {
        return operator;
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

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof KickBody)) {
            return false;
        }
        KickBody other = (KickBody) obj;
        return Objects.equals(channel, other.channel)
                && Objects.equals(playerName, other.playerName)
                && Objects.equals(playerUuid, other.playerUuid)
                && Objects.equals(reason, other.reason)
                && Objects.equals(operator, other.operator)
                && Objects.equals(serverId, other.serverId)
                && Objects.equals(serverName, other.serverName)
                && Objects.equals(timestamp, other.timestamp);
    }

    @Override
    public int hashCode() {
        return Objects.hash(channel, playerName, playerUuid, reason, operator, serverId, serverName, timestamp);
    }

    @Override
    public String toString() {
        return "KickBody[channel=" + channel + ", playerName=" + playerName + ", playerUuid=" + playerUuid + ", reason="
                + reason + ", operator=" + operator + ", serverId=" + serverId + ", serverName=" + serverName
                + ", timestamp=" + timestamp + "]";
    }
}
