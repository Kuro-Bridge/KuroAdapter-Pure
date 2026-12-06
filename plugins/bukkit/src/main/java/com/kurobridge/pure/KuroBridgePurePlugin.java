// :plugins:bukkit 插件主类：生命周期装配（复用 :core BridgeRuntime → 监听器/命令/TPS 回退注册）
package com.kurobridge.pure;

import com.kurobridge.pure.core.business.BridgeRelay;
import com.kurobridge.pure.core.business.BridgeRuntime;
import com.kurobridge.pure.core.business.ConfigException;
import com.kurobridge.pure.core.business.TpsSampler;
import com.kurobridge.pure.paper.AdvancementListener;
import com.kurobridge.pure.paper.Broadcasts;
import com.kurobridge.pure.paper.BukkitBusinessScheduler;
import com.kurobridge.pure.paper.ChatListener;
import com.kurobridge.pure.paper.Compat;
import com.kurobridge.pure.paper.ConnectionListener;
import com.kurobridge.pure.paper.DeathListener;
import com.kurobridge.pure.paper.KurobridgeCommand;
import com.kurobridge.pure.paper.LegacyChatListener;
import com.kurobridge.pure.paper.PaperCommandDispatcher;
import com.kurobridge.pure.paper.PaperWhitelistGateway;
import com.kurobridge.pure.paper.PluginKbLogger;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * KuroBridgePure Bukkit 系插件入口（Paper / Purpur / Leaves / Spigot / CraftBukkit / Folia）。
 *
 * <p>零协议逻辑——配置引导、WS 服务端、Relay fan-out、管理员鉴权与 reload 全部复用 {@code :core} 的
 * {@link BridgeRuntime}；本类只做 Bukkit/Folia 平台装配与事件/命令桥接。
 */
public final class KuroBridgePurePlugin extends JavaPlugin {

    private BridgeRuntime runtime;
    private PaperWhitelistGateway whitelistGateway;

    @Override
    public void onEnable() {
        registerKurobridgeCommand();

        PluginKbLogger logger = new PluginKbLogger(getLogger());
        PaperCommandDispatcher commandDispatcher = new PaperCommandDispatcher(this);
        PaperWhitelistGateway gateway = new PaperWhitelistGateway(commandDispatcher);
        BridgeRuntime bridgeRuntime = new BridgeRuntime(getDataFolder().toPath(), pluginVersion(), logger);
        TpsSampler fallbackTpsSampler = initFallbackTpsSamplerIfNeeded();

        BridgeRelay relay;
        try {
            relay = bridgeRuntime.start(
                    new BukkitBusinessScheduler(this),
                    Broadcasts::broadcast,
                    command -> CompletableFuture.completedFuture(commandDispatcher.execute(command)),
                    () -> ConnectionListener.captureStatus(fallbackTpsSampler),
                    gateway);
        } catch (ConfigException invalid) {
            // D8 fail-fast：非法配置/生成失败/空 token 不静默降级——SEVERE 后中止启用
            getLogger().log(Level.SEVERE, invalid.getMessage(), invalid);
            throw invalid;
        }

        this.runtime = bridgeRuntime;
        this.whitelistGateway = gateway;

        if (Compat.asyncChatEventPresent()) {
            Bukkit.getPluginManager().registerEvents(new ChatListener(relay), this);
        } else {
            // ADR-038 对齐主仓 universal：1.12.2 ~ 1.18.2 / 纯 Spigot 无 AsyncChatEvent，挂 legacy 监听
            Bukkit.getPluginManager().registerEvents(new LegacyChatListener(relay), this);
        }
        Bukkit.getPluginManager().registerEvents(new ConnectionListener(relay, fallbackTpsSampler), this);
        Bukkit.getPluginManager().registerEvents(new DeathListener(relay), this);
        if (Compat.advancementEventPresent()) {
            Bukkit.getPluginManager().registerEvents(new AdvancementListener(relay), this);
        }
    }

    @Override
    public void onDisable() {
        if (runtime != null) {
            runtime.shutdown();
            runtime = null;
        }
        whitelistGateway = null;
    }

    /** 白名单网关（结构化调用位；须在 Bukkit 主/全局线程使用）。 */
    public PaperWhitelistGateway whitelistGateway() {
        return whitelistGateway;
    }

    /** /kurobridge reload：委托给 {@link BridgeRuntime#reload}。 */
    public void performKurobridgeReload(CommandSender sender) {
        BridgeRuntime current = runtime;
        if (current == null) {
            sender.sendMessage("KuroBridgePure 未启用（配置非法或启动失败），无法重载");
            return;
        }
        current.reload(sender::sendMessage);
    }

    /** 受控的系统/插件广播桥接入口：将非玩家公告经 {@code broadcast} 帧推送到绑定频道（受 ForwardRules 控制）。 */
    public boolean broadcastToPlatform(String content) {
        return broadcastToPlatform(content, "system", "info");
    }

    /** 受控的系统/插件广播桥接入口（自定义 source 与 level：info/warn/error）。 */
    public boolean broadcastToPlatform(String content, String source, String level) {
        BridgeRuntime current = runtime;
        BridgeRelay currentRelay = current == null ? null : current.relay();
        if (currentRelay == null || content == null || content.trim().isEmpty()) {
            return false;
        }
        currentRelay.systemBroadcast(content.trim(), source, level);
        return true;
    }

    /**
     * 仅在服务端不支持原生 {@code Server.getTPS()} 时（纯 Spigot / CraftBukkit，或 Folia 抛出
     * {@code UnsupportedOperationException}）启动 20-tick 滑动窗口采样器；Paper 系零额外开销。
     */
    private TpsSampler initFallbackTpsSamplerIfNeeded() {
        // 触发一次探测，便于提前识别 Folia 运行期抛出 UnsupportedOperationException 的情况
        Compat.currentTps(null);
        if (Compat.nativeTpsPresent()) {
            return null;
        }
        TpsSampler sampler = new TpsSampler();
        if (Compat.foliaPresent()) {
            Compat.scheduleGlobalTick(this, sampler::onTick);
        } else {
            Bukkit.getScheduler().runTaskTimer(this, (Runnable) sampler::onTick, 1L, 1L);
        }
        return sampler;
    }

    private void registerKurobridgeCommand() {
        PluginCommand command = getCommand("kurobridge");
        if (command == null) {
            throw new IllegalStateException("plugin.yml 缺少 kurobridge 命令声明（commands 块），构建产物不完整");
        }
        KurobridgeCommand handler = new KurobridgeCommand(this);
        command.setExecutor(handler);
        command.setTabCompleter(handler);
    }

    @SuppressWarnings("deprecation") // getDescription()：26.x 标弃用，但全版本存留（getPluginMeta 1.19+ 才有）
    private String pluginVersion() {
        return getDescription().getVersion();
    }
}
