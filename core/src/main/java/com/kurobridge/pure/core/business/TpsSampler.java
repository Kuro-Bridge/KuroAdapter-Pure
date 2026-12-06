// 轻量 20-tick 滑动窗口 TPS 采样器（纯 Spigot / CraftBukkit 等无原生 getTPS() 环境的回退数据源）
package com.kurobridge.pure.core.business;

/**
 * 轻量滑动窗口 TPS 采样器（零平台 API，Java 8 兼容）。
 *
 * <p>默认窗口为 20 ticks（约 1 秒）；每个服务端 tick 调用一次 {@link #onTick()} 记录单调时钟
 * （{@code System.nanoTime()}），通过窗口首尾时间戳差计算实测 TPS，clamp 到 {@code [0.0, 20.0]}
 * 并保留 1 位小数。样本不足 2 个或时间差非正时平滑返回 {@code 0.0}，绝不产出 NaN / Infinity / 负值。
 */
public final class TpsSampler {

    public static final int DEFAULT_WINDOW_TICKS = 20;
    public static final double MAX_TPS = 20.0;
    private static final double NANOS_PER_SECOND = 1_000_000_000.0;

    private final int windowTicks;
    private final long[] timestamps;
    private int nextIndex;
    private int count;

    public TpsSampler() {
        this(DEFAULT_WINDOW_TICKS);
    }

    public TpsSampler(int windowTicks) {
        if (windowTicks < 1) {
            throw new IllegalArgumentException("windowTicks 必须 >= 1，收到：" + windowTicks);
        }
        this.windowTicks = windowTicks;
        // 存 windowTicks + 1 个时间戳，窗口满时首尾相隔恰好 windowTicks 个 tick
        this.timestamps = new long[windowTicks + 1];
    }

    /** 在每个服务端 tick 调用，记录当前单调时钟。 */
    public void onTick() {
        onTick(System.nanoTime());
    }

    /** 使用显式单调纳秒时间戳采样（供确定性单元测试调用）。 */
    public synchronized void onTick(long nanoTime) {
        timestamps[nextIndex] = nanoTime;
        nextIndex = (nextIndex + 1) % timestamps.length;
        if (count < timestamps.length) {
            count++;
        }
    }

    /** 读取当前滑动窗口 TPS（clamp 到 [0.0, 20.0]，保留 1 位小数；样本不足时返回 0.0）。 */
    public synchronized double currentTps() {
        if (count < 2) {
            return 0.0;
        }
        int latestIndex = (nextIndex - 1 + timestamps.length) % timestamps.length;
        int oldestIndex = count < timestamps.length ? 0 : nextIndex;
        long elapsedNanos = timestamps[latestIndex] - timestamps[oldestIndex];
        if (elapsedNanos <= 0L) {
            return 0.0;
        }
        int elapsedTicks = Math.min(count - 1, windowTicks);
        double rawTps = (elapsedTicks * NANOS_PER_SECOND) / elapsedNanos;
        return clampTps(Math.min(MAX_TPS, rawTps));
    }

    /**
     * 规范化任意来源的 TPS（原生 Paper {@code Bukkit.getTPS()[0]} 或采样器值）：
     * NaN / Infinity / 负值归零，其余四舍五入保留 1 位小数（协议要求 nonnegative）。
     */
    public static double clampTps(double rawTps) {
        if (Double.isNaN(rawTps) || Double.isInfinite(rawTps) || rawTps <= 0.0) {
            return 0.0;
        }
        return Math.round(rawTps * 10.0) / 10.0;
    }
}
