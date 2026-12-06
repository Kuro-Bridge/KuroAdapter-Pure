// 玩家退服事件体
package com.kurobridge.pure.core.protocol.message;

import java.util.Objects;

/** 退服 body（channel/playerName 均非空；serverId/serverName 可选）。 */
public final class LeaveBody {

    private final String channel;
    private final String playerName;
    private final String serverId;
    private final String serverName;

    public LeaveBody(String channel, String playerName) {
        this(channel, playerName, null, null);
    }

    public LeaveBody(String channel, String playerName, String serverId, String serverName) {
        this.channel = channel;
        this.playerName = playerName;
        this.serverId = serverId;
        this.serverName = serverName;
    }

    public String channel() {
        return channel;
    }

    public String playerName() {
        return playerName;
    }

    public String serverId() {
        return serverId;
    }

    public String serverName() {
        return serverName;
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
                && Objects.equals(serverId, other.serverId)
                && Objects.equals(serverName, other.serverName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(channel, playerName, serverId, serverName);
    }

    @Override
    public String toString() {
        return "LeaveBody[channel=" + channel + ", playerName=" + playerName + ", serverId=" + serverId
                + ", serverName=" + serverName + "]";
    }
}
