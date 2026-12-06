// 代理端跨服切换事件体（Velocity / Bungee）
package com.kurobridge.pure.core.protocol.message;

import java.util.Objects;

/** 跨服切换 body（channel/playerName/fromServer/toServer 非空；playerUuid/serverId/serverName/timestamp 可选）。 */
public final class ServerSwitchBody {

    private final String channel;
    private final String playerName;
    private final String playerUuid;
    private final String fromServer;
    private final String toServer;
    private final String serverId;
    private final String serverName;
    private final Long timestamp;

    public ServerSwitchBody(
            String channel, String playerName, String fromServer, String toServer, String serverId, String serverName) {
        this(channel, playerName, null, fromServer, toServer, serverId, serverName, null);
    }

    public ServerSwitchBody(
            String channel,
            String playerName,
            String playerUuid,
            String fromServer,
            String toServer,
            String serverId,
            String serverName,
            Long timestamp) {
        this.channel = channel;
        this.playerName = playerName;
        this.playerUuid = playerUuid;
        this.fromServer = fromServer;
        this.toServer = toServer;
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

    public String fromServer() {
        return fromServer;
    }

    public String toServer() {
        return toServer;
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
        if (!(obj instanceof ServerSwitchBody)) {
            return false;
        }
        ServerSwitchBody other = (ServerSwitchBody) obj;
        return Objects.equals(channel, other.channel)
                && Objects.equals(playerName, other.playerName)
                && Objects.equals(playerUuid, other.playerUuid)
                && Objects.equals(fromServer, other.fromServer)
                && Objects.equals(toServer, other.toServer)
                && Objects.equals(serverId, other.serverId)
                && Objects.equals(serverName, other.serverName)
                && Objects.equals(timestamp, other.timestamp);
    }

    @Override
    public int hashCode() {
        return Objects.hash(channel, playerName, playerUuid, fromServer, toServer, serverId, serverName, timestamp);
    }

    @Override
    public String toString() {
        return "ServerSwitchBody[channel=" + channel + ", playerName=" + playerName + ", playerUuid=" + playerUuid
                + ", fromServer=" + fromServer + ", toServer=" + toServer + ", serverId=" + serverId + ", serverName="
                + serverName + ", timestamp=" + timestamp + "]";
    }
}
