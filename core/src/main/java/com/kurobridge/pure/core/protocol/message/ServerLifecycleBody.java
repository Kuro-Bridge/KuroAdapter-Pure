// 服务器生命周期事件体（server_start / server_stop；无 channel，全服事件）
package com.kurobridge.pure.core.protocol.message;

import java.util.Objects;

/** 服务器启停事件体：serverId 与 timestamp 均可选（null = 省略）。 */
public final class ServerLifecycleBody {

    private final String serverId;
    private final Long timestamp;

    public ServerLifecycleBody(String serverId, Long timestamp) {
        this.serverId = serverId;
        this.timestamp = timestamp;
    }

    public String serverId() {
        return serverId;
    }

    public Long timestamp() {
        return timestamp;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof ServerLifecycleBody)) {
            return false;
        }
        ServerLifecycleBody other = (ServerLifecycleBody) obj;
        return Objects.equals(serverId, other.serverId) && Objects.equals(timestamp, other.timestamp);
    }

    @Override
    public int hashCode() {
        return Objects.hash(serverId, timestamp);
    }

    @Override
    public String toString() {
        return "ServerLifecycleBody[serverId=" + serverId + ", timestamp=" + timestamp + "]";
    }
}
