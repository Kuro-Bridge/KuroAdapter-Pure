package com.kurobridge.pure.velocity;

import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.proxy.ConsoleCommandSource;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

final class VelocityTestStubs {

    private VelocityTestStubs() {}

    static CommandSource commandSource(Set<String> permissions, List<String> receivedMessages) {
        return (CommandSource) Proxy.newProxyInstance(
                CommandSource.class.getClassLoader(),
                new Class<?>[] {CommandSource.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "hasPermission" -> {
                        String perm = (String) args[0];
                        yield permissions.contains("*") || permissions.contains(perm);
                    }
                    case "sendMessage" -> {
                        for (Object arg : args) {
                            if (arg instanceof Component component) {
                                receivedMessages.add(
                                        PlainTextComponentSerializer.plainText().serialize(component));
                                break;
                            }
                        }
                        yield null;
                    }
                    default -> null;
                });
    }

    static ConsoleCommandSource consoleSource(Set<String> permissions) {
        return (ConsoleCommandSource) Proxy.newProxyInstance(
                ConsoleCommandSource.class.getClassLoader(),
                new Class<?>[] {ConsoleCommandSource.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "hasPermission" -> {
                        String perm = (String) args[0];
                        yield permissions.contains("*") || permissions.contains(perm);
                    }
                    default -> null;
                });
    }

    static SimpleCommand.Invocation invocation(CommandSource source, String... arguments) {
        return (SimpleCommand.Invocation) Proxy.newProxyInstance(
                SimpleCommand.Invocation.class.getClassLoader(),
                new Class<?>[] {SimpleCommand.Invocation.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "source" -> source;
                    case "arguments" -> arguments;
                    case "alias" -> "kurobridge";
                    default -> null;
                });
    }

    static RegisteredServer registeredServer(String name) {
        ServerInfo info = new ServerInfo(name, InetSocketAddress.createUnresolved("127.0.0.1", 25565));
        return (RegisteredServer) Proxy.newProxyInstance(
                RegisteredServer.class.getClassLoader(),
                new Class<?>[] {RegisteredServer.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getServerInfo" -> info;
                    case "getPlayersConnected" -> List.of();
                    case "toString" -> "RegisteredServer(" + name + ")";
                    case "hashCode" -> name.hashCode();
                    case "equals" -> proxy == args[0];
                    default -> null;
                });
    }

    static Player player(
            UUID uuid, String username, String currentServerName, Set<String> permissions, List<String> messages) {
        RegisteredServer server = currentServerName == null ? null : registeredServer(currentServerName);
        ServerConnection connection = server == null
                ? null
                : (ServerConnection) Proxy.newProxyInstance(
                        ServerConnection.class.getClassLoader(),
                        new Class<?>[] {ServerConnection.class},
                        (proxy, method, args) -> switch (method.getName()) {
                            case "getServer" -> server;
                            case "getServerInfo" -> server.getServerInfo();
                            case "getPreviousServer" -> Optional.empty();
                            default -> null;
                        });
        return (Player) Proxy.newProxyInstance(
                Player.class.getClassLoader(),
                new Class<?>[] {Player.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> uuid;
                    case "getUsername" -> username;
                    case "getCurrentServer" -> Optional.ofNullable(connection);
                    case "hasPermission" -> {
                        String perm = (String) args[0];
                        yield permissions.contains("*") || permissions.contains(perm);
                    }
                    case "sendMessage" -> {
                        if (messages != null) {
                            for (Object arg : args) {
                                if (arg instanceof Component component) {
                                    messages.add(PlainTextComponentSerializer.plainText()
                                            .serialize(component));
                                    break;
                                }
                            }
                        }
                        yield null;
                    }
                    case "toString" -> "Player(" + username + ")";
                    case "hashCode" -> uuid.hashCode();
                    case "equals" -> proxy == args[0];
                    default -> null;
                });
    }

    static ProxyServer proxyServer(
            List<Player> onlinePlayers,
            boolean hasWhitelistCommand,
            BiFunction<CommandSource, String, CompletableFuture<Boolean>> commandHandler) {
        ConsoleCommandSource console = consoleSource(Set.of("*"));
        CommandManager commandManager = (CommandManager) Proxy.newProxyInstance(
                CommandManager.class.getClassLoader(),
                new Class<?>[] {CommandManager.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "hasCommand" -> hasWhitelistCommand && "whitelist".equalsIgnoreCase((String) args[0]);
                    case "executeAsync" -> commandHandler.apply((CommandSource) args[0], (String) args[1]);
                    default -> null;
                });
        return (ProxyServer) Proxy.newProxyInstance(
                ProxyServer.class.getClassLoader(),
                new Class<?>[] {ProxyServer.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getAllPlayers" -> new ArrayList<>(onlinePlayers);
                    case "getPlayerCount" -> onlinePlayers.size();
                    case "getCommandManager" -> commandManager;
                    case "getConsoleCommandSource" -> console;
                    default -> null;
                });
    }
}
