// Fabric 档位 1 主入口（1.20.1 ~ 1.21.11）：生命周期、聊天/进退服/死亡事件与 /kurobridge reload 命令
package com.kurobridge.pure.mod.fabric;

import com.kurobridge.pure.core.server.KbLogger;
import com.kurobridge.pure.mod.common.ModBridge;
import com.kurobridge.pure.mod.common.ReflectiveCompat;
import com.kurobridge.pure.mod.common.Slf4jKbLogger;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.LoggerFactory;

/**
 * KuroAdapter-Pure Fabric 入口（档位 1：1.20.1 ~ 1.21.11 Intermediary 通用包）。
 *
 * <p>零协议与业务重复实现：所有生命周期、配置引导、WS 服务端、频道绑定、管理员鉴权与 TPS 采样均委托给
 * {@link ModBridge} 与 {@code :core}。
 */
public final class KuroBridgeFabricMod implements ModInitializer {

    public static final String MOD_ID = "kurobridge-pure";

    private static final KbLogger LOGGER = new Slf4jKbLogger(LoggerFactory.getLogger("KuroBridgePure"));
    private static volatile ModBridge activeBridge;

    private final Map<UUID, String> pendingDeathMessages = new ConcurrentHashMap<>();
    private volatile ModBridge bridge;

    /** 返回当前运行中的桥接实例（供 Mixin 调用；未启动或停止后为 {@code null}）。 */
    public static ModBridge activeBridge() {
        return activeBridge;
    }

    @Override
    public void onInitialize() {
        registerLifecycleEvents();
        registerGameEvents();
        registerCommands();
    }

    private void registerLifecycleEvents() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            pendingDeathMessages.clear();
            ModBridge nextBridge = new ModBridge(new FabricModPlatform(server, resolveModVersion(), LOGGER));
            nextBridge.start();
            this.bridge = nextBridge;
            activeBridge = nextBridge;
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            pendingDeathMessages.clear();
            ModBridge current = this.bridge;
            this.bridge = null;
            activeBridge = null;
            if (current != null) {
                current.stop();
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ModBridge current = this.bridge;
            if (current != null) {
                current.onServerTick();
            }
        });
    }

    private void registerGameEvents() {
        ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) -> {
            ModBridge current = this.bridge;
            if (current != null && sender != null && message != null) {
                current.onPlayerChat(sender.getScoreboardName(), message.signedContent());
            }
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ModBridge current = this.bridge;
            if (current != null && handler != null && handler.getPlayer() != null) {
                ServerPlayer player = handler.getPlayer();
                current.onPlayerJoin(player.getScoreboardName(), player.getUUID());
            }
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            if (handler == null || handler.getPlayer() == null) {
                return;
            }
            ServerPlayer player = handler.getPlayer();
            pendingDeathMessages.remove(player.getUUID());
            ModBridge current = this.bridge;
            if (current != null) {
                current.onPlayerLeave(player.getScoreboardName(), player.getUUID());
            }
        });

        // 在 ALLOW_DEATH 阶段预先抓取 CombatTracker 死亡消息（ServerPlayer.die 尾部 recheckStatus 可能清空）
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, damageSource, damageAmount) -> {
            if (entity instanceof ServerPlayer player) {
                Component deathMessage = player.getCombatTracker().getDeathMessage();
                pendingDeathMessages.put(player.getUUID(), deathMessage == null ? "" : deathMessage.getString());
            }
            return true;
        });

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) -> {
            if (!(entity instanceof ServerPlayer player)) {
                return;
            }
            String rawMessage = pendingDeathMessages.remove(player.getUUID());
            if (rawMessage == null) {
                Component fallback = player.getCombatTracker().getDeathMessage();
                rawMessage = fallback == null ? "" : fallback.getString();
            }
            ModBridge current = this.bridge;
            if (current != null) {
                current.onPlayerDeath(player.getScoreboardName(), rawMessage);
            }
        });
    }

    private void registerCommands() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            dispatcher.register(Commands.literal("kurobridge")
                    .requires(source -> canReload(source) || canBroadcast(source))
                    .executes(context -> {
                        context.getSource().sendSuccess(() -> Component.literal(ModBridge.COMMAND_USAGE), false);
                        return 1;
                    })
                    .then(Commands.literal("reload")
                            .requires(KuroBridgeFabricMod::canReload)
                            .executes(context -> {
                                CommandSourceStack source = context.getSource();
                                ModBridge current = this.bridge;
                                if (current == null) {
                                    source.sendSuccess(() -> Component.literal(ModBridge.NOT_RUNNING_MESSAGE), false);
                                    return 0;
                                }
                                current.reload(line -> source.sendSuccess(() -> Component.literal(line), false));
                                return 1;
                            }))
                    .then(Commands.literal("broadcast")
                            .requires(KuroBridgeFabricMod::canBroadcast)
                            .executes(context -> {
                                context.getSource()
                                        .sendSuccess(() -> Component.literal(ModBridge.BROADCAST_USAGE), false);
                                return 0;
                            })
                            .then(Commands.argument("message", StringArgumentType.greedyString())
                                    .executes(context -> {
                                        CommandSourceStack source = context.getSource();
                                        String message = StringArgumentType.getString(context, "message")
                                                .trim();
                                        if (message.isEmpty()) {
                                            source.sendSuccess(
                                                    () -> Component.literal(ModBridge.BROADCAST_USAGE), false);
                                            return 0;
                                        }
                                        ModBridge current = this.bridge;
                                        if (current == null) {
                                            source.sendSuccess(
                                                    () -> Component.literal(ModBridge.BROADCAST_NOT_RUNNING_MESSAGE),
                                                    false);
                                            return 0;
                                        }
                                        if (current.broadcast(message, source.getTextName(), "info")) {
                                            source.sendSuccess(
                                                    () -> Component.literal(ModBridge.BROADCAST_SENT_MESSAGE), false);
                                            return 1;
                                        }
                                        source.sendSuccess(
                                                () -> Component.literal(ModBridge.BROADCAST_NOT_RUNNING_MESSAGE),
                                                false);
                                        return 0;
                                    }))));
        });
    }

    private static boolean canReload(CommandSourceStack source) {
        Optional<Boolean> permissionApi = ReflectiveCompat.checkOptionalFabricPermission(
                source, ModBridge.RELOAD_PERMISSION, ModBridge.RELOAD_OP_LEVEL);
        if (permissionApi.isPresent()) {
            return permissionApi.get();
        }
        return hasOpLevel(source, ModBridge.RELOAD_OP_LEVEL);
    }

    private static boolean canBroadcast(CommandSourceStack source) {
        Optional<Boolean> broadcastPerm = ReflectiveCompat.checkOptionalFabricPermission(
                source, ModBridge.BROADCAST_PERMISSION, ModBridge.BROADCAST_OP_LEVEL);
        if (broadcastPerm.isPresent() && broadcastPerm.get()) {
            return true;
        }
        Optional<Boolean> reloadPerm = ReflectiveCompat.checkOptionalFabricPermission(
                source, ModBridge.RELOAD_PERMISSION, ModBridge.RELOAD_OP_LEVEL);
        if (reloadPerm.isPresent() && reloadPerm.get()) {
            return true;
        }
        if (broadcastPerm.isPresent() || reloadPerm.isPresent()) {
            return false;
        }
        return hasOpLevel(source, ModBridge.BROADCAST_OP_LEVEL);
    }

    private static boolean hasOpLevel(CommandSourceStack source, int level) {
        if (source.getEntity() == null) {
            return true;
        }
        try {
            return source.hasPermission(level);
        } catch (NoSuchMethodError removedIn12111) {
            return ReflectiveCompat.hasPermissionLevelFallback(source, false, level);
        }
    }

    private static String resolveModVersion() {
        return FabricLoader.getInstance()
                .getModContainer(MOD_ID)
                .map(container -> container.getMetadata().getVersion().getFriendlyString())
                .orElse("1.0.0");
    }
}
