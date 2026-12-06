// NeoForge 档位 1 主入口（1.21.1 ~ 1.21.11）：生命周期、事件总线监听与 /kurobridge reload 命令
package com.kurobridge.pure.mod.neoforge;

import com.kurobridge.pure.core.server.KbLogger;
import com.kurobridge.pure.mod.common.ModBridge;
import com.kurobridge.pure.mod.common.ReflectiveCompat;
import com.kurobridge.pure.mod.common.Slf4jKbLogger;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.Optional;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;
import org.slf4j.LoggerFactory;

/**
 * KuroAdapter-Pure NeoForge 入口（档位 1：MC 1.21.1 ~ 1.21.11 通用包）。
 *
 * <p>复用 {@link ModBridge} 与 {@code :core}，事件与命令行为完全对齐插件端与 Fabric 端。
 */
@Mod(KuroBridgeNeoForgeMod.MOD_ID)
public final class KuroBridgeNeoForgeMod {

    public static final String MOD_ID = "kurobridge_pure";

    private static final KbLogger LOGGER = new Slf4jKbLogger(LoggerFactory.getLogger("KuroBridgePure"));

    private static final PermissionNode<Boolean> RELOAD_PERMISSION_NODE =
            new PermissionNode<>(MOD_ID, "reload", PermissionTypes.BOOLEAN, (player, uuid, context) -> false);

    private static final PermissionNode<Boolean> BROADCAST_PERMISSION_NODE =
            new PermissionNode<>(MOD_ID, "broadcast", PermissionTypes.BOOLEAN, (player, uuid, context) -> false);

    private static volatile ModBridge activeBridge;

    private final String modVersion;
    private volatile ModBridge bridge;

    public KuroBridgeNeoForgeMod(ModContainer container) {
        this.modVersion = container.getModInfo().getVersion().toString();
        NeoForge.EVENT_BUS.register(this);
    }

    /** 返回当前运行中的桥接实例（供 Mixin 调用；未启动或停止后为 {@code null}）。 */
    public static ModBridge activeBridge() {
        return activeBridge;
    }

    @SubscribeEvent
    public void onServerStarted(ServerStartedEvent event) {
        ModBridge nextBridge = new ModBridge(new NeoForgeModPlatform(event.getServer(), modVersion, LOGGER));
        nextBridge.start();
        this.bridge = nextBridge;
        activeBridge = nextBridge;
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        ModBridge current = this.bridge;
        this.bridge = null;
        activeBridge = null;
        if (current != null) {
            current.stop();
        }
    }

    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post event) {
        ModBridge current = this.bridge;
        if (current != null) {
            current.onServerTick();
        }
    }

    @SubscribeEvent
    public void onServerChat(ServerChatEvent event) {
        ModBridge current = this.bridge;
        if (current != null && event.getPlayer() != null) {
            current.onPlayerChat(event.getPlayer().getScoreboardName(), event.getRawText());
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        ModBridge current = this.bridge;
        if (current != null && event.getEntity() instanceof ServerPlayer player) {
            current.onPlayerJoin(player.getScoreboardName(), player.getUUID());
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        ModBridge current = this.bridge;
        if (current != null && event.getEntity() instanceof ServerPlayer player) {
            current.onPlayerLeave(player.getScoreboardName(), player.getUUID());
        }
    }

    @SubscribeEvent
    public void onAdvancementEarn(AdvancementEvent.AdvancementEarnEvent event) {
        ModBridge current = this.bridge;
        if (current == null || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        AdvancementHolder holder = event.getAdvancement();
        if (holder == null) {
            return;
        }
        Optional<DisplayInfo> displayOpt = holder.value().display();
        if (displayOpt.isEmpty()) {
            return;
        }
        DisplayInfo display = displayOpt.get();
        if (!display.shouldAnnounceChat()) {
            return;
        }
        String title = display.getTitle() == null ? "" : display.getTitle().getString();
        String frameType = display.getType() == null ? null : display.getType().getSerializedName();
        current.onPlayerAdvancement(player.getScoreboardName(), holder.id().toString(), title, frameType);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onLivingDeath(LivingDeathEvent event) {
        if (event.isCanceled()) {
            return;
        }
        ModBridge current = this.bridge;
        if (current != null && event.getEntity() instanceof ServerPlayer player) {
            Component deathMessage = player.getCombatTracker().getDeathMessage();
            current.onPlayerDeath(player.getScoreboardName(), deathMessage == null ? "" : deathMessage.getString());
        }
    }

    @SubscribeEvent
    public void onGatherPermissions(PermissionGatherEvent.Nodes event) {
        event.addNodes(RELOAD_PERMISSION_NODE, BROADCAST_PERMISSION_NODE);
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher()
                .register(Commands.literal("kurobridge")
                        .requires(source -> canReload(source) || canBroadcast(source))
                        .executes(context -> {
                            context.getSource().sendSuccess(() -> Component.literal(ModBridge.COMMAND_USAGE), false);
                            return 1;
                        })
                        .then(Commands.literal("reload")
                                .requires(KuroBridgeNeoForgeMod::canReload)
                                .executes(context -> {
                                    CommandSourceStack source = context.getSource();
                                    ModBridge current = this.bridge;
                                    if (current == null) {
                                        source.sendSuccess(
                                                () -> Component.literal(ModBridge.NOT_RUNNING_MESSAGE), false);
                                        return 0;
                                    }
                                    current.reload(line -> source.sendSuccess(() -> Component.literal(line), false));
                                    return 1;
                                }))
                        .then(Commands.literal("broadcast")
                                .requires(KuroBridgeNeoForgeMod::canBroadcast)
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
                                                        () -> Component.literal(
                                                                ModBridge.BROADCAST_NOT_RUNNING_MESSAGE),
                                                        false);
                                                return 0;
                                            }
                                            if (current.broadcast(message, source.getTextName(), "info")) {
                                                source.sendSuccess(
                                                        () -> Component.literal(ModBridge.BROADCAST_SENT_MESSAGE),
                                                        false);
                                                return 1;
                                            }
                                            source.sendSuccess(
                                                    () -> Component.literal(ModBridge.BROADCAST_NOT_RUNNING_MESSAGE),
                                                    false);
                                            return 0;
                                        }))));
    }

    private static boolean canReload(CommandSourceStack source) {
        if (source.getEntity() == null) {
            return true;
        }
        if (source.getEntity() instanceof ServerPlayer player) {
            try {
                if (Boolean.TRUE.equals(PermissionAPI.getPermission(player, RELOAD_PERMISSION_NODE))) {
                    return true;
                }
            } catch (RuntimeException ignored) {
                // 权限处理器未就绪时回退 OP 等级判定
            }
        }
        return hasOpLevel(source, ModBridge.RELOAD_OP_LEVEL);
    }

    private static boolean canBroadcast(CommandSourceStack source) {
        if (source.getEntity() == null) {
            return true;
        }
        if (source.getEntity() instanceof ServerPlayer player) {
            try {
                if (Boolean.TRUE.equals(PermissionAPI.getPermission(player, BROADCAST_PERMISSION_NODE))
                        || Boolean.TRUE.equals(PermissionAPI.getPermission(player, RELOAD_PERMISSION_NODE))) {
                    return true;
                }
            } catch (RuntimeException ignored) {
                // 权限处理器未就绪时回退 OP 等级判定
            }
        }
        return hasOpLevel(source, ModBridge.BROADCAST_OP_LEVEL);
    }

    private static boolean hasOpLevel(CommandSourceStack source, int level) {
        try {
            return source.hasPermission(level);
        } catch (NoSuchMethodError removedIn12111) {
            return ReflectiveCompat.hasPermissionLevelFallback(source, false, level);
        }
    }
}
