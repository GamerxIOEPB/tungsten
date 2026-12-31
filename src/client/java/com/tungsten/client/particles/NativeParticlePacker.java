package com.tungsten.client.particles;

import com.tungsten.client.platform.BackendGuard;
import com.tungsten.platform.NativeBridge;
import com.tungsten.render.RenderTuning;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/** Config-gated native particle billboard packer with nullable fallback. */
public final class NativeParticlePacker {
    public static final int PARTICLE_FLOATS = 13;
    public static final int BYTES_PER_VERTEX = 16;
    public static final int VERTICES_PER_PARTICLE = 4;
    public static final int BYTES_PER_PARTICLE = VERTICES_PER_PARTICLE * BYTES_PER_VERTEX;

    public record Result(int emittedParticles, byte[] vertices) {
    }

    private NativeParticlePacker() {
    }

    /**
     * Frustum-culls and packs particle billboards. Returns {@code null} when
     * disabled, unavailable, or invalid so the caller can fall back to vanilla.
     */
    public static Result pack(
            float[] particles,
            int particleCount,
            float[] planes,
            int planeCount,
            float[] cameraRight,
            float[] cameraUp,
            int maxOutParticles) {
        try {
            if (particles == null || planes == null || cameraRight == null || cameraUp == null) {
                return null;
            }
            if (particleCount < 0 || planeCount < 0 || maxOutParticles < 0) {
                return null;
            }
            if (particleCount > Integer.MAX_VALUE / PARTICLE_FLOATS
                    || planeCount > Integer.MAX_VALUE / 4
                    || maxOutParticles > Integer.MAX_VALUE / BYTES_PER_PARTICLE) {
                return null;
            }
            if (particleCount > 0 && particles.length < particleCount * PARTICLE_FLOATS) {
                return null;
            }
            if (planeCount > 0 && planes.length < planeCount * 4) {
                return null;
            }
            if (cameraRight.length < 3 || cameraUp.length < 3) {
                return null;
            }
            if (!RenderTuning.nativeParticlePackingEnabled() || !BackendGuard.isVulkan()) {
                return null;
            }
            NativeBridge bridge = NativeBridge.get();
            if (!bridge.available()) {
                return null;
            }
            if (particleCount == 0 || maxOutParticles == 0) {
                return new Result(0, new byte[0]);
            }
            long capacity = (long) maxOutParticles * BYTES_PER_PARTICLE;
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment particleSegment = arena.allocate(
                        ValueLayout.JAVA_FLOAT, (long) particleCount * PARTICLE_FLOATS);
                int particleFloats = particleCount * PARTICLE_FLOATS;
                for (int i = 0; i < particleFloats; i++) {
                    particleSegment.setAtIndex(ValueLayout.JAVA_FLOAT, i, particles[i]);
                }
                MemorySegment planeSegment = arena.allocate(
                        ValueLayout.JAVA_FLOAT, Math.max(1, planeCount * 4));
                int planeFloats = planeCount * 4;
                for (int i = 0; i < planeFloats; i++) {
                    planeSegment.setAtIndex(ValueLayout.JAVA_FLOAT, i, planes[i]);
                }
                MemorySegment rightSegment = arena.allocate(ValueLayout.JAVA_FLOAT, 3);
                MemorySegment upSegment = arena.allocate(ValueLayout.JAVA_FLOAT, 3);
                for (int i = 0; i < 3; i++) {
                    rightSegment.setAtIndex(ValueLayout.JAVA_FLOAT, i, cameraRight[i]);
                    upSegment.setAtIndex(ValueLayout.JAVA_FLOAT, i, cameraUp[i]);
                }
                MemorySegment outVertices = arena.allocate(ValueLayout.JAVA_BYTE, capacity);
                MemorySegment outCount = arena.allocate(ValueLayout.JAVA_INT, 1);
                int written = bridge.packParticles(
                        particleSegment, particleCount,
                        planeSegment, planeCount,
                        rightSegment, upSegment,
                        maxOutParticles,
                        outVertices, capacity,
                        outCount);
                if (written < 0) {
                    return null;
                }
                int emitted = outCount.get(ValueLayout.JAVA_INT, 0);
                if (emitted < 0 || emitted > maxOutParticles
                        || written != emitted * BYTES_PER_PARTICLE) {
                    return null;
                }
                byte[] result = new byte[written];
                if (written > 0) {
                    MemorySegment.copy(outVertices, ValueLayout.JAVA_BYTE, 0L, result, 0, written);
                }
                return new Result(emitted, result);
            }
        } catch (Throwable ignored) {
            return null;
        }
    }
}
