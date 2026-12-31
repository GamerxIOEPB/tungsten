package com.tungsten.profile;

/** Immutable raw capture samples exported for CSV output or API inspection. */
public final class ProfileData {
    private final long[] framesNanos;
    private final long[] tickActiveNanos;
    private final long[] tickDurationNanos;

    public ProfileData(long[] framesNanos, long[] tickActiveNanos, long[] tickDurationNanos) {
        this.framesNanos = framesNanos == null ? new long[0] : framesNanos;
        this.tickActiveNanos = tickActiveNanos == null ? new long[0] : tickActiveNanos;
        this.tickDurationNanos = tickDurationNanos == null ? new long[0] : tickDurationNanos;
    }

    public long[] framesNanos() {
        return framesNanos;
    }

    public long[] tickActiveNanos() {
        return tickActiveNanos;
    }

    public long[] tickDurationNanos() {
        return tickDurationNanos;
    }

    public int frameCount() {
        return framesNanos.length;
    }

    public int tickCount() {
        return tickDurationNanos.length;
    }
}
