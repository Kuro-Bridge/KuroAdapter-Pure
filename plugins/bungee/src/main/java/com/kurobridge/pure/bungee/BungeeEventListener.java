// BungeeCord / Waterfall 事件桥接：聊天 / 进服 / 跨服切换 / 踢出退服去重 + status 快照
package com.kurobridge.pure.bungee;

import com.kurobridge.pure.core.business.BridgeRelay;
import com.kurobridge.pure.core.business.BridgeRuntime;
import com.kurobridge.pure.core.protocol.message.StatusBody;
import com.kurobridge.pure.core.server.StatusCounts;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.config.ServerInfo;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.connection.Server;
import net.md_5.bungee.api.event.ChatEvent;
import net.md_5.bungee.api.event.PlayerDisconnectEvent;
import net.md_5.bungee.api.event.PostLoginEvent;
import net.md_5.bungee.api.event.ServerKickEvent;
import net.md_5.bungee.api.event.ServerSwitchEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.event.EventHandler;
import net.md_5.bungee.event.EventPriority;

/**
 * 代理端事件监听（无死亡事件，不发 {@code death}）：
 *
 * <ul>
 *   <li>{@link ChatEvent}：过滤已取消事件与 {@code /} 命令，仅转发 {@link ProxiedPlayer} 发言并附带子服名；</li>
 *   <li>{@link PostLoginEvent}：记录已登录玩家并上报 {@code join} + status 快照（{@code tps = 0.0} + 在线数 + JVM uptime）；</li>
 *   <li>{@link ServerSwitchEvent}：非首次连接时上报 {@code server_switch}，避免切服产生误导性进退服刷屏；</li>
 *   <li>{@link ServerKickEvent}（{@link EventPriority#HIGHEST}）：仅当未被取消（非 fallback 切服重定向）且玩家已登录代理时，
 *       提取纯文本踢出原因上报 {@code kick}（附带 {@code kickedFrom} 子服名）并记入 5 秒去重窗口；</li>
 *   <li>{@link PlayerDisconnectEvent}：移除已登录状态并消费踢出标记；若处于 5 秒去重窗口且开启
 *       {@code suppressLeaveOnKick}，则抑制重复 {@code leave}，同时仍按 {@link StatusCounts#countExcluding} 推送退出后真实在线数。</li>
 * </ul>
 *
 * <p><strong>已知代理端客观边界</strong>：若代理端插件直接调用 {@link ProxiedPlayer#disconnect(BaseComponent...)}
 * 等 API 强制断开玩家（不触发 {@link ServerKickEvent}），代理层无法区分踢出与普通断线，仍会按 {@code leave} 上报。
 */
final class BungeeEventListener implements Listener {

    static final long KICK_DEDUP_WINDOW_MILLIS = 5_000L;
    private static final Pattern LEGACY_COLOR = Pattern.compile("(?i)\u00a7[0-9A-FK-ORX]");

    interface RelaySink {
        void gameChat(String playerName, String content, String serverName);

        void playerJoin(String playerName, String serverName);

        void playerLeave(String playerName, String serverName);

        void playerKick(String playerName, String reason, String operator, String serverName);

        void serverSwitch(String playerName, String fromServer, String toServer);

        void pushStatus(StatusBody snapshot);

        boolean suppressLeaveOnKick();

        static RelaySink from(BridgeRelay relay) {
            Objects.requireNonNull(relay, "relay");
            return new RelaySink() {
                @Override
                public void gameChat(String playerName, String content, String serverName) {
                    relay.gameChat(playerName, content, serverName);
                }

                @Override
                public void playerJoin(String playerName, String serverName) {
                    relay.playerJoin(playerName, serverName);
                }

                @Override
                public void playerLeave(String playerName, String serverName) {
                    relay.playerLeave(playerName, serverName);
                }

                @Override
                public void playerKick(String playerName, String reason, String operator, String serverName) {
                    relay.playerKick(playerName, reason, operator, serverName);
                }

                @Override
                public void serverSwitch(String playerName, String fromServer, String toServer) {
                    relay.serverSwitch(playerName, fromServer, toServer);
                }

                @Override
                public void pushStatus(StatusBody snapshot) {
                    relay.pushStatus(snapshot);
                }

                @Override
                public boolean suppressLeaveOnKick() {
                    return relay.suppressLeaveOnKick();
                }
            };
        }
    }

    private final ProxyServer proxy;
    private final RelaySink relay;
    private final LongSupplier clock;
    private final Set<UUID> loggedInPlayers = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<UUID, Long> recentKicks = new ConcurrentHashMap<>();

    BungeeEventListener(Plugin plugin, BridgeRelay relay) {
        this(Objects.requireNonNull(plugin, "plugin").getProxy(), RelaySink.from(relay), System::currentTimeMillis);
    }

    BungeeEventListener(ProxyServer proxy, RelaySink relay, LongSupplier clock) {
        this.proxy = Objects.requireNonNull(proxy, "proxy");
        this.relay = Objects.requireNonNull(relay, "relay");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @EventHandler
    public void onChat(ChatEvent event) {
        if (event.isCancelled() || event.isCommand() || event.isProxyCommand()) {
            return;
        }
        if (!(event.getSender() instanceof ProxiedPlayer)) {
            return;
        }
        String message = event.getMessage();
        if (message == null || message.startsWith("/")) {
            return;
        }
        ProxiedPlayer player = (ProxiedPlayer) event.getSender();
        relay.gameChat(player.getName(), message, currentServerName(player));
    }

    @EventHandler
    public void onPostLogin(PostLoginEvent event) {
        ProxiedPlayer player = event.getPlayer();
        UUID playerId = player.getUniqueId();
        loggedInPlayers.add(playerId);
        recentKicks.remove(playerId);
        relay.playerJoin(player.getName(), currentServerName(player));
        relay.pushStatus(statusSnapshot());
    }

    @EventHandler
    public void onServerSwitch(ServerSwitchEvent event) {
        ServerInfo from = event.getFrom();
        if (from == null) {
            return;
        }
        ProxiedPlayer player = event.getPlayer();
        String fromServer = from.getName();
        String toServer = currentServerName(player);
        if (fromServer != null && toServer != null && !fromServer.equals(toServer)) {
            relay.serverSwitch(player.getName(), fromServer, toServer);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onServerKick(ServerKickEvent event) {
        // 已取消事件代表 BungeeCord / 插件将其重定向至 fallback 子服或拦截踢出，并非踢出代理
        if (event.isCancelled()) {
            return;
        }
        ProxiedPlayer player = event.getPlayer();
        if (player == null) {
            return;
        }
        UUID playerId = player.getUniqueId();
        if (!loggedInPlayers.contains(playerId)) {
            return;
        }

        long now = clock.getAsLong();
        recentKicks.put(playerId, now);
        pruneExpiredKicks(now);

        String reason = extractKickReason(event);
        String kickedFromName = serverInfoName(event.getKickedFrom());
        if (kickedFromName == null) {
            kickedFromName = currentServerName(player);
        }
        relay.playerKick(player.getName(), reason, null, kickedFromName);
    }

    @EventHandler
    public void onDisconnect(PlayerDisconnectEvent event) {
        ProxiedPlayer player = event.getPlayer();
        UUID playerId = player.getUniqueId();
        loggedInPlayers.remove(playerId);
        Long kickedAt = recentKicks.remove(playerId);
        boolean wasRecentlyKicked =
                kickedAt != null && (clock.getAsLong() - kickedAt.longValue()) <= KICK_DEDUP_WINDOW_MILLIS;
        if (!(wasRecentlyKicked && relay.suppressLeaveOnKick())) {
            relay.playerLeave(player.getName(), currentServerName(player));
        }
        relay.pushStatus(statusSnapshotAfterDisconnect(playerId));
    }

    private void pruneExpiredKicks(long now) {
        if (recentKicks.size() <= 64) {
            return;
        }
        recentKicks.entrySet().removeIf(entry -> (now - entry.getValue().longValue()) > KICK_DEDUP_WINDOW_MILLIS);
    }

    private static String extractKickReason(ServerKickEvent event) {
        BaseComponent reasonComponent = event.getReason();
        if (reasonComponent == null) {
            return "";
        }
        String raw = reasonComponent.toPlainText();
        if (raw == null) {
            return "";
        }
        return LEGACY_COLOR.matcher(raw).replaceAll("").trim();
    }

    private static String serverInfoName(ServerInfo info) {
        if (info == null) {
            return null;
        }
        String name = info.getName();
        return name != null && !name.isEmpty() ? name : null;
    }

    private static String currentServerName(ProxiedPlayer player) {
        Server server = player.getServer();
        if (server == null) {
            return null;
        }
        return serverInfoName(server.getInfo());
    }

    static StatusBody captureStatus(Plugin plugin) {
        return captureStatus(plugin.getProxy());
    }

    static StatusBody captureStatus(ProxyServer proxy) {
        Collection<ProxiedPlayer> online = proxy.getPlayers();
        List<String> playerNames = new ArrayList<>(online.size());
        for (ProxiedPlayer player : online) {
            String name = player.getName();
            if (name != null && !name.isEmpty()) {
                playerNames.add(name);
            }
        }
        return new StatusBody(0.0, playerNames.size(), BridgeRuntime.uptimeSeconds(), playerNames);
    }

    private StatusBody statusSnapshot() {
        return captureStatus(proxy);
    }

    private StatusBody statusSnapshotAfterDisconnect(UUID leavingId) {
        Collection<ProxiedPlayer> online = proxy.getPlayers();
        List<UUID> onlineIds = new ArrayList<>(online.size());
        List<String> playerNames = new ArrayList<>(online.size());
        for (ProxiedPlayer player : online) {
            onlineIds.add(player.getUniqueId());
            if (!leavingId.equals(player.getUniqueId())) {
                String name = player.getName();
                if (name != null && !name.isEmpty()) {
                    playerNames.add(name);
                }
            }
        }
        return new StatusBody(
                0.0, StatusCounts.countExcluding(onlineIds, leavingId), BridgeRuntime.uptimeSeconds(), playerNames);
    }
}
