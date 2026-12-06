// Velocity 3.x 事件桥接：玩家聊天 / 进服 / 跨服切换 / 踢出退服去重 + status 快照（代理端无死亡事件）
package com.kurobridge.pure.velocity;

import com.kurobridge.pure.core.business.BridgeRelay;
import com.kurobridge.pure.core.business.BridgeRuntime;
import com.kurobridge.pure.core.protocol.message.StatusBody;
import com.kurobridge.pure.core.server.StatusCounts;
import com.velocitypowered.api.event.PostOrder;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import com.velocitypowered.api.event.player.KickedFromServerEvent;
import com.velocitypowered.api.event.player.PlayerChatEvent;
import com.velocitypowered.api.event.player.ServerConnectedEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/**
 * Velocity 代理端事件监听（无死亡事件，不发 {@code death}）：
 *
 * <ul>
 *   <li>{@link PlayerChatEvent}：仅转发允许发送且非 {@code /} 命令的 {@link Player} 发言并附带子服名；</li>
 *   <li>{@link PostLoginEvent}：记录已登录玩家并上报 {@code join} + status 快照（{@code tps = 0.0} + 在线数 + JVM uptime）；</li>
 *   <li>{@link ServerConnectedEvent}：非首次连接时上报 {@code server_switch}；</li>
 *   <li>{@link KickedFromServerEvent}（{@link PostOrder#LAST}）：仅当玩家已登录且最终结果为
 *       {@link KickedFromServerEvent.DisconnectPlayer}（踢出代理而非转入 fallback 子服）时，提取纯文本原因上报
 *       {@code kick} 并记入 5 秒去重窗口；</li>
 *   <li>{@link DisconnectEvent}：移除已登录状态并消费踢出标记；若处于 5 秒去重窗口且开启
 *       {@code suppressLeaveOnKick}，则抑制重复 {@code leave}，同时仍按 {@link StatusCounts#countExcluding} 推送退出后真实在线数。</li>
 * </ul>
 *
 * <p><strong>已知代理端客观边界</strong>：若代理端插件直接调用 {@link Player#disconnect(Component)}
 * 强制断开玩家（不触发 {@link KickedFromServerEvent}），代理层无法区分踢出与普通断线，仍会按 {@code leave} 上报。
 */
final class VelocityEventListener {

    static final long KICK_DEDUP_WINDOW_MILLIS = 5_000L;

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

    VelocityEventListener(ProxyServer proxy, BridgeRelay relay) {
        this(proxy, RelaySink.from(relay), System::currentTimeMillis);
    }

    VelocityEventListener(ProxyServer proxy, RelaySink relay, LongSupplier clock) {
        this.proxy = Objects.requireNonNull(proxy, "proxy");
        this.relay = Objects.requireNonNull(relay, "relay");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Subscribe
    public void onPlayerChat(PlayerChatEvent event) {
        if (!event.getResult().isAllowed()) {
            return;
        }
        String message = event.getMessage();
        if (message == null || message.startsWith("/")) {
            return;
        }
        Player player = event.getPlayer();
        relay.gameChat(player.getUsername(), message, currentServerName(player));
    }

    @Subscribe
    public void onPostLogin(PostLoginEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();
        loggedInPlayers.add(playerId);
        recentKicks.remove(playerId);
        relay.playerJoin(player.getUsername(), currentServerName(player));
        relay.pushStatus(statusSnapshot());
    }

    @Subscribe
    public void onServerConnected(ServerConnectedEvent event) {
        Optional<RegisteredServer> previous = event.getPreviousServer();
        if (!previous.isPresent()) {
            return;
        }
        String fromServer = previous.get().getServerInfo().getName();
        String toServer = event.getServer().getServerInfo().getName();
        if (fromServer != null && toServer != null && !fromServer.equals(toServer)) {
            relay.serverSwitch(event.getPlayer().getUsername(), fromServer, toServer);
        }
    }

    @SuppressWarnings("deprecation") // order() 在 Velocity 3.4+ 标弃用；保留 PostOrder.LAST 兼容 3.x 全版本
    @Subscribe(order = PostOrder.LAST)
    public void onKickedFromServer(KickedFromServerEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();
        if (!loggedInPlayers.contains(playerId)) {
            return;
        }
        if (!(event.getResult() instanceof KickedFromServerEvent.DisconnectPlayer disconnectResult)) {
            return;
        }

        long now = clock.getAsLong();
        recentKicks.put(playerId, now);
        pruneExpiredKicks(now);

        String reason = extractKickReason(disconnectResult, event);
        String serverName = serverInfoName(event.getServer());
        if (serverName == null) {
            serverName = currentServerName(player);
        }
        relay.playerKick(player.getUsername(), reason, null, serverName);
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();
        loggedInPlayers.remove(playerId);
        Long kickedAt = recentKicks.remove(playerId);
        if (event.getLoginStatus() != DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN) {
            return;
        }
        boolean wasRecentlyKicked =
                kickedAt != null && (clock.getAsLong() - kickedAt.longValue()) <= KICK_DEDUP_WINDOW_MILLIS;
        if (!(wasRecentlyKicked && relay.suppressLeaveOnKick())) {
            relay.playerLeave(player.getUsername(), currentServerName(player));
        }
        relay.pushStatus(statusSnapshotAfterDisconnect(playerId));
    }

    private void pruneExpiredKicks(long now) {
        if (recentKicks.size() <= 64) {
            return;
        }
        recentKicks.entrySet().removeIf(entry -> (now - entry.getValue().longValue()) > KICK_DEDUP_WINDOW_MILLIS);
    }

    private static String extractKickReason(
            KickedFromServerEvent.DisconnectPlayer disconnectResult, KickedFromServerEvent event) {
        Component reasonComponent = disconnectResult.getReasonComponent();
        if (reasonComponent != null) {
            String plain = PlainTextComponentSerializer.plainText()
                    .serialize(reasonComponent)
                    .trim();
            if (!plain.isEmpty()) {
                return plain;
            }
        }
        Optional<Component> serverKickReason = event.getServerKickReason();
        if (serverKickReason.isPresent()) {
            return PlainTextComponentSerializer.plainText()
                    .serialize(serverKickReason.get())
                    .trim();
        }
        return "";
    }

    private static String serverInfoName(RegisteredServer server) {
        if (server == null || server.getServerInfo() == null) {
            return null;
        }
        String name = server.getServerInfo().getName();
        return name != null && !name.isEmpty() ? name : null;
    }

    private static String currentServerName(Player player) {
        return player.getCurrentServer()
                .map(connection -> connection.getServerInfo().getName())
                .filter(name -> name != null && !name.isEmpty())
                .orElse(null);
    }

    static StatusBody captureStatus(ProxyServer proxy) {
        Collection<Player> online = proxy.getAllPlayers();
        List<String> playerNames = new ArrayList<>(online.size());
        for (Player player : online) {
            String name = player.getUsername();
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
        Collection<Player> online = proxy.getAllPlayers();
        List<UUID> onlineIds = new ArrayList<>(online.size());
        List<String> playerNames = new ArrayList<>(online.size());
        for (Player player : online) {
            onlineIds.add(player.getUniqueId());
            if (!leavingId.equals(player.getUniqueId())) {
                String name = player.getUsername();
                if (name != null && !name.isEmpty()) {
                    playerNames.add(name);
                }
            }
        }
        return new StatusBody(
                0.0, StatusCounts.countExcluding(onlineIds, leavingId), BridgeRuntime.uptimeSeconds(), playerNames);
    }
}
