// 玩家进服/退服事件体
package com.kurobridge.pure.core.protocol.message;

import java.util.Objects;

/** 进服 body（channel/playerName 均非空；serverId/serverName 可选）。 */
public final class JoinBody {

    private final String channel;
    private final String playerName;
    private final String serverId;
    private final String serverName;

    public JoinBody(String channel, String playerName) {
        this(channel, playerName, null, null);
    }

    public JoinBody(String channel, String playerName, String serverId, String serverName) {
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
        if (!(obj instanceof JoinBody)) {
            return false;
        }
        JoinBody other = (JoinBody) obj;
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
        return "JoinBody[channel=" + channel + ", playerName=" + playerName + ", serverId=" + serverId + ", serverName="
                + serverName + "]";
    }
}
