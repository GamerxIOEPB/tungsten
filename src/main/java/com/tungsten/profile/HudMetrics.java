package com.tungsten.profile;

import java.util.Arrays;

/**
 * Rolling HUD inputs: recent FPS and optional 30-second 1%/10% lows, recomputed
 * at most four times per second.
 */
public final class HudMetrics {
    public static final long LOW_WINDOW_NANOS = 30L * ProfileMath.NANOS_PER_SECOND;
    public static final long RECENT_WINDOW_NANOS = ProfileMath.NANOS_PER_SECOND;
    public static final long UPDATE_INTERVAL_NANOS = 250_000_000L;
    public static final int MIN_ADVANCED_SAMPLES = 100;

    private final RollingFrameWindow window = new RollingFrameWindow(LOW_WINDOW_NANOS);
    private Snapshot cached = Snapshot.empty();
    private boolean hasSnapshot;
    private boolean cachedAdvanced;
    private long lastUpdateNanos;

    public void reset() {
        window.reset();
        cached = Snapshot.empty();
        hasSnapshot = false;
        cachedAdvanced = false;
        lastUpdateNanos = 0L;
    }

    public void addFrame(long durationNanos) {
        window.addFrame(durationNanos);
    }

    public int sampleCount() {
        return window.size();
    }

    public Snapshot snapshot(boolean advanced, long nowNanos) {
        if (hasSnapshot
                && cachedAdvanced == advanced
                && nowNanos >= lastUpdateNanos
                && nowNanos - lastUpdateNanos < UPDATE_INTERVAL_NANOS) {
            return cached;
        }
        double fps = Double.NaN;
        RollingFrameWindow.Recent recent = window.recent(RECENT_WINDOW_NANOS);
        if (recent.count > 0 && recent.totalDurationNanos > 0L) {
            fps = recent.count * (double) ProfileMath.NANOS_PER_SECOND / recent.totalDurationNanos;
        }
        double low1 = Double.NaN;
        double low10 = Double.NaN;
        if (advanced && window.size() >= MIN_ADVANCED_SAMPLES) {
            long[] sorted = window.copyDurations();
            Arrays.sort(sorted);
            low1 = ProfileMath.lowFpsFromSortedAscending(sorted, 1, 100);
            low10 = ProfileMath.lowFpsFromSortedAscending(sorted, 1, 10);
        }
        cached = new Snapshot(fps, low1, low10, window.size());
        hasSnapshot = true;
        cachedAdvanced = advanced;
        lastUpdateNanos = nowNanos;
        return cached;
    }

    public static final class Snapshot {
        public final double fps;
        public final double low1Fps;
        public final double low10Fps;
        public final int sampleCount;

        public Snapshot(double fps, double low1Fps, double low10Fps, int sampleCount) {
            this.fps = fps;
            this.low1Fps = low1Fps;
            this.low10Fps = low10Fps;
            this.sampleCount = sampleCount;
        }

        static Snapshot empty() {
            return new Snapshot(Double.NaN, Double.NaN, Double.NaN, 0);
        }

        public boolean hasFps() {
            return Double.isFinite(fps);
        }

        public boolean hasLow1() {
            return Double.isFinite(low1Fps);
        }

        public boolean hasLow10() {
            return Double.isFinite(low10Fps);
        }
    }
}
