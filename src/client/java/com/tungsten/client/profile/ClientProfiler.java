package com.tungsten.client.profile;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import com.tungsten.Tungsten;
import com.tungsten.client.api.CaptureOptions;
import com.tungsten.client.api.ProfileCapture;
import com.tungsten.client.api.ProfileLifecycleListener;
import com.tungsten.platform.TungstenConfig;
import com.tungsten.profile.HudMetrics;
import com.tungsten.profile.ProfileReport;
import com.tungsten.profile.ProfileReportWriter;
import com.tungsten.profile.ProfileSession;
import com.tungsten.profile.ProfileStats;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Client-side capture coordinator. Captures and the FPS HUD are diagnostic
 * tools and never consult the Vulkan gate or the optimization master switch.
 */
public final class ClientProfiler {
    public static final String MANUAL_OWNER = "manual";

    private static final Object STATE_LOCK = new Object();
    private static volatile Capture activeCapture;
    private static String externalOwner;
    private static final CopyOnWriteArrayList<ProfileLifecycleListener> LISTENERS = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<Runnable> CLIENT_TICK_CALLBACKS = new CopyOnWriteArrayList<>();
    private static final HudMetrics HUD_METRICS = new HudMetrics();
    private static final AtomicLong LAST_ERROR_LOG_NANOS = new AtomicLong();
    private static volatile boolean unfocusedCapSuspended;

    private static boolean frameSeen;
    private static long lastFrameNanos;
    private static boolean previousFrameActive;
    private static boolean hotkeyDown;

    private ClientProfiler() {
    }

    public static void onClientFrame() {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null) {
                return;
            }
            long now = System.nanoTime();
            if (!frameSeen) {
                frameSeen = true;
                lastFrameNanos = now;
                previousFrameActive = isGameplayActive(minecraft);
                return;
            }
            long dt = now - lastFrameNanos;
            lastFrameNanos = now;
            if (dt <= 0L) {
                dt = 1L;
            }
            boolean activeNow = isGameplayActive(minecraft);
            boolean continuous = activeNow && previousFrameActive;

            TungstenConfig config = TungstenConfig.get();
            if (config.fpsHudEnabled) {
                if (continuous) {
                    HUD_METRICS.addFrame(dt);
                } else if (!activeNow) {
                    HUD_METRICS.reset();
                }
            } else {
                HUD_METRICS.reset();
            }

            Capture capture = activeCapture;
            if (capture != null && !capture.closed) {
                boolean record = capture.pauseWhenInactive ? continuous : true;
                if (record) {
                    capture.session.recordFrame(dt);
                    capture.activeForTicks = true;
                } else if (capture.pauseWhenInactive) {
                    capture.activeForTicks = false;
                }
                if (capture.manual
                        && capture.plannedDurationNanos > 0L
                        && capture.session.activeNanos() >= capture.plannedDurationNanos) {
                    CaptureResult result = finishCapture(capture, true, true);
                    if (result != null) {
                        ManualProfileManager.onAutoStop(result);
                    }
                }
            }
            previousFrameActive = activeNow;
        } catch (Throwable error) {
            logErrorThrottled("client frame hook", error);
        }
    }

    public static void onClientTick() {
        for (Runnable callback : CLIENT_TICK_CALLBACKS) {
            try {
                callback.run();
            } catch (Throwable error) {
                logErrorThrottled("client tick callback", error);
            }
        }
        try {
            Minecraft minecraft = Minecraft.getInstance();
            TungstenConfig config = TungstenConfig.get();
            int keyCode = ProfileHotkeys.keyCode(config.profileHotkey);
            boolean down = false;
            if (keyCode >= 0) {
                try {
                    down = InputConstants.isKeyDown(keyCode);
                } catch (Throwable ignored) {
                    down = false;
                }
            }
            if (down && !hotkeyDown
                    && minecraft != null
                    && isGameplayActive(minecraft)
                    && externalOwner() == null) {
                ManualProfileManager.onHotkeyPressed();
            }
            hotkeyDown = down;
        } catch (Throwable error) {
            logErrorThrottled("hotkey hook", error);
        }
    }

    public static void onServerTick(long durationNanos) {
        try {
            Capture capture = activeCapture;
            if (capture == null || capture.closed) {
                return;
            }
            if (capture.pauseWhenInactive && !capture.activeForTicks) {
                return;
            }
            capture.session.recordTick(durationNanos);
        } catch (Throwable error) {
            logErrorThrottled("server tick hook", error);
        }
    }

    public static String startManualCapture(String label, long plannedDurationNanos) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.level == null || minecraft.player == null) {
            throw new IllegalStateException("Join a world before starting a profile.");
        }
        if (externalOwner() != null) {
            throw new IllegalStateException("Profiler is managed by " + externalOwner() + ".");
        }
        Map<String, Object> context = ProfileContext.buildContext(minecraft);
        Map<String, Object> configSnapshot = ProfileContext.buildConfigSnapshot();
        Capture capture;
        synchronized (STATE_LOCK) {
            if (externalOwner != null) {
                throw new IllegalStateException("Profiler is managed by " + externalOwner + ".");
            }
            if (activeCapture != null) {
                throw new IllegalStateException("A profile is already recording.");
            }
            String safeLabel = ProfileReportWriter.sanitizeLabel(label);
            long started = System.currentTimeMillis();
            boolean integrated = minecraft.hasSingleplayerServer();
            ProfileSession session = new ProfileSession(safeLabel, started, integrated);
            capture = new Capture(
                    MANUAL_OWNER,
                    true,
                    safeLabel,
                    session,
                    started,
                    Math.max(0L, plannedDurationNanos),
                    true,
                    true,
                    context,
                    configSnapshot);
            capture.activeForTicks = isGameplayActive(minecraft);
            activeCapture = capture;
        }
        notifyStarted(capture.owner, capture.label);
        return capture.label;
    }

    public static CaptureResult stopManualCapture() {
        Capture capture;
        synchronized (STATE_LOCK) {
            if (activeCapture == null || !activeCapture.manual) {
                return null;
            }
            capture = activeCapture;
        }
        return finishCapture(capture, true, true);
    }

    static boolean isManualCaptureActive() {
        Capture capture = activeCapture;
        return capture != null && capture.manual && !capture.closed;
    }

    public static ProfileCapture startExternalCapture(String owner, String label, CaptureOptions options) {
        if (owner == null || owner.isBlank()) {
            throw new IllegalArgumentException("owner");
        }
        CaptureOptions effective = options == null ? CaptureOptions.defaults() : options;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.level == null || minecraft.player == null) {
            throw new IllegalStateException("No world is loaded.");
        }
        Map<String, Object> context = ProfileContext.buildContext(minecraft);
        Map<String, Object> configSnapshot = ProfileContext.buildConfigSnapshot();
        Capture capture;
        synchronized (STATE_LOCK) {
            if (externalOwner == null || !externalOwner.equals(owner)) {
                throw new IllegalStateException("Caller does not own the external profiling session.");
            }
            if (activeCapture != null) {
                throw new IllegalStateException("A capture is already active.");
            }
            String safeLabel = ProfileReportWriter.sanitizeLabel(label);
            long started = System.currentTimeMillis();
            boolean integrated = minecraft.hasSingleplayerServer();
            ProfileSession session = new ProfileSession(safeLabel, started, integrated);
            capture = new Capture(
                    owner,
                    false,
                    safeLabel,
                    session,
                    started,
                    0L,
                    effective.pauseWhenInactive(),
                    effective.writeReport(),
                    context,
                    configSnapshot);
            capture.activeForTicks = !effective.pauseWhenInactive() || isGameplayActive(minecraft);
            activeCapture = capture;
        }
        notifyStarted(capture.owner, capture.label);
        return new Handle(capture);
    }

    public static boolean claimExternalOwner(String owner) {
        if (owner == null || owner.isBlank()) {
            return false;
        }
        synchronized (STATE_LOCK) {
            if (externalOwner != null) {
                return externalOwner.equals(owner);
            }
            if (activeCapture != null) {
                return false;
            }
            externalOwner = owner;
            return true;
        }
    }

    public static void releaseExternalOwner(String owner) {
        Capture toAbort = null;
        synchronized (STATE_LOCK) {
            if (owner == null || !owner.equals(externalOwner)) {
                return;
            }
            if (activeCapture != null && !activeCapture.manual && owner.equals(activeCapture.owner)) {
                toAbort = activeCapture;
            }
            externalOwner = null;
        }
        if (toAbort != null) {
            finishCapture(toAbort, false, false);
        }
    }

    public static String externalOwner() {
        synchronized (STATE_LOCK) {
            return externalOwner;
        }
    }

    public static boolean isRecording() {
        Capture capture = activeCapture;
        return capture != null && !capture.closed;
    }

    public static ProfileStats currentStats() {
        Capture capture = activeCapture;
        if (capture == null || capture.closed) {
            return null;
        }
        return capture.session.statistics();
    }

    public static HudMetrics.Snapshot hudSnapshot(boolean advanced) {
        return HUD_METRICS.snapshot(advanced, System.nanoTime());
    }

    public static CaptureView activeView() {
        Capture capture = activeCapture;
        if (capture == null || capture.closed) {
            return null;
        }
        ProfileSession session = capture.session;
        long elapsed = session.activeNanos();
        int frames = session.frameCount();
        boolean paused = capture.pauseWhenInactive && !capture.activeForTicks;
        return new CaptureView(
                capture.owner,
                capture.manual,
                capture.label,
                elapsed,
                frames,
                capture.plannedDurationNanos,
                capture.pauseWhenInactive,
                paused,
                session.integratedServer());
    }

    public static void setUnfocusedCapSuspended(boolean suspended) {
        unfocusedCapSuspended = suspended;
    }

    public static boolean isUnfocusedCapSuspended() {
        return unfocusedCapSuspended;
    }

    public static void addClientTickCallback(Runnable callback) {
        if (callback != null) {
            CLIENT_TICK_CALLBACKS.addIfAbsent(callback);
        }
    }

    public static void removeClientTickCallback(Runnable callback) {
        if (callback != null) {
            CLIENT_TICK_CALLBACKS.remove(callback);
        }
    }

    public static void addProfileListener(ProfileLifecycleListener listener) {
        if (listener != null) {
            LISTENERS.addIfAbsent(listener);
        }
    }

    public static void removeProfileListener(ProfileLifecycleListener listener) {
        if (listener != null) {
            LISTENERS.remove(listener);
        }
    }

    static Path profilesRoot() {
        Path cache = TungstenConfig.get().cacheDir();
        if (cache == null) {
            try {
                cache = FabricLoader.getInstance().getGameDir().resolve("tungsten_cache");
            } catch (Throwable ignored) {
                cache = Path.of(System.getProperty("user.dir", ".")).resolve("tungsten_cache");
            }
        }
        return cache.resolve("profiles");
    }

    static boolean isGameplayActive(Minecraft minecraft) {
        if (minecraft == null || minecraft.level == null || minecraft.player == null) {
            return false;
        }
        if (minecraft.gui == null || minecraft.gui.screen() != null) {
            return false;
        }
        if (minecraft.isPaused()) {
            return false;
        }
        Window window = minecraft.getWindow();
        if (window == null || window.isIconified() || !window.isFocused()) {
            return false;
        }
        return true;
    }

    private static CaptureResult finishCapture(Capture capture, boolean writeReport, boolean notify) {
        synchronized (STATE_LOCK) {
            if (activeCapture != capture) {
                return null;
            }
            activeCapture = null;
            capture.closed = true;
        }
        capture.session.stop();
        ProfileStats stats = capture.session.statistics();
        long ended = System.currentTimeMillis();
        Path reportDir = null;
        if (writeReport && capture.writeReport) {
            try {
                ProfileReport report = new ProfileReport(
                        capture.label,
                        capture.startedEpochMillis,
                        ended,
                        stats,
                        capture.context,
                        capture.configSnapshot);
                reportDir = ProfileReportWriter.write(profilesRoot(), report, capture.session.exportData());
            } catch (IOException | RuntimeException error) {
                Tungsten.LOGGER.warn("Could not write Tungsten profile report: {}", error.toString());
            }
        }
        if (notify) {
            notifyStopped(capture.owner, capture.label, stats);
        }
        return new CaptureResult(
                capture.owner,
                capture.label,
                stats,
                reportDir,
                capture.startedEpochMillis,
                ended);
    }

    private static void notifyStarted(String owner, String label) {
        for (ProfileLifecycleListener listener : LISTENERS) {
            try {
                listener.onCaptureStarted(owner, label);
            } catch (Throwable error) {
                Tungsten.LOGGER.warn("Profile lifecycle listener failed: {}", error.toString());
            }
        }
    }

    private static void notifyStopped(String owner, String label, ProfileStats stats) {
        for (ProfileLifecycleListener listener : LISTENERS) {
            try {
                listener.onCaptureStopped(owner, label, stats);
            } catch (Throwable error) {
                Tungsten.LOGGER.warn("Profile lifecycle listener failed: {}", error.toString());
            }
        }
    }

    private static void logErrorThrottled(String where, Throwable error) {
        long now = System.nanoTime();
        long previous = LAST_ERROR_LOG_NANOS.get();
        if (now - previous < 10_000_000_000L) {
            return;
        }
        if (LAST_ERROR_LOG_NANOS.compareAndSet(previous, now)) {
            Tungsten.LOGGER.warn("Tungsten {} failed: {}", where, error.toString());
        }
    }

    private static final class Capture {
        final String owner;
        final boolean manual;
        final String label;
        final ProfileSession session;
        final long startedEpochMillis;
        final long plannedDurationNanos;
        final boolean pauseWhenInactive;
        final boolean writeReport;
        final Map<String, Object> context;
        final Map<String, Object> configSnapshot;
        volatile boolean activeForTicks;
        volatile boolean closed;

        Capture(
                String owner,
                boolean manual,
                String label,
                ProfileSession session,
                long startedEpochMillis,
                long plannedDurationNanos,
                boolean pauseWhenInactive,
                boolean writeReport,
                Map<String, Object> context,
                Map<String, Object> configSnapshot) {
            this.owner = owner;
            this.manual = manual;
            this.label = label;
            this.session = session;
            this.startedEpochMillis = startedEpochMillis;
            this.plannedDurationNanos = plannedDurationNanos;
            this.pauseWhenInactive = pauseWhenInactive;
            this.writeReport = writeReport;
            this.context = context;
            this.configSnapshot = configSnapshot;
        }
    }

    private static final class Handle implements ProfileCapture {
        private final Capture capture;

        Handle(Capture capture) {
            this.capture = capture;
        }

        @Override
        public String label() {
            return capture.label;
        }

        @Override
        public String owner() {
            return capture.owner;
        }

        @Override
        public boolean active() {
            return !capture.closed && activeCapture == capture;
        }

        @Override
        public ProfileStats stop() {
            CaptureResult result = finishCapture(capture, true, true);
            if (result == null) {
                throw new IllegalStateException("Capture is no longer active.");
            }
            return result.stats;
        }

        @Override
        public void abort() {
            if (active()) {
                finishCapture(capture, false, false);
            }
        }
    }

    static final class CaptureResult {
        final String owner;
        final String label;
        final ProfileStats stats;
        final Path reportDir;
        final long startedEpochMillis;
        final long endedEpochMillis;

        CaptureResult(
                String owner,
                String label,
                ProfileStats stats,
                Path reportDir,
                long startedEpochMillis,
                long endedEpochMillis) {
            this.owner = owner;
            this.label = label;
            this.stats = stats;
            this.reportDir = reportDir;
            this.startedEpochMillis = startedEpochMillis;
            this.endedEpochMillis = endedEpochMillis;
        }
    }

    static final class CaptureView {
        final String owner;
        final boolean manual;
        final String label;
        final long elapsedNanos;
        final int frameCount;
        final long plannedDurationNanos;
        final boolean pauseWhenInactive;
        final boolean paused;
        final boolean integratedServer;

        CaptureView(
                String owner,
                boolean manual,
                String label,
                long elapsedNanos,
                int frameCount,
                long plannedDurationNanos,
                boolean pauseWhenInactive,
                boolean paused,
                boolean integratedServer) {
            this.owner = owner;
            this.manual = manual;
            this.label = label;
            this.elapsedNanos = elapsedNanos;
            this.frameCount = frameCount;
            this.plannedDurationNanos = plannedDurationNanos;
            this.pauseWhenInactive = pauseWhenInactive;
            this.paused = paused;
            this.integratedServer = integratedServer;
        }
    }
}
