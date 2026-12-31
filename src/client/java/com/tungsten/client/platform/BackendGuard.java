package com.tungsten.client.platform;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.device.DeviceInfo;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.tungsten.Tungsten;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Resolves the active render backend once it is actually available. Unknown
 * states are never cached; only a confirmed backend name is remembered.
 */
public final class BackendGuard {
    public static final String VULKAN_BACKEND = "Vulkan";

    private static volatile boolean resolved;
    private static volatile boolean vulkan;
    private static final AtomicBoolean WARNED = new AtomicBoolean();

    private BackendGuard() {
    }

    public static boolean isVulkan() {
        if (resolved) {
            return vulkan;
        }
        String backend = readBackendName();
        if (backend == null) {
            return false;
        }
        boolean isVulkan = VULKAN_BACKEND.equals(backend);
        if (isVulkan) {
            vulkan = true;
            resolved = true;
            return true;
        }
        if (WARNED.compareAndSet(false, true)) {
            Tungsten.LOGGER.warn(
                    "Confirmed non-Vulkan render backend '{}'; Tungsten Vulkan optimizations are disabled",
                    backend);
        }
        vulkan = false;
        resolved = true;
        return false;
    }

    public static boolean isConfirmedNonVulkan() {
        isVulkan();
        return resolved && !vulkan;
    }

    private static String readBackendName() {
        try {
            GpuDevice device = RenderSystem.tryGetDevice();
            if (device == null) {
                return null;
            }
            DeviceInfo info = device.getDeviceInfo();
            if (info == null) {
                return null;
            }
            String name = info.backendName();
            return name == null || name.isEmpty() ? null : name;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
