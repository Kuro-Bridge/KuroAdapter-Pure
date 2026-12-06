// :plugins:velocity 插件主类：生命周期装配（复用 :core BridgeRuntime → 监听器/命令注册）
package com.kurobridge.pure.velocity;

import com.google.inject.Inject;
import com.kurobridge.pure.core.business.BridgeRelay;
import com.kurobridge.pure.core.business.BridgeRuntime;
import com.kurobridge.pure.core.business.ConfigException;
import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.command.CommandMeta;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.PluginContainer;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.ProxyServer;
import java.nio.file.Path;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.slf4j.Logger;

/**
 * KuroBridgePure Velocity 3.x 插件入口（零协议逻辑，不引用任何 Bukkit/Bungee 类）。
 *
 * <p>清单由显式 {@code velocity-plugin.json} 声明（版本号通过 Gradle {@code processResources}
 * 自动展开）。生命周期与配置引导/reload 协调全部复用 {@code :core} 的 {@link BridgeRuntime}。
 */
public final class KuroBridgeVelocityPlugin {

    private static final LegacyComponentSerializer LEGACY_SERIALIZER = LegacyComponentSerializer.builder()
            .character('\u00A7')
            .hexColors()
            .useUnusualXRepeatedCharacterHexFormat()
            .build();

    private final ProxyServer proxy;
    private final Logger logger;
    private final Path dataDirectory;
    private final String pluginVersion;

    private BridgeRuntime runtime;
    private VelocityWhitelistGateway whitelistGateway;

    @Inject
    public KuroBridgeVelocityPlugin(
            ProxyServer proxy, Logger logger, @DataDirectory Path dataDirectory, PluginContainer container) {
        this.proxy = proxy;
        this.logger = logger;
        this.dataDirectory = dataDirectory;
        this.pluginVersion = container.getDescription().getVersion().orElse("unknown");
    }

    @Subscribe
    public void onProxyInitialization(ProxyInitializeEvent event) {
        registerKurobridgeCommand();

        VelocityKbLogger kbLogger = new VelocityKbLogger(logger);
        VelocityCommandDispatcher commandDispatcher = new VelocityCommandDispatcher(proxy, logger);
        VelocityWhitelistGateway gateway = new VelocityWhitelistGateway(proxy, commandDispatcher);
        BridgeRuntime bridgeRuntime = new BridgeRuntime(dataDirectory, pluginVersion, kbLogger);

        BridgeRelay relay;
        try {
            relay = bridgeRuntime.start(
                    new VelocityBusinessScheduler(this, proxy, logger),
                    this::broadcastFormatted,
                    commandDispatcher::execute,
                    () -> VelocityEventListener.captureStatus(proxy),
                    gateway);
        } catch (ConfigException invalid) {
            logger.error(invalid.getMessage(), invalid);
            return;
        } catch (RuntimeException startupFailed) {
            logger.error("KuroBridgePure 启动失败：{}", startupFailed.getMessage(), startupFailed);
            return;
        }

        this.runtime = bridgeRuntime;
        this.whitelistGateway = gateway;
        proxy.getEventManager().register(this, new VelocityEventListener(proxy, relay));
    }

    @Subscribe
    public void onProxyShutdown(ProxyShutdownEvent event) {
        if (runtime != null) {
            runtime.shutdown();
            runtime = null;
        }
        whitelistGateway = null;
    }

    /** 代理端白名单网关（结构化调用位）。 */
    public VelocityWhitelistGateway whitelistGateway() {
        return whitelistGateway;
    }

    /** /kurobridge reload：委托给 {@link BridgeRuntime#reload}。 */
    void performReload(Consumer<String> feedback) {
        BridgeRuntime current = runtime;
        if (current == null) {
            feedback.accept("KuroBridgePure 未启用（配置非法或启动失败），无法重载");
            return;
        }
        current.reload(feedback);
    }

    /** 受控的系统/插件广播桥接入口（自定义 source 与 level：info/warn/error）。 */
    public boolean broadcastToPlatform(String message, String source, String level) {
        BridgeRuntime current = runtime;
        BridgeRelay currentRelay = current == null ? null : current.relay();
        if (currentRelay == null || message == null || message.trim().isEmpty()) {
            return false;
        }
        currentRelay.systemBroadcast(message.trim(), source, level);
        return true;
    }

    private void registerKurobridgeCommand() {
        CommandManager commandManager = proxy.getCommandManager();
        CommandMeta meta = commandManager.metaBuilder("kurobridge").plugin(this).build();
        commandManager.register(meta, new VelocityKurobridgeCommand(this));
    }

    private void broadcastFormatted(String message) {
        if (message == null || message.indexOf('\u00A7') < 0) {
            proxy.sendMessage(Component.text(message == null ? "" : message));
            return;
        }
        proxy.sendMessage(LEGACY_SERIALIZER.deserialize(message));
    }
}
