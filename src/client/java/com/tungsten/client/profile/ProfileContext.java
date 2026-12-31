package com.tungsten.client.profile;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.device.DeviceInfo;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.tungsten.platform.TungstenConfig;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.level.Level;

import java.util.LinkedHashMap;
import java.util.Map;

/** Builds diagnostic context and configuration snapshots for reports. */
public final class ProfileContext {
    private ProfileContext() {
    }

    public static Map<String, Object> buildContext(Minecraft minecraft) {
        Map<String, Object> context = new LinkedHashMap<>();
        context.put("captured_at_epoch_ms", System.currentTimeMillis());
        context.put("java_version", System.getProperty("java.version", "unknown"));
        context.put("java_vm", System.getProperty("java.vm.name", "unknown"));
        context.put("os", System.getProperty("os.name", "unknown") + " " + System.getProperty("os.arch", "unknown"));
        context.put("available_processors", Runtime.getRuntime().availableProcessors());
        context.put("max_memory_bytes", Runtime.getRuntime().maxMemory());
        context.put("tungsten_version", modVersion("tungsten"));
        context.put("fabric_loader_version", modVersion("fabricloader"));

        if (minecraft == null) {
            return context;
        }
        context.put("minecraft_version", safeString(() -> minecraft.getLaunchedVersion()));
        context.put("backend", backendInfo("backend"));
        context.put("gpu", backendInfo("name"));
        context.put("gpu_vendor", backendInfo("vendor"));
        context.put("gpu_driver", backendInfo("driver"));

        Map<String, Object> options = new LinkedHashMap<>();
        Options mcOptions = minecraft.options;
        if (mcOptions != null) {
            options.put("render_distance", safeInt(() -> mcOptions.renderDistance().get()));
            options.put("simulation_distance", safeInt(() -> mcOptions.simulationDistance().get()));
            options.put("framerate_limit", safeInt(() -> mcOptions.framerateLimit().get()));
            options.put("vsync", safeBoolean(() -> mcOptions.enableVsync().get()));
            options.put("particles", safeEnum(() -> mcOptions.particles().get()));
            options.put("graphics_preset", safeEnum(() -> mcOptions.graphicsPreset().get()));
            options.put("inactivity_fps_limit", safeEnum(() -> mcOptions.inactivityFpsLimit().get()));
            options.put("fullscreen", safeBoolean(() -> mcOptions.fullscreen().get()));
            options.put("gui_scale", safeInt(() -> mcOptions.guiScale().get()));
            options.put("pause_on_lost_focus", mcOptions.pauseOnLostFocus);
        }
        Window window = null;
        try {
            window = minecraft.getWindow();
        } catch (Throwable ignored) {
        }
        if (window != null) {
            options.put("window_width", window.getScreenWidth());
            options.put("window_height", window.getScreenHeight());
            options.put("gui_width", window.getGuiScaledWidth());
            options.put("gui_height", window.getGuiScaledHeight());
        }
        context.put("options", options);

        Map<String, Object> world = new LinkedHashMap<>();
        boolean integrated = safeBoolean(() -> minecraft.hasSingleplayerServer());
        world.put("integrated_server", integrated);
        world.put("server_type", integrated ? "integrated" : (minecraft.getCurrentServer() != null ? "multiplayer" : "none"));
        Level level = minecraft.level;
        if (level != null) {
            world.put("dimension", safeString(() -> level.dimension().identifier().toString()));
            world.put("game_time", safeLong(() -> level.getGameTime()));
            world.put("overworld_clock_time", safeLong(() -> level.getOverworldClockTime()));
        }
        if (integrated) {
            IntegratedServer server = minecraft.getSingleplayerServer();
            if (server != null) {
                world.put("world_name", safeString(() -> server.getWorldData().getLevelName()));
            }
        } else {
            ServerData serverData = minecraft.getCurrentServer();
            if (serverData != null) {
                world.put("server_name", serverData.name);
                world.put("server_address", serverData.ip);
                world.put("server_lan", serverData.isLan());
            }
        }
        context.put("world", world);
        return context;
    }

    public static Map<String, Object> buildConfigSnapshot() {
        return TungstenConfig.get().snapshot();
    }

    private static String modVersion(String modId) {
        try {
            return FabricLoader.getInstance()
                    .getModContainer(modId)
                    .map(container -> container.getMetadata().getVersion().getFriendlyString())
                    .orElse("unknown");
        } catch (Throwable ignored) {
            return "unknown";
        }
    }

    private static String backendInfo(String field) {
        try {
            GpuDevice device = RenderSystem.tryGetDevice();
            if (device == null) {
                return null;
            }
            DeviceInfo info = device.getDeviceInfo();
            if (info == null) {
                return null;
            }
            return switch (field) {
                case "backend" -> info.backendName();
                case "name" -> info.name();
                case "vendor" -> info.vendorName();
                case "driver" -> info.driverInfo();
                default -> null;
            };
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String safeString(SupplierWithException<String> supplier) {
        try {
            return supplier.get();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Integer safeInt(SupplierWithException<Integer> supplier) {
        try {
            return supplier.get();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Long safeLong(SupplierWithException<Long> supplier) {
        try {
            return supplier.get();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Boolean safeBoolean(SupplierWithException<Boolean> supplier) {
        try {
            return supplier.get();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String safeEnum(SupplierWithException<? extends Enum<?>> supplier) {
        try {
            Enum<?> value = supplier.get();
            return value == null ? null : value.name();
        } catch (Throwable ignored) {
            return null;
        }
    }

    @FunctionalInterface
    private interface SupplierWithException<T> {
        T get() throws Exception;
    }
}
