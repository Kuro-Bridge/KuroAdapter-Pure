// NeoForge 档位 1 主入口（1.21.1 ~ 1.21.11）：生命周期、事件总线监听与 /kurobridge reload 命令
package com.kurobridge.pure.mod.neoforge;

import com.kurobridge.pure.core.server.KbLogger;
import com.kurobridge.pure.mod.common.ModBridge;
import com.kurobridge.pure.mod.common.ReflectiveCompat;
import com.kurobridge.pure.mod.common.Slf4jKbLogger;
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

    private final String modVersion;
    private volatile ModBridge bridge;

    public KuroBridgeNeoForgeMod(ModContainer container) {
        this.modVersion = container.getModInfo().getVersion().toString();
        NeoForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void onServerStarted(ServerStartedEvent event) {
        ModBridge nextBridge = new ModBridge(new NeoForgeModPlatform(event.getServer(), modVersion, LOGGER));
        nextBridge.start();
        this.bridge = nextBridge;
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        ModBridge current = this.bridge;
        this.bridge = null;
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
            current.onPlayerJoin(player.getScoreboardName());
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        ModBridge current = this.bridge;
        if (current != null && event.getEntity() instanceof ServerPlayer player) {
            current.onPlayerLeave(player.getScoreboardName(), player.getUUID());
        }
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
        event.addNodes(RELOAD_PERMISSION_NODE);
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher()
                .register(Commands.literal("kurobridge")
                        .requires(KuroBridgeNeoForgeMod::canReload)
                        .executes(context -> {
                            context.getSource().sendSuccess(() -> Component.literal(ModBridge.COMMAND_USAGE), false);
                            return 1;
                        })
                        .then(Commands.literal("reload").executes(context -> {
                            CommandSourceStack source = context.getSource();
                            ModBridge current = this.bridge;
                            if (current == null) {
                                source.sendSuccess(() -> Component.literal(ModBridge.NOT_RUNNING_MESSAGE), false);
                                return 0;
                            }
                            current.reload(line -> source.sendSuccess(() -> Component.literal(line), false));
                            return 1;
                        })));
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
        try {
            return source.hasPermission(ModBridge.RELOAD_OP_LEVEL);
        } catch (NoSuchMethodError removedIn12111) {
            return ReflectiveCompat.hasPermissionLevelFallback(source, false, ModBridge.RELOAD_OP_LEVEL);
        }
    }
}
