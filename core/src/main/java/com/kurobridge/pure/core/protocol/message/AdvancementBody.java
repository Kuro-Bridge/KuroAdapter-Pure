// 玩家达成进度/成就事件体
package com.kurobridge.pure.core.protocol.message;

import java.util.Objects;

/** 进度/成就 body（channel/playerName/advancementKey/title 非空；playerUuid/frameType/serverId/serverName/timestamp 可选）。 */
public final class AdvancementBody {

    private final String channel;
    private final String playerName;
    private final String playerUuid;
    private final String advancementKey;
    private final String title;
    private final String frameType;
    private final String serverId;
    private final String serverName;
    private final Long timestamp;

    public AdvancementBody(
            String channel,
            String playerName,
            String advancementKey,
            String title,
            String frameType,
            String serverId,
            String serverName) {
        this(channel, playerName, null, advancementKey, title, frameType, serverId, serverName, null);
    }

    public AdvancementBody(
            String channel,
            String playerName,
            String playerUuid,
            String advancementKey,
            String title,
            String frameType,
            String serverId,
            String serverName,
            Long timestamp) {
        this.channel = channel;
        this.playerName = playerName;
        this.playerUuid = playerUuid;
        this.advancementKey = advancementKey;
        this.title = title;
        this.frameType = frameType;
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

    public String advancementKey() {
        return advancementKey;
    }

    public String title() {
        return title;
    }

    public String frameType() {
        return frameType;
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
        if (!(obj instanceof AdvancementBody)) {
            return false;
        }
        AdvancementBody other = (AdvancementBody) obj;
        return Objects.equals(channel, other.channel)
                && Objects.equals(playerName, other.playerName)
                && Objects.equals(playerUuid, other.playerUuid)
                && Objects.equals(advancementKey, other.advancementKey)
                && Objects.equals(title, other.title)
                && Objects.equals(frameType, other.frameType)
                && Objects.equals(serverId, other.serverId)
                && Objects.equals(serverName, other.serverName)
                && Objects.equals(timestamp, other.timestamp);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                channel, playerName, playerUuid, advancementKey, title, frameType, serverId, serverName, timestamp);
    }

    @Override
    public String toString() {
        return "AdvancementBody[channel=" + channel + ", playerName=" + playerName + ", playerUuid=" + playerUuid
                + ", advancementKey=" + advancementKey + ", title=" + title + ", frameType=" + frameType + ", serverId="
                + serverId + ", serverName=" + serverName + ", timestamp=" + timestamp + "]";
    }
}
