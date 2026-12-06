package com.kurobridge.pure.bungee;

import java.io.File;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.ProxyConfig;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.Title;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.config.ServerInfo;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.connection.Server;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.api.plugin.PluginDescription;
import net.md_5.bungee.api.plugin.PluginManager;
import net.md_5.bungee.api.scheduler.TaskScheduler;

final class BungeeTestSupport {

    private BungeeTestSupport() {}

    static final class StubCommandSender implements CommandSender {

        private final String name;
        private final Set<String> permissions;
        final List<String> messages = new ArrayList<>();

        StubCommandSender(String name, Set<String> permissions) {
            this.name = name;
            this.permissions = permissions;
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        @SuppressWarnings("deprecation")
        public void sendMessage(String message) {
            messages.add(message);
        }

        @Override
        @SuppressWarnings("deprecation")
        public void sendMessages(String... messages) {
            if (messages != null) {
                Collections.addAll(this.messages, messages);
            }
        }

        @Override
        public void sendMessage(BaseComponent... message) {
            if (message != null) {
                messages.add(BaseComponent.toPlainText(message));
            }
        }

        @Override
        public void sendMessage(BaseComponent message) {
            if (message != null) {
                messages.add(message.toPlainText());
            }
        }

        @Override
        public Collection<String> getGroups() {
            return List.of();
        }

        @Override
        public void addGroups(String... groups) {}

        @Override
        public void removeGroups(String... groups) {}

        @Override
        public boolean hasPermission(String permission) {
            return permissions.contains("*") || permissions.contains(permission);
        }

        @Override
        public void setPermission(String permission, boolean value) {}

        @Override
        public Collection<String> getPermissions() {
            return permissions;
        }
    }

    static final class StubProxyServer extends ProxyServer {

        final PluginManager pluginManager;
        final CommandSender console;
        final List<ProxiedPlayer> onlinePlayers = new ArrayList<>();
        private final Logger logger = Logger.getLogger("BungeeTest");

        @SuppressWarnings("deprecation")
        private final ProxyConfig config = (ProxyConfig) Proxy.newProxyInstance(
                ProxyConfig.class.getClassLoader(),
                new Class<?>[] {ProxyConfig.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "isLogCommands", "isOnlineMode", "isIpForward" -> false;
                    case "getDisabledCommands" -> List.of();
                    case "getListeners" -> List.of();
                    case "getServers" -> Map.of();
                    case "getTimeout",
                            "getRemotePingCache",
                            "getPlayerLimit",
                            "getServerConnectTimeout",
                            "getRemotePingTimeout",
                            "getThrottle" -> 0;
                    default -> null;
                });

        StubProxyServer(CommandSender console) {
            this.console = console;
            this.pluginManager = new PluginManager(this);
            if (ProxyServer.getInstance() == null) {
                ProxyServer.setInstance(this);
            }
        }

        @Override
        public String getName() {
            return "BungeeTest";
        }

        @Override
        public String getVersion() {
            return "1.20";
        }

        @Override
        public String getTranslation(String name, Object... args) {
            return name;
        }

        @Override
        public Logger getLogger() {
            return logger;
        }

        @Override
        public Collection<ProxiedPlayer> getPlayers() {
            return Collections.unmodifiableList(onlinePlayers);
        }

        @Override
        public ProxiedPlayer getPlayer(String name) {
            return null;
        }

        @Override
        public ProxiedPlayer getPlayer(UUID uuid) {
            return null;
        }

        @Override
        public Map<String, ServerInfo> getServers() {
            return Map.of();
        }

        @Override
        public ServerInfo getServerInfo(String name) {
            return null;
        }

        @Override
        public PluginManager getPluginManager() {
            return pluginManager;
        }

        @Override
        public net.md_5.bungee.api.config.ConfigurationAdapter getConfigurationAdapter() {
            return null;
        }

        @Override
        public void setConfigurationAdapter(net.md_5.bungee.api.config.ConfigurationAdapter adapter) {}

        @Override
        public net.md_5.bungee.api.ReconnectHandler getReconnectHandler() {
            return null;
        }

        @Override
        public void setReconnectHandler(net.md_5.bungee.api.ReconnectHandler handler) {}

        @Override
        public void stop() {}

        @Override
        public void stop(String reason) {}

        @Override
        public void registerChannel(String channel) {}

        @Override
        public void unregisterChannel(String channel) {}

        @Override
        public Collection<String> getChannels() {
            return List.of();
        }

        @Override
        @SuppressWarnings("deprecation")
        public String getGameVersion() {
            return "1.20";
        }

        @Override
        @SuppressWarnings("deprecation")
        public int getProtocolVersion() {
            return 763;
        }

        @Override
        public ServerInfo constructServerInfo(String name, InetSocketAddress address, String motd, boolean restricted) {
            return null;
        }

        @Override
        public ServerInfo constructServerInfo(String name, SocketAddress address, String motd, boolean restricted) {
            return null;
        }

        @Override
        public CommandSender getConsole() {
            return console;
        }

        @Override
        public File getPluginsFolder() {
            return new File(".");
        }

        @Override
        public TaskScheduler getScheduler() {
            return null;
        }

        @Override
        public int getOnlineCount() {
            return onlinePlayers.size();
        }

        @Override
        @SuppressWarnings("deprecation")
        public void broadcast(String message) {}

        @Override
        public void broadcast(BaseComponent... message) {}

        @Override
        public void broadcast(BaseComponent message) {}

        @Override
        public Collection<String> getDisabledCommands() {
            return List.of();
        }

        @Override
        @SuppressWarnings("deprecation")
        public ProxyConfig getConfig() {
            return config;
        }

        @Override
        public Collection<ProxiedPlayer> matchPlayer(String match) {
            return List.of();
        }

        @Override
        public Title createTitle() {
            return null;
        }
    }

    static final class StubPlugin extends Plugin {
        private final ProxyServer proxy;
        private final PluginDescription description =
                new PluginDescription("TestPlugin", "Main", "1.0.0", "Test", Set.of(), Set.of(), null, "", List.of());
        private final Logger logger = Logger.getLogger("StubPlugin");

        StubPlugin(ProxyServer proxy) {
            super(
                    proxy,
                    new PluginDescription(
                            "TestPlugin", "Main", "1.0.0", "Test", Set.of(), Set.of(), null, "", List.of()));
            this.proxy = proxy;
        }

        @Override
        public ProxyServer getProxy() {
            return proxy;
        }

        @Override
        public PluginDescription getDescription() {
            return description;
        }

        @Override
        public Logger getLogger() {
            return logger;
        }
    }

    static ServerInfo serverInfo(String name) {
        return (ServerInfo) Proxy.newProxyInstance(
                ServerInfo.class.getClassLoader(),
                new Class<?>[] {ServerInfo.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getName" -> name;
                    case "getPlayers" -> List.of();
                    case "canAccess", "sendData", "isRestricted" -> false;
                    case "toString" -> "ServerInfo(" + name + ")";
                    case "hashCode" -> name.hashCode();
                    case "equals" -> proxy == args[0];
                    default -> null;
                });
    }

    static ProxiedPlayer player(UUID uuid, String name, String currentServerName) {
        ServerInfo info = currentServerName == null ? null : serverInfo(currentServerName);
        Server server = info == null
                ? null
                : (Server) Proxy.newProxyInstance(
                        Server.class.getClassLoader(),
                        new Class<?>[] {Server.class},
                        (proxy, method, args) -> switch (method.getName()) {
                            case "getInfo" -> info;
                            case "isConnected" -> true;
                            default -> null;
                        });
        return (ProxiedPlayer) Proxy.newProxyInstance(
                ProxiedPlayer.class.getClassLoader(),
                new Class<?>[] {ProxiedPlayer.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> uuid;
                    case "getName" -> name;
                    case "getServer" -> server;
                    case "getPing" -> 0;
                    case "isConnected" -> true;
                    case "hasPermission" -> false;
                    case "getGroups", "getPermissions" -> List.of();
                    case "toString" -> "ProxiedPlayer(" + name + ")";
                    case "hashCode" -> uuid.hashCode();
                    case "equals" -> proxy == args[0];
                    default -> null;
                });
    }
}
