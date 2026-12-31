package com.tungsten.profile;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable summary metrics for one recording session. */
public final class ProfileStats {
    public final long activeNanos;
    public final int frameCount;
    public final double averageFps;
    public final double low1Fps;
    public final double low10Fps;
    public final int low1FrameSamples;
    public final int low10FrameSamples;
    public final long framesOver50Ms;
    public final long framesOver100Ms;
    public final long framesOver250Ms;

    public final boolean integratedServer;
    public final boolean tpsAvailable;
    public final int tickCount;
    public final double averageTps;
    public final double low1Tps;
    public final double low10Tps;
    public final int low1TpsBuckets;
    public final int low10TpsBuckets;
    public final int fullSecondBuckets;
    public final double msptAverage;
    public final double msptP95;
    public final double msptP99;
    public final double msptMax;
    public final long ticksOver50Ms;

    public final boolean lowConfidence;
    public final List<String> lowConfidenceReasons;

    public ProfileStats(
            long activeNanos,
            int frameCount,
            double averageFps,
            double low1Fps,
            double low10Fps,
            int low1FrameSamples,
            int low10FrameSamples,
            long framesOver50Ms,
            long framesOver100Ms,
            long framesOver250Ms,
            boolean integratedServer,
            boolean tpsAvailable,
            int tickCount,
            double averageTps,
            double low1Tps,
            double low10Tps,
            int low1TpsBuckets,
            int low10TpsBuckets,
            int fullSecondBuckets,
            double msptAverage,
            double msptP95,
            double msptP99,
            double msptMax,
            long ticksOver50Ms,
            List<String> lowConfidenceReasons) {
        this.activeNanos = Math.max(0L, activeNanos);
        this.frameCount = Math.max(0, frameCount);
        this.averageFps = averageFps;
        this.low1Fps = low1Fps;
        this.low10Fps = low10Fps;
        this.low1FrameSamples = Math.max(0, low1FrameSamples);
        this.low10FrameSamples = Math.max(0, low10FrameSamples);
        this.framesOver50Ms = Math.max(0L, framesOver50Ms);
        this.framesOver100Ms = Math.max(0L, framesOver100Ms);
        this.framesOver250Ms = Math.max(0L, framesOver250Ms);
        this.integratedServer = integratedServer;
        this.tpsAvailable = tpsAvailable;
        this.tickCount = Math.max(0, tickCount);
        this.averageTps = averageTps;
        this.low1Tps = low1Tps;
        this.low10Tps = low10Tps;
        this.low1TpsBuckets = Math.max(0, low1TpsBuckets);
        this.low10TpsBuckets = Math.max(0, low10TpsBuckets);
        this.fullSecondBuckets = Math.max(0, fullSecondBuckets);
        this.msptAverage = msptAverage;
        this.msptP95 = msptP95;
        this.msptP99 = msptP99;
        this.msptMax = msptMax;
        this.ticksOver50Ms = Math.max(0L, ticksOver50Ms);
        List<String> reasons = new ArrayList<>();
        if (lowConfidenceReasons != null) {
            for (String reason : lowConfidenceReasons) {
                if (reason != null && !reason.isEmpty()) {
                    reasons.add(reason);
                }
            }
        }
        this.lowConfidenceReasons = Collections.unmodifiableList(reasons);
        this.lowConfidence = !this.lowConfidenceReasons.isEmpty();
    }

    public double activeSeconds() {
        return activeNanos / (double) ProfileMath.NANOS_PER_SECOND;
    }
}
