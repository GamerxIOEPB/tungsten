package com.tungsten.profile;

import java.util.Arrays;

/** Pure frame/tick statistics shared by the profiler, HUD, and API consumers. */
public final class ProfileMath {
    public static final long NANOS_PER_SECOND = 1_000_000_000L;
    public static final double NANOS_PER_MILLI = 1_000_000.0;

    private ProfileMath() {
    }

    public static double averageFps(int frameCount, long activeNanos) {
        if (frameCount <= 0 || activeNanos <= 0) {
            return Double.NaN;
        }
        return frameCount * (double) NANOS_PER_SECOND / activeNanos;
    }

    public static double averageTps(int tickCount, long activeNanos) {
        if (activeNanos <= 0) {
            return Double.NaN;
        }
        return tickCount * (double) NANOS_PER_SECOND / activeNanos;
    }

    public static int sampleCountForFraction(int total, int numerator, int denominator) {
        if (total <= 0 || numerator <= 0 || denominator <= 0) {
            return 0;
        }
        long scaled = (long) total * numerator;
        return (int) Math.max(1L, (scaled + denominator - 1L) / denominator);
    }

    /**
     * Average FPS over the slowest {@code numerator / denominator} fraction of
     * frame times: {@code k / sum(slowest k frame times)}.
     */
    public static double lowFpsFromDurations(long[] durationsNanos, int count, int numerator, int denominator) {
        if (count <= 0 || durationsNanos == null || durationsNanos.length < count) {
            return Double.NaN;
        }
        long[] sorted = Arrays.copyOf(durationsNanos, count);
        Arrays.sort(sorted);
        return lowFpsFromSortedAscending(sorted, numerator, denominator);
    }

    /** Computes the low-FPS value from frame durations sorted ascending. */
    public static double lowFpsFromSortedAscending(long[] sortedAscending, int numerator, int denominator) {
        int count = sortedAscending == null ? 0 : sortedAscending.length;
        if (count == 0) {
            return Double.NaN;
        }
        int k = sampleCountForFraction(count, numerator, denominator);
        long slowestNanos = 0L;
        for (int i = count - 1; i >= count - k; i--) {
            long duration = sortedAscending[i];
            if (duration > 0) {
                slowestNanos += duration;
            }
        }
        if (slowestNanos <= 0L) {
            return Double.NaN;
        }
        return k * (double) NANOS_PER_SECOND / slowestNanos;
    }

    /** Low TPS over one-second buckets (each bucket's value is its tick count). */
    public static double lowTpsFromBuckets(int[] buckets, int numerator, int denominator) {
        if (buckets == null || buckets.length == 0) {
            return Double.NaN;
        }
        int[] sorted = Arrays.copyOf(buckets, buckets.length);
        Arrays.sort(sorted);
        int k = sampleCountForFraction(sorted.length, numerator, denominator);
        long total = 0L;
        for (int i = 0; i < k; i++) {
            total += Math.max(0, sorted[i]);
        }
        return (double) total / k;
    }

    /**
     * Nearest-rank percentile of nanosecond durations converted to milliseconds.
     * Returns NaN for an empty input.
     */
    public static double percentileMillis(long[] durationsNanos, int count, double percentile) {
        if (count <= 0 || durationsNanos == null || durationsNanos.length < count) {
            return Double.NaN;
        }
        long[] sorted = Arrays.copyOf(durationsNanos, count);
        Arrays.sort(sorted);
        double clamped = Math.max(0.0, Math.min(1.0, percentile));
        int rank = (int) Math.ceil(clamped * count);
        if (rank <= 0) {
            rank = 1;
        }
        if (rank > count) {
            rank = count;
        }
        return sorted[rank - 1] / NANOS_PER_MILLI;
    }

    public static double maxMillis(long[] durationsNanos, int count) {
        if (count <= 0 || durationsNanos == null || durationsNanos.length < count) {
            return Double.NaN;
        }
        long max = Long.MIN_VALUE;
        for (int i = 0; i < count; i++) {
            if (durationsNanos[i] > max) {
                max = durationsNanos[i];
            }
        }
        return max / NANOS_PER_MILLI;
    }

    public static double meanMillis(long[] durationsNanos, int count) {
        if (count <= 0 || durationsNanos == null || durationsNanos.length < count) {
            return Double.NaN;
        }
        long total = 0L;
        for (int i = 0; i < count; i++) {
            long duration = durationsNanos[i];
            if (duration > 0L) {
                total += duration;
            }
        }
        return total / NANOS_PER_MILLI / count;
    }
}
