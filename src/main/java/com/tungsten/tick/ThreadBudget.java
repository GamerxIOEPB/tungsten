package com.tungsten.tick;

import com.tungsten.platform.TungstenConfig;

import java.util.function.BooleanSupplier;

/** Background executor thread budget. Gated on confirmed Vulkan to stay neutral on other backends. */
public final class ThreadBudget {
    private static volatile BooleanSupplier vulkanGate = () -> false;

    private ThreadBudget() {
    }

    public static void setVulkanGate(BooleanSupplier gate) {
        vulkanGate = gate == null ? () -> false : gate;
    }

    public static int maxAllowedExecutorThreads(int vanilla) {
        TungstenConfig config = TungstenConfig.get();
        if (!config.enabled || !config.threadBudgetEnabled || !vulkanGate.getAsBoolean()) {
            return vanilla;
        }
        int cap = Math.max(1, Math.min(64, config.maxBackgroundThreads));
        if (vanilla <= 0) {
            return cap;
        }
        return Math.min(vanilla, cap);
    }
}
