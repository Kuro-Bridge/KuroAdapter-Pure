// 玩家死亡事件体（字段名是 player 不是 playerName——历史原因；message 允许空串）
package com.kurobridge.pure.core.protocol.message;

import java.util.Objects;

/** 死亡 body（channel/player 非空；message 任意字符串；serverId/serverName 可选）。 */
public final class DeathBody {

    private final String channel;
    private final String player;
    private final String message;
    private final String serverId;
    private final String serverName;

    public DeathBody(String channel, String player, String message) {
        this(channel, player, message, null, null);
    }

    public DeathBody(String channel, String player, String message, String serverId, String serverName) {
        this.channel = channel;
        this.player = player;
        this.message = message;
        this.serverId = serverId;
        this.serverName = serverName;
    }

    public String channel() {
        return channel;
    }

    public String player() {
        return player;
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
                && Objects.equals(player, other.player)
                && Objects.equals(message, other.message)
                && Objects.equals(serverId, other.serverId)
                && Objects.equals(serverName, other.serverName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(channel, player, message, serverId, serverName);
    }

    @Override
    public String toString() {
        return "DeathBody[channel=" + channel + ", player=" + player + ", message=" + message + ", serverId=" + serverId
                + ", serverName=" + serverName + "]";
    }
}
