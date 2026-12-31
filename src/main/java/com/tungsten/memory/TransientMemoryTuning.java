package com.tungsten.memory;

import com.tungsten.platform.TungstenConfig;

/** Tunes the transient Vulkan staging block size consistently at both sites. */
public final class TransientMemoryTuning {
    private TransientMemoryTuning() {
    }

    public static long blockSize(long vanilla) {
        TungstenConfig config = TungstenConfig.get();
        if (!config.enabled || !config.transientBlockTuningEnabled) {
            return vanilla;
        }
        int value = config.transientBlockSize;
        if (value < 4096 || value > (1 << 24) || (value & (value - 1)) != 0) {
            return vanilla;
        }
        return value;
    }
}
