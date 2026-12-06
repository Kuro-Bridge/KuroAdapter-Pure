// Fabric 档位 1 平台适配（1.20.1 ~ 1.21.11）：实现 ModPlatform，封装主线程投递/广播/在线列表/控制台命令
package com.kurobridge.pure.mod.fabric;

import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import com.kurobridge.pure.core.server.KbLogger;
import com.kurobridge.pure.mod.common.CommandOutputCollector;
import com.kurobridge.pure.mod.common.ModBridge;
import com.kurobridge.pure.mod.common.ModPlatform;
import com.kurobridge.pure.mod.common.ReflectiveCompat;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Fabric 服务端平台实现（基于 Mojmap 编译，经 Loom 重映射至 Intermediary）。 */
final class FabricModPlatform implements ModPlatform {

    private final MinecraftServer server;
    private final String modVersion;
    private final KbLogger logger;

    FabricModPlatform(MinecraftServer server, String modVersion, KbLogger logger) {
        this.server = Objects.requireNonNull(server, "server");
        this.modVersion = Objects.requireNonNull(modVersion, "modVersion");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    @Override
    public Path configDirectory() {
        return FabricLoader.getInstance().getConfigDir().resolve(ModBridge.CONFIG_DIR_NAME);
    }

    @Override
    public String modVersion() {
        return modVersion;
    }

    @Override
    public KbLogger logger() {
        return logger;
    }

    @Override
    public void runOnMainThread(Runnable task) {
        server.execute(task);
    }

    @Override
    public void broadcastPlainText(String message) {
        server.getPlayerList().broadcastSystemMessage(Component.literal(message), false);
    }

    @Override
    public List<UUID> onlinePlayerUuids() {
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        List<UUID> ids = new ArrayList<>(players.size());
        for (ServerPlayer player : players) {
            ids.add(player.getUUID());
        }
        return ids;
    }

    @Override
    public Map<UUID, String> onlinePlayers() {
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        Map<UUID, String> result = new LinkedHashMap<>(players.size());
        for (ServerPlayer player : players) {
            result.put(player.getUUID(), player.getScoreboardName());
        }
        return result;
    }

    @Override
    public CommandResultBody executeConsoleCommand(String command) {
        CommandOutputCollector collector = new CommandOutputCollector();
        CommandSource captureSource = new CommandSource() {
            @Override
            public void sendSystemMessage(Component component) {
                if (component != null) {
                    collector.accept(component.getString());
                }
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        };

        try {
            CommandSourceStack base = server.createCommandSourceStack();
            CommandSourceStack stack =
                    ReflectiveCompat.cloneCommandSourceStack(base, CommandSource.class, captureSource);
            server.getCommands().performPrefixedCommand(stack, command);
            return CommandResultBody.success(collector.lines());
        } catch (RuntimeException executionFailed) {
            logger.error("command 执行异常：" + command, executionFailed);
            return CommandResultBody.failure("命令执行异常：" + executionFailed.getMessage());
        }
    }
}
