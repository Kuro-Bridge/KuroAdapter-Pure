// 通用插件生命周期协调器：配置引导 → PureWsServer 启停 → reload 热更/回执（三端复用，零平台 API）
package com.kurobridge.pure.core.business;

import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import com.kurobridge.pure.core.protocol.message.StatusBody;
import com.kurobridge.pure.core.server.BusinessScheduler;
import com.kurobridge.pure.core.server.ExecutorTimeoutScheduler;
import com.kurobridge.pure.core.server.KbLogger;
import com.kurobridge.pure.core.server.PureWsServer;
import com.kurobridge.pure.core.server.ServerTimeouts;
import com.kurobridge.pure.core.server.SessionContext;
import com.kurobridge.pure.core.server.TimeoutScheduler;
import com.kurobridge.pure.core.server.TlsContextFactory;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.net.ssl.SSLContext;

/**
 * 平台无关的插件生命周期协调器（Bukkit / Bungee / Velocity 共用）：
 *
 * <ul>
 *   <li>{@link #start}：建目录 → 配置引导（config.jsonc 优先，旧 config.json 回退）→ 空 token fail-fast
 *       → 装配 {@link ConfigBindingStore} / {@link BridgeRelay} / {@link PureWsServer} → 阻塞等待端口绑定
 *       → 广播 {@code server_start} → 启动周期性 {@code status} 上报任务；</li>
 *   <li>{@link #reload(Consumer)}：读盘重解析（失败保留旧配置）→ 热更 channels / admins / forward / status →
 *       空 token 警告 → 按 {@link ConfigReloadReport} 输出统一回执；</li>
 *   <li>{@link #shutdown()}：取消周期任务 → 广播 {@code server_stop} → 向已握手对端发送 close 1001 并优雅关闭 WS 服务端与定时器。</li>
 * </ul>
 */
public final class BridgeRuntime {

    private static final long TPS_ALERT_POLL_MILLIS = 5_000L;

    private final Path dataDir;
    private final String pluginVersion;
    private final KbLogger logger;

    private volatile PureConfig config;
    private volatile ConfigBindingStore bindings;
    private volatile BridgeRelay relay;
    private volatile WhitelistService whitelistService;
    private volatile PureWsServer server;
    private volatile ExecutorTimeoutScheduler timeoutScheduler;
    private volatile BusinessScheduler businessScheduler;
    private volatile Supplier<StatusBody> statusCollector;
    private volatile TimeoutScheduler.Cancellable statusReportTask;
    private volatile TpsAlertMonitor tpsAlertMonitor;
    private volatile TimeoutScheduler.Cancellable tpsAlertTask;

    public BridgeRuntime(Path dataDir, String pluginVersion, KbLogger logger) {
        this.dataDir = Objects.requireNonNull(dataDir, "dataDir");
        this.pluginVersion = Objects.requireNonNull(pluginVersion, "pluginVersion");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    /**
     * 启动配置引导与 WS 服务端（无实时状态采集器重载，保持向后兼容）。
     */
    public BridgeRelay start(
            BusinessScheduler businessScheduler,
            Consumer<String> platformChatBroadcaster,
            Function<String, CompletableFuture<CommandResultBody>> commandExecutor) {
        return start(businessScheduler, platformChatBroadcaster, commandExecutor, null, null);
    }

    /**
     * 启动配置引导与 WS 服务端（无白名单网关重载，代理端 Bungee/Velocity 及旧调用方保持向后兼容）。
     */
    public BridgeRelay start(
            BusinessScheduler businessScheduler,
            Consumer<String> platformChatBroadcaster,
            Function<String, CompletableFuture<CommandResultBody>> commandExecutor,
            Supplier<StatusBody> statusCollector) {
        return start(businessScheduler, platformChatBroadcaster, commandExecutor, statusCollector, null);
    }

    /**
     * 启动配置引导与 WS 服务端。失败时自动回收内部资源并抛出 {@link ConfigException} 或
     * {@link IllegalStateException}（调用方按需上报或中止插件启用）。
     *
     * @param statusCollector 可选平台状态采集器（非空时用于周期 status 上报与 query 实时采集）
     * @param whitelistGateway 可选白名单网关（Bukkit/Paper 端传入 PaperWhitelistGateway）
     */
    public BridgeRelay start(
            BusinessScheduler businessScheduler,
            Consumer<String> platformChatBroadcaster,
            Function<String, CompletableFuture<CommandResultBody>> commandExecutor,
            Supplier<StatusBody> statusCollector,
            WhitelistGateway whitelistGateway) {
        Objects.requireNonNull(businessScheduler, "businessScheduler");
        Objects.requireNonNull(platformChatBroadcaster, "platformChatBroadcaster");
        Objects.requireNonNull(commandExecutor, "commandExecutor");

        Path configFile = ConfigBootstrap.resolveConfigFile(dataDir);
        PureConfig loaded = loadOrCreateConfig(configFile);

        ConfigBindingStore bindingStore = new ConfigBindingStore(loaded.channels());
        BridgeRelay bridgeRelay = new BridgeRelay(
                bindingStore,
                ForwardRules.fromConfig(loaded.forward()),
                new AdminTable(loaded.admins(), loaded.commands()),
                platformChatBroadcaster,
                commandExecutor,
                logger);
        bridgeRelay.setServerId(loaded.serverId());
        bridgeRelay.replaceFormatter(MessageFormatter.fromConfig(loaded.display()));
        WhitelistService wlService = new WhitelistService(
                whitelistGateway, loaded.whitelist(), dataDir.resolve("whitelist-bindings.json"), logger);
        bridgeRelay.setWhitelistService(wlService);
        bridgeRelay.setStatusCollector(statusCollector);
        bridgeRelay.setLiveQueryEnabled(loaded.status().liveQuery());
        TpsAlertMonitor alertMonitor = new TpsAlertMonitor(loaded.status().tpsAlert());

        PureConfig.WsListen ws = loaded.ws();
        String host = ws == null || ws.host() == null ? null : ws.host();
        int port = ws == null || ws.port() == null ? 0 : ws.port();
        int maxFrameSize = ws == null ? PureConfig.WsListen.DEFAULT_MAX_FRAME_SIZE : ws.maxFrameSize();
        int connectionLostTimeoutSeconds = ws == null
                ? PureConfig.WsListen.DEFAULT_CONNECTION_LOST_TIMEOUT_SECONDS
                : ws.connectionLostTimeoutSeconds();
        int commandChunkThreshold =
                ws == null ? PureConfig.WsListen.DEFAULT_COMMAND_CHUNK_THRESHOLD : ws.commandChunkThreshold();
        PureConfig.WsTlsConfig tlsConfig = ws == null ? PureConfig.WsTlsConfig.defaults() : ws.tls();
        SSLContext sslContext = TlsContextFactory.create(tlsConfig, dataDir);

        ExecutorTimeoutScheduler scheduler = new ExecutorTimeoutScheduler();
        SessionContext context = new SessionContext(
                loaded.serverId(),
                pluginVersion,
                loaded.token(),
                bindingStore::boundChannels,
                ServerTimeouts.defaults(),
                scheduler,
                businessScheduler,
                bridgeRelay,
                logger,
                commandChunkThreshold);

        PureWsServer wsServer =
                new PureWsServer(host, port, context, maxFrameSize, connectionLostTimeoutSeconds, sslContext);
        int actualPort;
        try {
            actualPort = wsServer.startAndWait();
        } catch (InterruptedException interrupted) {
            scheduler.close();
            Thread.currentThread().interrupt();
            throw new IllegalStateException("WS 服务端启动被中断", interrupted);
        } catch (RuntimeException startupFailed) {
            scheduler.close();
            logger.error(
                    String.format(
                            "WS 服务端启动失败：%s。指路：修改 %s 的 ws.port / ws.host（或释放被占端口）后重启服务器。",
                            startupFailed.getMessage(), configFile),
                    startupFailed);
            throw startupFailed;
        }

        this.timeoutScheduler = scheduler;
        this.businessScheduler = businessScheduler;
        this.statusCollector = statusCollector;
        this.server = wsServer;
        this.bindings = bindingStore;
        this.relay = bridgeRelay;
        this.whitelistService = wlService;
        this.tpsAlertMonitor = alertMonitor;
        this.config = loaded;

        bridgeRelay.attach(wsServer);
        bindingStore.addChangeListener(bridgeRelay::bindingsUpdated);
        bridgeRelay.serverStart(loaded.serverId());
        reschedulePeriodicStatus(loaded.status().intervalSeconds());
        rescheduleTpsAlert(loaded.status().tpsAlert());

        logger.info("就绪：serverId=" + loaded.serverId() + "，协议=" + (sslContext != null ? "wss(TLS)" : "ws")
                + "，host=" + (host == null ? "全部接口" : host) + "，端口=" + actualPort
                + (port == 0 ? "（动态分配）" : "") + "，绑定频道=" + loaded.channels() + "，鉴权=开启（非空 token）");
        return bridgeRelay;
    }

    /**
     * 运行期热重载（`/kurobridge reload` 统一实现）：失败保留旧配置；成功则热更 channels / admins / forward / status，
     * 并经 {@code feedback} 输出统一回执文案。
     */
    public void reload(Consumer<String> feedback) {
        Objects.requireNonNull(feedback, "feedback");
        PureConfig current = config;
        BridgeRelay currentRelay = relay;
        ConfigBindingStore currentBindings = bindings;
        if (current == null || currentRelay == null || currentBindings == null) {
            feedback.accept("KuroBridgePure 未启用（配置非法或启动失败），无法重载");
            return;
        }
        Path configFile = ConfigBootstrap.resolveConfigFile(dataDir);
        PureConfig next;
        try {
            next = ConfigLoader.load(configFile);
        } catch (ConfigException invalid) {
            logger.warn("重载失败，保留旧配置：" + invalid.getMessage());
            feedback.accept("已保留旧配置，重载失败：" + invalid.getMessage());
            return;
        }

        currentBindings.replace(next.channels());
        if (!next.admins().equals(current.admins()) || !next.commands().equals(current.commands())) {
            currentRelay.replaceAdmins(new AdminTable(next.admins(), next.commands()));
        }
        if (!next.forward().equals(current.forward())) {
            currentRelay.replaceRules(ForwardRules.fromConfig(next.forward()));
        }
        if (!next.status().equals(current.status())) {
            currentRelay.setLiveQueryEnabled(next.status().liveQuery());
            reschedulePeriodicStatus(next.status().intervalSeconds());
            TpsAlertMonitor currentMonitor = this.tpsAlertMonitor;
            if (currentMonitor != null) {
                currentMonitor.updateConfig(next.status().tpsAlert());
            }
            rescheduleTpsAlert(next.status().tpsAlert());
        }
        if (!next.display().equals(current.display())) {
            currentRelay.replaceFormatter(MessageFormatter.fromConfig(next.display()));
        }
        if (!next.whitelist().equals(current.whitelist())) {
            WhitelistService currentWl = this.whitelistService;
            if (currentWl != null) {
                currentWl.updateConfig(next.whitelist());
            }
        }
        this.config = next;

        if (next.token() == null || next.token().trim().isEmpty()) {
            String warning = "检测到配置 token 为空或缺失：本次运行继续使用旧 token，但下次重启将拒绝启动 WS 监听";
            logger.warn(warning);
            feedback.accept("警告：" + warning);
        }

        ConfigReloadReport report = ConfigReloadReport.diff(current, next);
        feedback.accept("已重载配置：" + configFile);
        feedback.accept("已热更：" + joinOrNone(report.hotApplied()));
        feedback.accept("待重启（重启后生效）：" + joinOrNone(report.restartPending()));
    }

    /** 优雅关闭：停止周期上报与 TPS 监控 → 广播 server_stop → 已握手对端 close 1001 并回收定时器。 */
    public void shutdown() {
        cancelPeriodicStatus();
        cancelTpsAlert();
        BridgeRelay currentRelay = relay;
        PureConfig currentConfig = config;
        if (currentRelay != null && currentConfig != null) {
            currentRelay.serverStop(currentConfig.serverId());
        }
        PureWsServer currentServer = server;
        server = null;
        if (currentServer != null) {
            try {
                currentServer.shutdown();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
        ExecutorTimeoutScheduler currentScheduler = timeoutScheduler;
        timeoutScheduler = null;
        if (currentScheduler != null) {
            currentScheduler.close();
        }
        businessScheduler = null;
        statusCollector = null;
        bindings = null;
        relay = null;
        whitelistService = null;
        tpsAlertMonitor = null;
        config = null;
    }

    /** 当前是否处于已启动运行状态。 */
    public boolean isRunning() {
        return server != null && config != null;
    }

    /** 当前绑定的实际监听端口（未启动时返回 -1）。 */
    public int boundPort() {
        PureWsServer current = server;
        return current == null ? -1 : current.getPort();
    }

    /** 当前运行中 Relay（未启动时为 null）。 */
    public BridgeRelay relay() {
        return relay;
    }

    /** JVM uptime（秒），各平台 status 快照共用。 */
    public static long uptimeSeconds() {
        return ManagementFactory.getRuntimeMXBean().getUptime() / 1000L;
    }

    private void reschedulePeriodicStatus(int intervalSeconds) {
        cancelPeriodicStatus();
        ExecutorTimeoutScheduler scheduler = timeoutScheduler;
        BusinessScheduler bizScheduler = businessScheduler;
        Supplier<StatusBody> collector = statusCollector;
        BridgeRelay currentRelay = relay;
        if (intervalSeconds <= 0
                || scheduler == null
                || bizScheduler == null
                || collector == null
                || currentRelay == null) {
            return;
        }
        long periodMillis = intervalSeconds * 1000L;
        statusReportTask = scheduler.scheduleAtFixedRate(
                periodMillis,
                periodMillis,
                () -> bizScheduler.dispatch(() -> {
                    try {
                        StatusBody snapshot = collector.get();
                        if (snapshot != null) {
                            currentRelay.pushStatus(snapshot);
                        }
                    } catch (RuntimeException failure) {
                        logger.warn("周期采集服务器状态失败：" + failure.getMessage());
                    }
                }));
    }

    private void cancelPeriodicStatus() {
        TimeoutScheduler.Cancellable task = statusReportTask;
        statusReportTask = null;
        if (task != null) {
            task.cancel();
        }
    }

    private void rescheduleTpsAlert(PureConfig.TpsAlertConfig alertConfig) {
        cancelTpsAlert();
        ExecutorTimeoutScheduler scheduler = timeoutScheduler;
        BusinessScheduler bizScheduler = businessScheduler;
        Supplier<StatusBody> collector = statusCollector;
        BridgeRelay currentRelay = relay;
        TpsAlertMonitor monitor = tpsAlertMonitor;
        if (alertConfig == null
                || !alertConfig.enabled()
                || scheduler == null
                || bizScheduler == null
                || collector == null
                || currentRelay == null
                || monitor == null) {
            return;
        }
        tpsAlertTask = scheduler.scheduleAtFixedRate(
                TPS_ALERT_POLL_MILLIS,
                TPS_ALERT_POLL_MILLIS,
                () -> bizScheduler.dispatch(() -> {
                    try {
                        StatusBody snapshot = collector.get();
                        if (snapshot != null) {
                            String alert = monitor.check(snapshot.tps(), System.currentTimeMillis());
                            if (alert != null) {
                                currentRelay.systemBroadcast(alert, "tps_monitor", "warn");
                            }
                        }
                    } catch (RuntimeException failure) {
                        logger.warn("TPS 异常巡检失败：" + failure.getMessage());
                    }
                }));
    }

    private void cancelTpsAlert() {
        TimeoutScheduler.Cancellable task = tpsAlertTask;
        tpsAlertTask = null;
        if (task != null) {
            task.cancel();
        }
    }

    private PureConfig loadOrCreateConfig(Path configFile) {
        try {
            Files.createDirectories(dataDir);
        } catch (IOException ioFailure) {
            throw new ConfigException("无法创建插件数据目录：" + dataDir, ioFailure);
        }
        if (ConfigBootstrap.ensureConfigFile(configFile)) {
            logger.info("已生成带注释的默认配置：" + configFile + "（token 为随机 32 位十六进制，对端须从该文件"
                    + "抄取并配置同一 token；ws 默认环回 " + ConfigBootstrap.DEFAULT_WS_HOST + ":"
                    + ConfigBootstrap.DEFAULT_WS_PORT + "）");
        } else if (ConfigBootstrap.isLegacyConfig(configFile)) {
            logger.info("已从旧版 config.json 读取（改名为 config.jsonc 可获得注释模板）：" + configFile);
        }
        PureConfig loaded = ConfigLoader.load(configFile);
        logger.info("已加载配置：" + configFile);
        ConfigBootstrap.requireToken(loaded, configFile);
        return loaded;
    }

    private static String joinOrNone(List<String> items) {
        return items.isEmpty() ? "无" : String.join("、", items);
    }
}
