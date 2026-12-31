package com.tungsten.platform;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.tungsten.Tungsten;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Persistent user configuration. Every optimization reads its toggle from this
 * object; the master {@link #enabled} switch disables all of them.
 */
public final class TungstenConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static volatile TungstenConfig instance;

    public boolean enabled = true;

    public boolean unfocusedFpsLimitEnabled = true;
    public int unfocusedFpsLimit = 20;

    public boolean threadBudgetEnabled = true;
    public int maxBackgroundThreads = 2;

    public boolean cpuAffinityEnabled = true;
    public int renderCpu = 0;
    public int[] workerCpus = new int[] {1, 3};

    public boolean dynamicBufferPresizeEnabled = true;
    public int minDynamicBufferCapacity = 64;

    public boolean dynamicBufferGrowthEnabled = true;
    public double dynamicBufferGrowth = 2.0;

    public boolean transientBlockTuningEnabled = true;
    public int transientBlockSize = 262144;

    public boolean pipelineCacheEnabled = true;
    public boolean spirvCacheEnabled = true;

    public boolean swapchainTuningEnabled = true;
    public int swapchainImages = 2;
    public boolean preferMailbox = true;

    public boolean disableOit = true;
    public boolean debugWidthCacheEnabled = true;
    public boolean nativeCullingEnabled = true;
    public boolean nativeCollisionEnabled = true;
    public boolean nativeVertexPackingEnabled = true;
    public boolean nativeParticlePackingEnabled = true;

    public boolean particleCapEnabled = true;
    public int maxParticlesPerGroup = 4096;

    public boolean fpsHudEnabled = true;
    public boolean fpsHudAdvanced = false;
    public String profileHotkey = "F9";

    private transient Path configPath;
    private transient Path cacheDir;
    private transient final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    public TungstenConfig() {
    }

    public static TungstenConfig get() {
        TungstenConfig current = instance;
        if (current == null) {
            synchronized (TungstenConfig.class) {
                current = instance;
                if (current == null) {
                    Path configDir = FabricLoader.getInstance().getConfigDir();
                    Path gameDir = FabricLoader.getInstance().getGameDir();
                    current = load(configDir.resolve("tungsten.json"), gameDir.resolve("tungsten_cache"));
                    instance = current;
                }
            }
        }
        return current;
    }

    public static synchronized TungstenConfig load(Path configPath, Path cacheDir) {
        TungstenConfig config = null;
        if (configPath != null && Files.isRegularFile(configPath)) {
            try {
                String json = Files.readString(configPath, StandardCharsets.UTF_8);
                config = GSON.fromJson(json, TungstenConfig.class);
            } catch (IOException | RuntimeException error) {
                Tungsten.LOGGER.warn("Could not read {}; using defaults: {}", configPath, error.getMessage());
            }
        }
        if (config == null) {
            config = new TungstenConfig();
        }
        config.configPath = configPath;
        config.cacheDir = cacheDir;
        config.sanitize();
        if (configPath != null && !Files.isRegularFile(configPath)) {
            try {
                config.writeToDisk();
            } catch (IOException error) {
                Tungsten.LOGGER.warn("Could not write default configuration to {}: {}", configPath, error.getMessage());
            }
        }
        return config;
    }

    public synchronized void save() {
        try {
            writeToDisk();
        } catch (IOException error) {
            Tungsten.LOGGER.warn("Could not save configuration to {}: {}", configPath, error.getMessage());
        }
        notifyListeners();
    }

    private void writeToDisk() throws IOException {
        if (configPath == null) {
            return;
        }
        sanitize();
        byte[] bytes = GSON.toJson(this).getBytes(StandardCharsets.UTF_8);
        AtomicFiles.writeAtomically(configPath, bytes);
    }

    public void notifyListeners() {
        for (Runnable listener : listeners) {
            try {
                listener.run();
            } catch (Throwable error) {
                Tungsten.LOGGER.warn("Configuration listener failed: {}", error.toString());
            }
        }
    }

    public void addListener(Runnable listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    public void removeListener(Runnable listener) {
        listeners.remove(listener);
    }

    public Path configPath() {
        return configPath;
    }

    public Path cacheDir() {
        return cacheDir;
    }

    /** Immutable-style snapshot of all persisted settings for profile reports. */
    public Map<String, Object> snapshot() {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("enabled", enabled);
        snapshot.put("fpsHudEnabled", fpsHudEnabled);
        snapshot.put("fpsHudAdvanced", fpsHudAdvanced);
        snapshot.put("profileHotkey", profileHotkey);
        snapshot.put("unfocusedFpsLimitEnabled", unfocusedFpsLimitEnabled);
        snapshot.put("unfocusedFpsLimit", unfocusedFpsLimit);
        snapshot.put("threadBudgetEnabled", threadBudgetEnabled);
        snapshot.put("maxBackgroundThreads", maxBackgroundThreads);
        snapshot.put("cpuAffinityEnabled", cpuAffinityEnabled);
        snapshot.put("renderCpu", renderCpu);
        snapshot.put("workerCpus", workerCpus == null ? new int[0] : workerCpus.clone());
        snapshot.put("dynamicBufferPresizeEnabled", dynamicBufferPresizeEnabled);
        snapshot.put("minDynamicBufferCapacity", minDynamicBufferCapacity);
        snapshot.put("dynamicBufferGrowthEnabled", dynamicBufferGrowthEnabled);
        snapshot.put("dynamicBufferGrowth", dynamicBufferGrowth);
        snapshot.put("transientBlockTuningEnabled", transientBlockTuningEnabled);
        snapshot.put("transientBlockSize", transientBlockSize);
        snapshot.put("pipelineCacheEnabled", pipelineCacheEnabled);
        snapshot.put("spirvCacheEnabled", spirvCacheEnabled);
        snapshot.put("swapchainTuningEnabled", swapchainTuningEnabled);
        snapshot.put("swapchainImages", swapchainImages);
        snapshot.put("preferMailbox", preferMailbox);
        snapshot.put("disableOit", disableOit);
        snapshot.put("debugWidthCacheEnabled", debugWidthCacheEnabled);
        snapshot.put("nativeCullingEnabled", nativeCullingEnabled);
        snapshot.put("nativeCollisionEnabled", nativeCollisionEnabled);
        snapshot.put("nativeVertexPackingEnabled", nativeVertexPackingEnabled);
        snapshot.put("nativeParticlePackingEnabled", nativeParticlePackingEnabled);
        snapshot.put("particleCapEnabled", particleCapEnabled);
        snapshot.put("maxParticlesPerGroup", maxParticlesPerGroup);
        return snapshot;
    }

    private void sanitize() {
        workerCpus = sanitizeCpus(workerCpus);
        unfocusedFpsLimit = clamp(unfocusedFpsLimit, 1, 260);
        maxBackgroundThreads = clamp(maxBackgroundThreads, 1, 64);
        renderCpu = clamp(renderCpu, 0, 1023);
        minDynamicBufferCapacity = clamp(minDynamicBufferCapacity, 1, 1 << 20);
        if (!Double.isFinite(dynamicBufferGrowth)) {
            dynamicBufferGrowth = 2.0;
        }
        dynamicBufferGrowth = Math.max(1.0, Math.min(8.0, dynamicBufferGrowth));
        if (transientBlockSize < 4096 || !isPowerOfTwo(transientBlockSize)) {
            transientBlockSize = 262144;
        }
        transientBlockSize = Math.min(transientBlockSize, 1 << 24);
        swapchainImages = clamp(swapchainImages, 2, 4);
        maxParticlesPerGroup = clamp(maxParticlesPerGroup, 64, 16384);
        profileHotkey = sanitizeHotkey(profileHotkey);
    }

    private static String sanitizeHotkey(String value) {
        if (value == null) {
            return "F9";
        }
        String normalized = value.trim().toUpperCase(java.util.Locale.ROOT);
        if ("OFF".equals(normalized)) {
            return "OFF";
        }
        for (int i = 1; i <= 12; i++) {
            String candidate = "F" + i;
            if (candidate.equals(normalized)) {
                return candidate;
            }
        }
        return "F9";
    }

    private static int[] sanitizeCpus(int[] input) {
        if (input == null) {
            return new int[] {1, 3};
        }
        int limit = Math.min(input.length, 64);
        int[] unique = new int[limit];
        int count = 0;
        int fallback = Integer.MAX_VALUE;
        for (int i = 0; i < limit; i++) {
            int cpu = clamp(input[i], 0, 1023);
            if (cpu < fallback) {
                fallback = cpu;
            }
            boolean seen = false;
            for (int j = 0; j < count; j++) {
                if (unique[j] == cpu) {
                    seen = true;
                    break;
                }
            }
            if (!seen) {
                unique[count++] = cpu;
            }
        }
        if (count == 0) {
            return new int[] {1, 3};
        }
        int[] result = new int[count];
        System.arraycopy(unique, 0, result, 0, count);
        return result;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static boolean isPowerOfTwo(int value) {
        return value > 0 && (value & (value - 1)) == 0;
    }
}
