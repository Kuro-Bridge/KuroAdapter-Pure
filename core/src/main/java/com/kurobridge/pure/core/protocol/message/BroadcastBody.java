// 系统/插件受控广播事件体（不破坏 chat 仅限玩家源约定）
package com.kurobridge.pure.core.protocol.message;

import java.util.Objects;

/** 系统广播 body（channel/content 非空；source/level/serverId/serverName/timestamp 可选）。 */
public final class BroadcastBody {

    private final String channel;
    private final String content;
    private final String source;
    private final String level;
    private final String serverId;
    private final String serverName;
    private final Long timestamp;

    public BroadcastBody(
            String channel, String content, String source, String level, String serverId, String serverName) {
        this(channel, content, source, level, serverId, serverName, null);
    }

    public BroadcastBody(
            String channel,
            String content,
            String source,
            String level,
            String serverId,
            String serverName,
            Long timestamp) {
        this.channel = channel;
        this.content = content;
        this.source = source;
        this.level = level;
        this.serverId = serverId;
        this.serverName = serverName;
        this.timestamp = timestamp;
    }

    public String channel() {
        return channel;
    }

    public String content() {
        return content;
    }

    public String source() {
        return source;
    }

    public String level() {
        return level;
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
        if (!(obj instanceof BroadcastBody)) {
            return false;
        }
        BroadcastBody other = (BroadcastBody) obj;
        return Objects.equals(channel, other.channel)
                && Objects.equals(content, other.content)
                && Objects.equals(source, other.source)
                && Objects.equals(level, other.level)
                && Objects.equals(serverId, other.serverId)
                && Objects.equals(serverName, other.serverName)
                && Objects.equals(timestamp, other.timestamp);
    }

    @Override
    public int hashCode() {
        return Objects.hash(channel, content, source, level, serverId, serverName, timestamp);
    }

    @Override
    public String toString() {
        return "BroadcastBody[channel=" + channel + ", content=" + content + ", source=" + source + ", level=" + level
                + ", serverId=" + serverId + ", serverName=" + serverName + ", timestamp=" + timestamp + "]";
    }
}
