package com.tungsten.client.tick;

import com.mojang.blaze3d.platform.Window;
import com.tungsten.client.platform.BackendGuard;
import com.tungsten.client.profile.ClientProfiler;
import com.tungsten.platform.TungstenConfig;
import net.minecraft.client.Minecraft;

/** Caps the framerate while the game window is unfocused or iconified. */
public final class UnfocusedFps {
    private UnfocusedFps() {
    }

    public static int applyFramerateLimit(int vanillaLimit) {
        try {
            if (ClientProfiler.isUnfocusedCapSuspended()) {
                return vanillaLimit;
            }
            TungstenConfig config = TungstenConfig.get();
            if (!config.enabled || !config.unfocusedFpsLimitEnabled) {
                return vanillaLimit;
            }
            if (!BackendGuard.isVulkan()) {
                return vanillaLimit;
            }
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null) {
                return vanillaLimit;
            }
            Window window = minecraft.getWindow();
            if (window == null || (!window.isIconified() && window.isFocused())) {
                return vanillaLimit;
            }
            int cap = Math.max(1, Math.min(260, config.unfocusedFpsLimit));
            if (vanillaLimit <= 0) {
                return cap;
            }
            return Math.min(vanillaLimit, cap);
        } catch (Throwable ignored) {
            return vanillaLimit;
        }
    }
}
