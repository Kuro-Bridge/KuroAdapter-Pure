// 游戏→平台聊天事件体（方向区分：playerName；服务端按绑定频道逐频道 fan-out）
package com.kurobridge.pure.core.protocol.message;

import java.util.Objects;

/** 游戏聊天 body（channel/playerName/content 均非空；playerUuid/serverId/serverName/timestamp 可选）。 */
public final class GameChatBody {

    private final String channel;
    private final String playerName;
    private final String playerUuid;
    private final String content;
    private final String serverId;
    private final String serverName;
    private final Long timestamp;

    public GameChatBody(String channel, String playerName, String content) {
        this(channel, playerName, null, content, null, null, null);
    }

    public GameChatBody(String channel, String playerName, String content, String serverId, String serverName) {
        this(channel, playerName, null, content, serverId, serverName, null);
    }

    public GameChatBody(
            String channel,
            String playerName,
            String playerUuid,
            String content,
            String serverId,
            String serverName,
            Long timestamp) {
        this.channel = channel;
        this.playerName = playerName;
        this.playerUuid = playerUuid;
        this.content = content;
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

    public String content() {
        return content;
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
        if (!(obj instanceof GameChatBody)) {
            return false;
        }
        GameChatBody other = (GameChatBody) obj;
        return Objects.equals(channel, other.channel)
                && Objects.equals(playerName, other.playerName)
                && Objects.equals(playerUuid, other.playerUuid)
                && Objects.equals(content, other.content)
                && Objects.equals(serverId, other.serverId)
                && Objects.equals(serverName, other.serverName)
                && Objects.equals(timestamp, other.timestamp);
    }

    @Override
    public int hashCode() {
        return Objects.hash(channel, playerName, playerUuid, content, serverId, serverName, timestamp);
    }

    @Override
    public String toString() {
        return "GameChatBody[channel=" + channel + ", playerName=" + playerName + ", playerUuid=" + playerUuid
                + ", content=" + content + ", serverId=" + serverId + ", serverName=" + serverName + ", timestamp="
                + timestamp + "]";
    }
}
