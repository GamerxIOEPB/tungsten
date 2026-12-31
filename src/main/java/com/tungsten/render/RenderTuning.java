package com.tungsten.render;

import com.tungsten.platform.TungstenConfig;

/** Config gates for render-side optimizations. */
public final class RenderTuning {
    private RenderTuning() {
    }

    public static boolean oitDisabled() {
        TungstenConfig config = TungstenConfig.get();
        return config.enabled && config.disableOit;
    }

    public static boolean swapchainTuningEnabled() {
        TungstenConfig config = TungstenConfig.get();
        return config.enabled && config.swapchainTuningEnabled;
    }

    public static boolean preferMailbox() {
        return TungstenConfig.get().preferMailbox;
    }

    /**
     * Clamp the requested swapchain image count into the surface capability
     * range. A max of 0 means the surface imposes no upper bound.
     */
    public static int swapchainImageCount(int vanillaCount, int minImageCount, int maxImageCount) {
        TungstenConfig config = TungstenConfig.get();
        if (!config.enabled || !config.swapchainTuningEnabled) {
            return vanillaCount;
        }
        int min = Math.max(1, minImageCount);
        if (maxImageCount > 0 && maxImageCount < min) {
            return vanillaCount;
        }
        int desired = Math.max(2, config.swapchainImages);
        desired = Math.max(min, desired);
        if (maxImageCount > 0) {
            desired = Math.min(desired, maxImageCount);
        }
        return desired;
    }

    public static boolean debugWidthCacheEnabled() {
        TungstenConfig config = TungstenConfig.get();
        return config.enabled && config.debugWidthCacheEnabled;
    }

    public static boolean nativeCullingEnabled() {
        TungstenConfig config = TungstenConfig.get();
        return config.enabled && config.nativeCullingEnabled;
    }

    public static boolean nativeCollisionEnabled() {
        TungstenConfig config = TungstenConfig.get();
        return config.enabled && config.nativeCollisionEnabled;
    }

    public static boolean nativeVertexPackingEnabled() {
        TungstenConfig config = TungstenConfig.get();
        return config.enabled && config.nativeVertexPackingEnabled;
    }

    public static boolean nativeParticlePackingEnabled() {
        TungstenConfig config = TungstenConfig.get();
        return config.enabled && config.nativeParticlePackingEnabled;
    }

    public static boolean pipelineCacheEnabled() {
        TungstenConfig config = TungstenConfig.get();
        return config.enabled && config.pipelineCacheEnabled;
    }

    public static boolean spirvCacheEnabled() {
        TungstenConfig config = TungstenConfig.get();
        return config.enabled && config.spirvCacheEnabled;
    }
}
