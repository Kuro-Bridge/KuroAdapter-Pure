// TPS 异常告警监控器：TPS 低于阈值并持续达到配置时长后触发告警，带冷却防刷屏
package com.kurobridge.pure.core.business;

import java.util.Locale;
import java.util.Objects;

/**
 * 平台无关的 TPS 异常告警状态机（供 {@link BridgeRuntime} 周期巡检调用）：
 *
 * <ul>
 *   <li>当 TPS 低于 {@code threshold} 时记录起始时刻，持续达到 {@code durationSeconds} 后触发告警文案；</li>
 *   <li>两次告警之间受 {@code cooldownSeconds} 冷却约束；TPS 恢复到 {@code >= threshold} 后自动重置持续计时；</li>
 *   <li>TPS 为 {@code <= 0.0}（如代理端或尚未完成首次采样）时视为无有效 TPS 数据，不触发误报。</li>
 * </ul>
 */
public final class TpsAlertMonitor {

    private PureConfig.TpsAlertConfig config;
    private long lowSinceMillis = -1L;
    private long lastAlertMillis = -1L;

    public TpsAlertMonitor(PureConfig.TpsAlertConfig config) {
        this.config = config == null ? PureConfig.TpsAlertConfig.defaults() : config;
    }

    /** 热更告警配置并重置低 TPS 持续计时。 */
    public synchronized void updateConfig(PureConfig.TpsAlertConfig next) {
        this.config = Objects.requireNonNull(next, "next");
        this.lowSinceMillis = -1L;
    }

    /** 检查当前采样点；达到告警条件返回告警文案，否则返回 {@code null}。 */
    public synchronized String check(double tps, long nowMillis) {
        if (!config.enabled() || Double.isNaN(tps) || Double.isInfinite(tps) || tps <= 0.0) {
            lowSinceMillis = -1L;
            return null;
        }
        if (tps >= config.threshold()) {
            lowSinceMillis = -1L;
            return null;
        }
        if (lowSinceMillis < 0L) {
            lowSinceMillis = nowMillis;
            return null;
        }
        long elapsedMillis = nowMillis - lowSinceMillis;
        long requiredMillis = config.durationSeconds() * 1000L;
        if (elapsedMillis < requiredMillis) {
            return null;
        }
        long cooldownMillis = config.cooldownSeconds() * 1000L;
        if (lastAlertMillis >= 0L && (nowMillis - lastAlertMillis) < cooldownMillis) {
            return null;
        }
        lastAlertMillis = nowMillis;
        long elapsedSeconds = Math.max(config.durationSeconds(), elapsedMillis / 1000L);
        return String.format(
                Locale.ROOT, "服务器 TPS 异常告警：当前 TPS %.1f 低于阈值 %.1f（已持续 %d 秒）", tps, config.threshold(), elapsedSeconds);
    }
}
