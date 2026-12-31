package com.tungsten.client.platform;

import com.tungsten.Tungsten;
import com.tungsten.platform.NativeBridge;
import com.tungsten.platform.TungstenConfig;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** Applies configured CPU affinity to the render and worker threads. */
public final class ThreadAffinity {
    private static final AtomicBoolean INSTALLED = new AtomicBoolean();
    private static final AtomicLong GENERATION = new AtomicLong();
    private static final AtomicInteger WORKER_INDEX = new AtomicInteger();
    private static final ThreadLocal<Long> RENDER_ATTEMPT_GENERATION = new ThreadLocal<>();

    private ThreadAffinity() {
    }

    public static void install() {
        if (!INSTALLED.compareAndSet(false, true)) {
            return;
        }
        TungstenConfig.get().addListener(ThreadAffinity::onConfigChanged);
    }

    private static void onConfigChanged() {
        GENERATION.incrementAndGet();
    }

    public static void maybePinRenderThread() {
        TungstenConfig config = TungstenConfig.get();
        if (!config.enabled || !config.cpuAffinityEnabled) {
            return;
        }
        if (!BackendGuard.isVulkan()) {
            return;
        }
        long generation = GENERATION.get();
        Long attempted = RENDER_ATTEMPT_GENERATION.get();
        if (attempted != null && attempted == generation) {
            return;
        }
        RENDER_ATTEMPT_GENERATION.set(generation);
        int cpu = Math.max(0, Math.min(1023, config.renderCpu));
        int result = NativeBridge.get().pinCurrentThread(new int[] {cpu});
        if (result == 0) {
            Tungsten.LOGGER.info("Pinned render thread to CPU {}", cpu);
        } else if (result != -22) {
            Tungsten.LOGGER.debug("Render thread affinity request for CPU {} returned {}", cpu, result);
        }
    }

    public static void maybePinWorkerThread() {
        TungstenConfig config = TungstenConfig.get();
        if (!config.enabled || !config.cpuAffinityEnabled) {
            return;
        }
        if (!BackendGuard.isVulkan()) {
            return;
        }
        int[] cpus = config.workerCpus;
        if (cpus == null || cpus.length == 0) {
            return;
        }
        int index = Math.floorMod(WORKER_INDEX.getAndIncrement(), cpus.length);
        int cpu = Math.max(0, Math.min(1023, cpus[index]));
        NativeBridge.get().pinCurrentThread(new int[] {cpu});
    }
}
