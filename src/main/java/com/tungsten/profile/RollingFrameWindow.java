package com.tungsten.profile;

import java.util.Arrays;

/** Primitive ring buffer of recent frame durations keyed by active capture time. */
public final class RollingFrameWindow {
    private final long windowNanos;
    private long[] endTimes;
    private long[] durations;
    private int capacity;
    private int head;
    private int size;
    private long nowNanos;

    public RollingFrameWindow(long windowNanos) {
        if (windowNanos <= 0L) {
            throw new IllegalArgumentException("windowNanos must be positive");
        }
        this.windowNanos = windowNanos;
        this.capacity = 64;
        this.endTimes = new long[capacity];
        this.durations = new long[capacity];
    }

    public void reset() {
        head = 0;
        size = 0;
        nowNanos = 0L;
    }

    public long nowNanos() {
        return nowNanos;
    }

    public int size() {
        return size;
    }

    public void addFrame(long durationNanos) {
        if (durationNanos <= 0L) {
            return;
        }
        if (nowNanos > Long.MAX_VALUE - durationNanos) {
            reset();
        }
        nowNanos += durationNanos;
        if (size == capacity) {
            grow();
        }
        int tail = (head + size) % capacity;
        endTimes[tail] = nowNanos;
        durations[tail] = durationNanos;
        size++;
        evictExpired();
    }

    public long[] copyDurations() {
        long[] copy = new long[size];
        for (int i = 0; i < size; i++) {
            copy[i] = durations[(head + i) % capacity];
        }
        return copy;
    }

    /** Frames whose end time lies within the last {@code spanNanos} of active time. */
    public Recent recent(long spanNanos) {
        if (spanNanos <= 0L || size == 0) {
            return new Recent(0, 0L);
        }
        long cutoff = nowNanos - spanNanos;
        int count = 0;
        long total = 0L;
        for (int i = size - 1; i >= 0; i--) {
            int index = (head + i) % capacity;
            if (endTimes[index] <= cutoff) {
                break;
            }
            count++;
            total += durations[index];
        }
        return new Recent(count, total);
    }

    private void evictExpired() {
        long cutoff = nowNanos - windowNanos;
        while (size > 0 && endTimes[head] <= cutoff) {
            head = (head + 1) % capacity;
            size--;
        }
        if (size == 0) {
            head = 0;
        }
    }

    private void grow() {
        int newCapacity = capacity > Integer.MAX_VALUE / 2 ? capacity : capacity * 2;
        if (newCapacity == capacity) {
            return;
        }
        long[] newEndTimes = new long[newCapacity];
        long[] newDurations = new long[newCapacity];
        for (int i = 0; i < size; i++) {
            int index = (head + i) % capacity;
            newEndTimes[i] = endTimes[index];
            newDurations[i] = durations[index];
        }
        endTimes = newEndTimes;
        durations = newDurations;
        capacity = newCapacity;
        head = 0;
    }

    public static final class Recent {
        public final int count;
        public final long totalDurationNanos;

        public Recent(int count, long totalDurationNanos) {
            this.count = count;
            this.totalDurationNanos = totalDurationNanos;
        }
    }
}
