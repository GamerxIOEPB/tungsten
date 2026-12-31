package com.tungsten.memory;

import com.tungsten.platform.TungstenConfig;

/** Initial block count and growth policy for dynamic GPU data buffers. */
public final class BufferSizing {
    private static final int MAX_CAPACITY = 1 << 30;

    private BufferSizing() {
    }

    /**
     * Mirrors {@code Mth.smallestEncompassingPowerOfTwo(int)} exactly, then
     * raises the result to the configured minimum when presizing is active.
     */
    public static int initialCount(int vanillaInitial) {
        int rounded = smallestPowerOfTwo(vanillaInitial);
        TungstenConfig config = TungstenConfig.get();
        if (!config.enabled || !config.dynamicBufferPresizeEnabled) {
            return rounded;
        }
        int minimum = Math.max(1, Math.min(1 << 20, config.minDynamicBufferCapacity));
        int raised = smallestPowerOfTwo(minimum);
        if (raised <= 0 || raised > MAX_CAPACITY) {
            raised = MAX_CAPACITY;
        }
        return Math.max(rounded, raised);
    }

    public static int grownCapacity(int currentCapacity, int requestedCapacity) {
        TungstenConfig config = TungstenConfig.get();
        if (!config.enabled || !config.dynamicBufferGrowthEnabled) {
            return requestedCapacity;
        }
        double factor = config.dynamicBufferGrowth;
        if (!Double.isFinite(factor)) {
            factor = 2.0;
        }
        factor = Math.max(1.0, Math.min(8.0, factor));
        if (currentCapacity <= 0) {
            return requestedCapacity;
        }
        double scaled = Math.ceil(currentCapacity * factor);
        long desired = scaled >= MAX_CAPACITY ? MAX_CAPACITY : (long) scaled;
        long target = Math.max((long) Math.max(1, requestedCapacity), Math.max((long) currentCapacity, desired));
        if (target >= MAX_CAPACITY) {
            target = MAX_CAPACITY;
        } else {
            target = smallestPowerOfTwo((int) target);
        }
        return (int) Math.max(target, requestedCapacity);
    }

    /** Exact copy of the vanilla rounding rule, including its overflow edges. */
    public static int smallestPowerOfTwo(int value) {
        int n = value - 1;
        n |= n >> 1;
        n |= n >> 2;
        n |= n >> 4;
        n |= n >> 8;
        n |= n >> 16;
        return n + 1;
    }
}
