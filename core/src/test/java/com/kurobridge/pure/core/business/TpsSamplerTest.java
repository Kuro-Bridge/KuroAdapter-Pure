package com.kurobridge.pure.core.business;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

final class TpsSamplerTest {

    private static final long FIFTY_MS_NANOS = 50_000_000L;

    @Test
    void returnsZeroWhenInsufficientSamples() {
        TpsSampler sampler = new TpsSampler();
        assertEquals(0.0, sampler.currentTps());

        sampler.onTick(1_000_000_000L);
        assertEquals(0.0, sampler.currentTps());
    }

    @Test
    void calculatesSteadyTwentyTpsAcrossWindow() {
        TpsSampler sampler = new TpsSampler(20);
        long t = 10_000_000_000L;
        for (int i = 0; i <= 20; i++) {
            sampler.onTick(t + i * FIFTY_MS_NANOS);
        }
        assertEquals(20.0, sampler.currentTps());
    }

    @Test
    void clampsAboveTwentyAndTracksLaggingTicks() {
        TpsSampler sampler = new TpsSampler(10);
        long t = 1_000_000_000L;
        // 25ms per tick -> raw 40 TPS -> clamped to 20.0
        for (int i = 0; i <= 10; i++) {
            sampler.onTick(t + i * 25_000_000L);
        }
        assertEquals(20.0, sampler.currentTps());

        // 100ms per tick across full window -> 10.0 TPS
        long base = t + 10 * 25_000_000L;
        for (int i = 1; i <= 11; i++) {
            sampler.onTick(base + i * 100_000_000L);
        }
        assertEquals(10.0, sampler.currentTps());
    }

    @Test
    void nonPositiveElapsedTimeDegradesGracefullyToZero() {
        TpsSampler sampler = new TpsSampler(5);
        sampler.onTick(1_000_000L);
        sampler.onTick(1_000_000L);
        assertEquals(0.0, sampler.currentTps());
    }

    @Test
    void clampTpsHandlesSpecialAndNegativeValues() {
        assertEquals(0.0, TpsSampler.clampTps(Double.NaN));
        assertEquals(0.0, TpsSampler.clampTps(Double.POSITIVE_INFINITY));
        assertEquals(0.0, TpsSampler.clampTps(Double.NEGATIVE_INFINITY));
        assertEquals(0.0, TpsSampler.clampTps(-1.5));
        assertEquals(19.9, TpsSampler.clampTps(19.86));
        assertEquals(20.0, TpsSampler.clampTps(20.0));
    }

    @Test
    void rejectsNonPositiveWindowSize() {
        assertThrows(IllegalArgumentException.class, () -> new TpsSampler(0));
        assertThrows(IllegalArgumentException.class, () -> new TpsSampler(-5));
    }
}
