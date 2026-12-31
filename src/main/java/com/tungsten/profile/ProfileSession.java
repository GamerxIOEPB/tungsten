package com.tungsten.profile;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Thread-safe capture accumulator. Frames are recorded on the client thread;
 * integrated-server ticks arrive from the server thread.
 */
public final class ProfileSession {
    public static final int MIN_CONFIDENT_FRAMES = 100;
    public static final double MIN_CONFIDENT_SECONDS = 5.0;
    public static final int MIN_CONFIDENT_TICKS = 20;
    public static final int MIN_CONFIDENT_TPS_BUCKETS = 3;
    public static final long STUTTER_FRAME_50_MS = 50_000_000L;
    public static final long STUTTER_FRAME_100_MS = 100_000_000L;
    public static final long STUTTER_FRAME_250_MS = 250_000_000L;
    public static final long STUTTER_TICK_50_MS = 50_000_000L;

    private final String label;
    private final long startedEpochMillis;
    private final boolean integratedServer;

    private long activeNanos;
    private boolean stopped;

    private long[] frameNanos = new long[256];
    private int frameCount;

    private long[] tickActiveNanos = new long[128];
    private long[] tickDurationNanos = new long[128];
    private int tickCount;

    private int[] tickBucketCounts = new int[16];

    public ProfileSession(String label, long startedEpochMillis, boolean integratedServer) {
        this.label = label == null ? "" : label;
        this.startedEpochMillis = startedEpochMillis;
        this.integratedServer = integratedServer;
    }

    public String label() {
        return label;
    }

    public long startedEpochMillis() {
        return startedEpochMillis;
    }

    public boolean integratedServer() {
        return integratedServer;
    }

    public synchronized boolean isStopped() {
        return stopped;
    }

    public synchronized long activeNanos() {
        return activeNanos;
    }

    public synchronized int frameCount() {
        return frameCount;
    }

    public synchronized int tickCount() {
        return tickCount;
    }

    public synchronized void recordFrame(long durationNanos) {
        if (stopped || durationNanos <= 0L) {
            return;
        }
        ensureFrameCapacity(frameCount + 1);
        frameNanos[frameCount++] = durationNanos;
        if (activeNanos > Long.MAX_VALUE - durationNanos) {
            activeNanos = Long.MAX_VALUE;
        } else {
            activeNanos += durationNanos;
        }
    }

    /**
     * Records an integrated-server tick that started at the current active
     * capture clock. Returns false when the session has been stopped.
     */
    public synchronized boolean recordTick(long durationNanos) {
        if (stopped) {
            return false;
        }
        long tickDuration = Math.max(1L, durationNanos);
        long timestamp = activeNanos;
        ensureTickCapacity(tickCount + 1);
        tickActiveNanos[tickCount] = timestamp;
        tickDurationNanos[tickCount] = tickDuration;
        tickCount++;

        int bucket = (int) Math.min(Integer.MAX_VALUE, timestamp / ProfileMath.NANOS_PER_SECOND);
        if (bucket >= tickBucketCounts.length) {
            int newLength = tickBucketCounts.length;
            while (newLength <= bucket && newLength < Integer.MAX_VALUE / 2) {
                newLength = newLength < 1024 ? newLength * 4 : newLength * 2;
            }
            newLength = Math.max(newLength, bucket + 1);
            tickBucketCounts = Arrays.copyOf(tickBucketCounts, newLength);
        }
        tickBucketCounts[bucket]++;
        return true;
    }

    public synchronized void stop() {
        stopped = true;
    }

    public synchronized ProfileStats statistics() {
        long active = Math.max(0L, activeNanos);
        int frames = frameCount;
        double averageFps = ProfileMath.averageFps(frames, active);
        double low1Fps = Double.NaN;
        double low10Fps = Double.NaN;
        int low1Samples = 0;
        int low10Samples = 0;
        long over50 = 0L;
        long over100 = 0L;
        long over250 = 0L;
        if (frames > 0) {
            long[] sorted = Arrays.copyOf(frameNanos, frames);
            Arrays.sort(sorted);
            low1Samples = ProfileMath.sampleCountForFraction(frames, 1, 100);
            low10Samples = ProfileMath.sampleCountForFraction(frames, 1, 10);
            low1Fps = ProfileMath.lowFpsFromSortedAscending(sorted, 1, 100);
            low10Fps = ProfileMath.lowFpsFromSortedAscending(sorted, 1, 10);
            for (int i = 0; i < frames; i++) {
                long duration = frameNanos[i];
                if (duration > STUTTER_FRAME_50_MS) {
                    over50++;
                }
                if (duration > STUTTER_FRAME_100_MS) {
                    over100++;
                }
                if (duration > STUTTER_FRAME_250_MS) {
                    over250++;
                }
            }
        }

        int ticks = tickCount;
        long over50Ticks = 0L;
        double msptAverage = Double.NaN;
        double msptP95 = Double.NaN;
        double msptP99 = Double.NaN;
        double msptMax = Double.NaN;
        if (integratedServer && ticks > 0) {
            for (int i = 0; i < ticks; i++) {
                if (tickDurationNanos[i] > STUTTER_TICK_50_MS) {
                    over50Ticks++;
                }
            }
            msptAverage = ProfileMath.meanMillis(tickDurationNanos, ticks);
            msptP95 = ProfileMath.percentileMillis(tickDurationNanos, ticks, 0.95);
            msptP99 = ProfileMath.percentileMillis(tickDurationNanos, ticks, 0.99);
            msptMax = ProfileMath.maxMillis(tickDurationNanos, ticks);
        }

        boolean tpsAvailable = integratedServer;
        double averageTps = Double.NaN;
        double low1Tps = Double.NaN;
        double low10Tps = Double.NaN;
        int fullBuckets = 0;
        int low1Buckets = 0;
        int low10Buckets = 0;
        if (tpsAvailable) {
            averageTps = ProfileMath.averageTps(ticks, active);
            fullBuckets = (int) Math.min(Integer.MAX_VALUE, active / ProfileMath.NANOS_PER_SECOND);
            if (fullBuckets > 0) {
                int[] buckets = new int[fullBuckets];
                int available = Math.min(fullBuckets, tickBucketCounts.length);
                System.arraycopy(tickBucketCounts, 0, buckets, 0, available);
                low1Buckets = ProfileMath.sampleCountForFraction(fullBuckets, 1, 100);
                low10Buckets = ProfileMath.sampleCountForFraction(fullBuckets, 1, 10);
                low1Tps = ProfileMath.lowTpsFromBuckets(buckets, 1, 100);
                low10Tps = ProfileMath.lowTpsFromBuckets(buckets, 1, 10);
            }
        }

        List<String> reasons = new ArrayList<>();
        if (!integratedServer) {
            reasons.add("remote_server_tps_unavailable");
        }
        if (active < (long) (MIN_CONFIDENT_SECONDS * ProfileMath.NANOS_PER_SECOND)) {
            reasons.add("short_duration");
        }
        if (frames < MIN_CONFIDENT_FRAMES) {
            reasons.add("few_frames");
        }
        if (integratedServer) {
            if (ticks < MIN_CONFIDENT_TICKS) {
                reasons.add("few_ticks");
            }
            if (fullBuckets < MIN_CONFIDENT_TPS_BUCKETS) {
                reasons.add("few_full_tps_buckets");
            }
        }

        return new ProfileStats(
                active,
                frames,
                averageFps,
                low1Fps,
                low10Fps,
                low1Samples,
                low10Samples,
                over50,
                over100,
                over250,
                integratedServer,
                tpsAvailable,
                ticks,
                averageTps,
                low1Tps,
                low10Tps,
                low1Buckets,
                low10Buckets,
                fullBuckets,
                msptAverage,
                msptP95,
                msptP99,
                msptMax,
                over50Ticks,
                reasons);
    }

    public synchronized ProfileData exportData() {
        return new ProfileData(
                Arrays.copyOf(frameNanos, frameCount),
                Arrays.copyOf(tickActiveNanos, tickCount),
                Arrays.copyOf(tickDurationNanos, tickCount));
    }

    private void ensureFrameCapacity(int needed) {
        if (needed > frameNanos.length) {
            frameNanos = Arrays.copyOf(frameNanos, growCapacity(frameNanos.length, needed));
        }
    }

    private void ensureTickCapacity(int needed) {
        if (needed > tickDurationNanos.length) {
            int capacity = growCapacity(tickDurationNanos.length, needed);
            tickDurationNanos = Arrays.copyOf(tickDurationNanos, capacity);
            tickActiveNanos = Arrays.copyOf(tickActiveNanos, capacity);
        }
    }

    private static int growCapacity(int current, int needed) {
        int capacity = Math.max(16, current);
        while (capacity < needed) {
            if (capacity > Integer.MAX_VALUE / 2) {
                return needed;
            }
            capacity *= 2;
        }
        return capacity;
    }
}
