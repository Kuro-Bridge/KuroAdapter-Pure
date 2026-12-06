// 游戏→平台聊天事件体（方向区分：playerName；服务端按绑定频道逐频道 fan-out）
package com.kurobridge.pure.core.protocol.message;

import java.util.Objects;

/** 游戏聊天 body（channel/playerName/content 均非空；serverId/serverName 可选）。 */
public final class GameChatBody {

    private final String channel;
    private final String playerName;
    private final String content;
    private final String serverId;
    private final String serverName;

    public GameChatBody(String channel, String playerName, String content) {
        this(channel, playerName, content, null, null);
    }

    public GameChatBody(String channel, String playerName, String content, String serverId, String serverName) {
        this.channel = channel;
        this.playerName = playerName;
        this.content = content;
        this.serverId = serverId;
        this.serverName = serverName;
    }

    public String channel() {
        return channel;
    }

    public String playerName() {
        return playerName;
    }

    public String content() {
        return content;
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
        if (!(obj instanceof GameChatBody)) {
            return false;
        }
        GameChatBody other = (GameChatBody) obj;
        return Objects.equals(channel, other.channel)
                && Objects.equals(playerName, other.playerName)
                && Objects.equals(content, other.content)
                && Objects.equals(serverId, other.serverId)
                && Objects.equals(serverName, other.serverName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(channel, playerName, content, serverId, serverName);
    }

    @Override
    public String toString() {
        return "GameChatBody[channel=" + channel + ", playerName=" + playerName + ", content=" + content + ", serverId="
                + serverId + ", serverName=" + serverName + "]";
    }
}
