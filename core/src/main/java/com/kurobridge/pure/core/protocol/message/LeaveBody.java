// 玩家退服事件体
package com.kurobridge.pure.core.protocol.message;

import java.util.Objects;

/** 退服 body（channel/playerName 均非空；playerUuid/serverId/serverName/timestamp 可选）。 */
public final class LeaveBody {

    private final String channel;
    private final String playerName;
    private final String playerUuid;
    private final String serverId;
    private final String serverName;
    private final Long timestamp;

    public LeaveBody(String channel, String playerName) {
        this(channel, playerName, null, null, null, null);
    }

    public LeaveBody(String channel, String playerName, String serverId, String serverName) {
        this(channel, playerName, null, serverId, serverName, null);
    }

    public LeaveBody(
            String channel, String playerName, String playerUuid, String serverId, String serverName, Long timestamp) {
        this.channel = channel;
        this.playerName = playerName;
        this.playerUuid = playerUuid;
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
        if (!(obj instanceof LeaveBody)) {
            return false;
        }
        LeaveBody other = (LeaveBody) obj;
        return Objects.equals(channel, other.channel)
                && Objects.equals(playerName, other.playerName)
                && Objects.equals(playerUuid, other.playerUuid)
                && Objects.equals(serverId, other.serverId)
                && Objects.equals(serverName, other.serverName)
                && Objects.equals(timestamp, other.timestamp);
    }

    @Override
    public int hashCode() {
        return Objects.hash(channel, playerName, playerUuid, serverId, serverName, timestamp);
    }

    @Override
    public String toString() {
        return "LeaveBody[channel=" + channel + ", playerName=" + playerName + ", playerUuid=" + playerUuid
                + ", serverId=" + serverId + ", serverName=" + serverName + ", timestamp=" + timestamp + "]";
    }
}
