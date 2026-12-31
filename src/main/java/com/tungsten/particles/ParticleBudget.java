package com.tungsten.particles;

import com.tungsten.platform.TungstenConfig;

/** Per-group particle cap. */
public final class ParticleBudget {
    private ParticleBudget() {
    }

    public static boolean shouldReject(int currentSize) {
        TungstenConfig config = TungstenConfig.get();
        if (!config.enabled || !config.particleCapEnabled) {
            return false;
        }
        int cap = Math.max(64, Math.min(16384, config.maxParticlesPerGroup));
        return currentSize >= cap;
    }
}
