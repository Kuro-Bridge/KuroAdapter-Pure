// 玩家死亡事件体（1.0.0 对齐为 playerName；message 允许空串；playerUuid/serverId/serverName/timestamp 可选）
package com.kurobridge.pure.core.protocol.message;

import java.util.Objects;

/** 死亡 body（channel/playerName 非空；message 任意字符串；playerUuid/serverId/serverName/timestamp 可选）。 */
public final class DeathBody {

    private final String channel;
    private final String playerName;
    private final String playerUuid;
    private final String message;
    private final String serverId;
    private final String serverName;
    private final Long timestamp;

    public DeathBody(String channel, String playerName, String message) {
        this(channel, playerName, null, message, null, null, null);
    }

    public DeathBody(String channel, String playerName, String message, String serverId, String serverName) {
        this(channel, playerName, null, message, serverId, serverName, null);
    }

    public DeathBody(
            String channel,
            String playerName,
            String playerUuid,
            String message,
            String serverId,
            String serverName,
            Long timestamp) {
        this.channel = channel;
        this.playerName = playerName;
        this.playerUuid = playerUuid;
        this.message = message;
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

    public String message() {
        return message;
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
        if (!(obj instanceof DeathBody)) {
            return false;
        }
        DeathBody other = (DeathBody) obj;
        return Objects.equals(channel, other.channel)
                && Objects.equals(playerName, other.playerName)
                && Objects.equals(playerUuid, other.playerUuid)
                && Objects.equals(message, other.message)
                && Objects.equals(serverId, other.serverId)
                && Objects.equals(serverName, other.serverName)
                && Objects.equals(timestamp, other.timestamp);
    }

    @Override
    public int hashCode() {
        return Objects.hash(channel, playerName, playerUuid, message, serverId, serverName, timestamp);
    }

    @Override
    public String toString() {
        return "DeathBody[channel=" + channel + ", playerName=" + playerName + ", playerUuid=" + playerUuid
                + ", message=" + message + ", serverId=" + serverId + ", serverName=" + serverName + ", timestamp="
                + timestamp + "]";
    }
}
