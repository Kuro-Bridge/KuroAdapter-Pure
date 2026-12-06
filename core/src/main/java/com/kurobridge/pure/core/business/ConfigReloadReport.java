// reload 回执分组（D6 热/冷矩阵）：新旧配置机械对比，纯函数可测（文案即字段名）
package com.kurobridge.pure.core.business;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 新旧配置对比报告（reload 回执的唯一事实来源，D6 热/冷矩阵）：
 *
 * <ul>
 *   <li>hotApplied：可热更且发生了变化的字段（channels → 绑定表 replace 自动触发 bindings_updated
 *       广播；admins → AdminTable 重建原子换入）；
 *   <li>restartPending：冷字段中有变化的（token / ws.host / ws.port / server.id，进程固定，重启生效）。
 * </ul>
 */
public final class ConfigReloadReport {

    private final List<String> hotApplied;
    private final List<String> restartPending;

    public ConfigReloadReport(List<String> hotApplied, List<String> restartPending) {
        this.hotApplied = Collections.unmodifiableList(new ArrayList<>(hotApplied));
        this.restartPending = Collections.unmodifiableList(new ArrayList<>(restartPending));
    }

    /** 机械对比新旧配置（ws 整段缺省按 host/port 均 null 计）。 */
    public static ConfigReloadReport diff(PureConfig previous, PureConfig next) {
        List<String> hot = new ArrayList<>();
        if (!previous.channels().equals(next.channels())) {
            hot.add("绑定频道（bindings_updated 已广播）");
        }
        if (!previous.admins().equals(next.admins())) {
            hot.add("管理员表");
        }
        if (!previous.forward().equals(next.forward())) {
            hot.add("转发规则");
        }
        if (!previous.status().equals(next.status())) {
            hot.add("状态上报配置");
        }
        if (!previous.display().equals(next.display())) {
            hot.add("消息展示格式");
        }
        if (!previous.commands().equals(next.commands())) {
            hot.add("命令权限配置");
        }
        if (!previous.whitelist().equals(next.whitelist())) {
            hot.add("白名单自助配置");
        }

        List<String> pending = new ArrayList<>();
        if (!previous.token().equals(next.token())) {
            pending.add("token");
        }
        pending.addAll(wsDiff(previous.ws(), next.ws()));
        if (!previous.serverId().equals(next.serverId())) {
            pending.add("server.id");
        }
        return new ConfigReloadReport(hot, pending);
    }

    public List<String> hotApplied() {
        return hotApplied;
    }

    public List<String> restartPending() {
        return restartPending;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof ConfigReloadReport)) {
            return false;
        }
        ConfigReloadReport other = (ConfigReloadReport) obj;
        return Objects.equals(hotApplied, other.hotApplied) && Objects.equals(restartPending, other.restartPending);
    }

    @Override
    public int hashCode() {
        return Objects.hash(hotApplied, restartPending);
    }

    @Override
    public String toString() {
        return "ConfigReloadReport[hotApplied=" + hotApplied + ", restartPending=" + restartPending + "]";
    }

    private static List<String> wsDiff(PureConfig.WsListen previous, PureConfig.WsListen next) {
        List<String> changed = new ArrayList<>();
        if (!Objects.equals(hostOf(previous), hostOf(next))) {
            changed.add("ws.host");
        }
        if (!Objects.equals(portOf(previous), portOf(next))) {
            changed.add("ws.port");
        }
        if (!Objects.equals(tlsOf(previous), tlsOf(next))) {
            changed.add("ws.tls");
        }
        if (maxFrameSizeOf(previous) != maxFrameSizeOf(next)) {
            changed.add("ws.maxFrameSize");
        }
        if (connectionLostTimeoutOf(previous) != connectionLostTimeoutOf(next)) {
            changed.add("ws.connectionLostTimeoutSeconds");
        }
        if (commandChunkThresholdOf(previous) != commandChunkThresholdOf(next)) {
            changed.add("ws.commandChunkThreshold");
        }
        return changed;
    }

    private static String hostOf(PureConfig.WsListen ws) {
        return ws == null ? null : ws.host();
    }

    private static Integer portOf(PureConfig.WsListen ws) {
        return ws == null ? null : ws.port();
    }

    private static PureConfig.WsTlsConfig tlsOf(PureConfig.WsListen ws) {
        return ws == null ? PureConfig.WsTlsConfig.defaults() : ws.tls();
    }

    private static int maxFrameSizeOf(PureConfig.WsListen ws) {
        return ws == null ? PureConfig.WsListen.DEFAULT_MAX_FRAME_SIZE : ws.maxFrameSize();
    }

    private static int connectionLostTimeoutOf(PureConfig.WsListen ws) {
        return ws == null
                ? PureConfig.WsListen.DEFAULT_CONNECTION_LOST_TIMEOUT_SECONDS
                : ws.connectionLostTimeoutSeconds();
    }

    private static int commandChunkThresholdOf(PureConfig.WsListen ws) {
        return ws == null ? PureConfig.WsListen.DEFAULT_COMMAND_CHUNK_THRESHOLD : ws.commandChunkThreshold();
    }
}
