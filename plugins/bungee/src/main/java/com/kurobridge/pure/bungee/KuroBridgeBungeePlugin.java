// :plugins:bungee 插件主类：生命周期装配（复用 :core BridgeRuntime → 监听器/命令注册）
package com.kurobridge.pure.bungee;

import com.kurobridge.pure.core.business.BridgeRelay;
import com.kurobridge.pure.core.business.BridgeRuntime;
import com.kurobridge.pure.core.business.ConfigException;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.logging.Level;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.plugin.Plugin;

/**
 * KuroBridgePure BungeeCord / Waterfall 插件入口（零协议逻辑，不引用任何 Bukkit/Velocity 类）。
 *
 * <p>生命周期与配置引导/reload 协调全部复用 {@code :core} 的 {@link BridgeRuntime}：
 * 首启生成 {@code config.jsonc}（旧 {@code config.json} 回退）、空 token fail-fast、
 * 启动与优雅关闭 {@code PureWsServer}。
 */
public final class KuroBridgeBungeePlugin extends Plugin {

    private BridgeRuntime runtime;
    private BungeeWhitelistGateway whitelistGateway;

    @Override
    public void onEnable() {
        getProxy().getPluginManager().registerCommand(this, new BungeeKurobridgeCommand(this));

        BungeeKbLogger logger = new BungeeKbLogger(getLogger());
        BungeeCommandDispatcher commandDispatcher = new BungeeCommandDispatcher(this);
        BungeeWhitelistGateway gateway = new BungeeWhitelistGateway(this, commandDispatcher);
        BridgeRuntime bridgeRuntime =
                new BridgeRuntime(getDataFolder().toPath(), getDescription().getVersion(), logger);

        BridgeRelay relay;
        try {
            relay = bridgeRuntime.start(
                    new BungeeBusinessScheduler(this),
                    this::broadcastFormatted,
                    command -> CompletableFuture.completedFuture(commandDispatcher.execute(command)),
                    () -> BungeeEventListener.captureStatus(this),
                    gateway);
        } catch (ConfigException invalid) {
            getLogger().log(Level.SEVERE, invalid.getMessage(), invalid);
            throw invalid;
        }

        this.runtime = bridgeRuntime;
        this.whitelistGateway = gateway;
        getProxy().getPluginManager().registerListener(this, new BungeeEventListener(this, relay));
    }

    @Override
    public void onDisable() {
        if (runtime != null) {
            runtime.shutdown();
            runtime = null;
        }
        whitelistGateway = null;
    }

    /** 代理端白名单网关（结构化调用位）。 */
    public BungeeWhitelistGateway whitelistGateway() {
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

    @SuppressWarnings("deprecation") // TextComponent.fromLegacyText：跨 BungeeCord/Waterfall 版本解析 § 颜色码与十六进制色
    private void broadcastFormatted(String message) {
        getProxy().broadcast(TextComponent.fromLegacyText(message == null ? "" : message));
    }
}
