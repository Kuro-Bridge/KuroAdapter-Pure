// 绑定表变更推送事件体（变更后完整列表，非增量；1.0.0 支持统一事件信封 serverId/serverName/timestamp）
package com.kurobridge.pure.core.protocol.message;

import java.util.List;
import java.util.Objects;

/** 绑定变更 body：channelBindings 为非空串数组（完整列表）；serverId/serverName/timestamp 可选。 */
public final class BindingsUpdatedBody {

    private final List<String> channelBindings;
    private final String serverId;
    private final String serverName;
    private final Long timestamp;

    public BindingsUpdatedBody(List<String> channelBindings) {
        this(channelBindings, null, null, null);
    }

    public BindingsUpdatedBody(List<String> channelBindings, String serverId, String serverName, Long timestamp) {
        this.channelBindings = channelBindings;
        this.serverId = serverId;
        this.serverName = serverName;
        this.timestamp = timestamp;
    }

    public List<String> channelBindings() {
        return channelBindings;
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
        if (!(obj instanceof BindingsUpdatedBody)) {
            return false;
        }
        BindingsUpdatedBody other = (BindingsUpdatedBody) obj;
        return Objects.equals(channelBindings, other.channelBindings)
                && Objects.equals(serverId, other.serverId)
                && Objects.equals(serverName, other.serverName)
                && Objects.equals(timestamp, other.timestamp);
    }

    @Override
    public int hashCode() {
        return Objects.hash(channelBindings, serverId, serverName, timestamp);
    }

    @Override
    public String toString() {
        return "BindingsUpdatedBody[channelBindings=" + channelBindings + ", serverId=" + serverId + ", serverName="
                + serverName + ", timestamp=" + timestamp + "]";
    }
}
