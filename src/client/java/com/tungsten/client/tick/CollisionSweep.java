package com.tungsten.client.tick;

import com.tungsten.client.platform.BackendGuard;
import com.tungsten.platform.NativeBridge;
import com.tungsten.render.RenderTuning;
import net.minecraft.world.phys.AABB;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.List;

/**
 * Conservative swept-AABB helper backed by the native batch routine. Invalid
 * inputs, disabled switches, non-Vulkan backends, and native errors all return
 * {@code null} so callers can fall back to vanilla collision handling.
 */
public final class CollisionSweep {
    private static final int QUERY_STRIDE = 9;
    private static final int BOX_STRIDE = 6;

    public record Hit(float time, int boxIndex) {
    }

    private CollisionSweep() {
    }

    public static Hit sweep(AABB movingBox, double dx, double dy, double dz, List<AABB> boxes) {
        if (movingBox == null || boxes == null) {
            return null;
        }
        int count = boxes.size();
        if (count < 0 || count > 1_000_000) {
            return null;
        }
        float[] query = new float[QUERY_STRIDE];
        query[0] = (float) movingBox.minX;
        query[1] = (float) movingBox.minY;
        query[2] = (float) movingBox.minZ;
        query[3] = (float) movingBox.maxX;
        query[4] = (float) movingBox.maxY;
        query[5] = (float) movingBox.maxZ;
        query[6] = (float) dx;
        query[7] = (float) dy;
        query[8] = (float) dz;
        float[] bounds = new float[count * BOX_STRIDE];
        int offset = 0;
        for (AABB box : boxes) {
            if (box == null) {
                return null;
            }
            bounds[offset++] = (float) box.minX;
            bounds[offset++] = (float) box.minY;
            bounds[offset++] = (float) box.minZ;
            bounds[offset++] = (float) box.maxX;
            bounds[offset++] = (float) box.maxY;
            bounds[offset++] = (float) box.maxZ;
        }
        return sweep(query, bounds, count);
    }

    public static Hit sweep(float[] query, float[] boxes, int boxCount) {
        try {
            if (!RenderTuning.nativeCollisionEnabled() || !BackendGuard.isVulkan()) {
                return null;
            }
            NativeBridge bridge = NativeBridge.get();
            if (!bridge.available()) {
                return null;
            }
            if (!validQuery(query) || !validBoxes(boxes, boxCount)) {
                return null;
            }
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment querySegment = arena.allocate(ValueLayout.JAVA_FLOAT, QUERY_STRIDE);
                for (int i = 0; i < QUERY_STRIDE; i++) {
                    querySegment.setAtIndex(ValueLayout.JAVA_FLOAT, i, query[i]);
                }
                MemorySegment boxesSegment = arena.allocate(
                        ValueLayout.JAVA_FLOAT, Math.max(1, boxCount * BOX_STRIDE));
                for (int i = 0; i < boxCount * BOX_STRIDE; i++) {
                    boxesSegment.setAtIndex(ValueLayout.JAVA_FLOAT, i, boxes[i]);
                }
                MemorySegment times = arena.allocate(ValueLayout.JAVA_FLOAT, 1);
                MemorySegment indices = arena.allocate(ValueLayout.JAVA_INT, 1);
                int hits = bridge.aabbSweepBatch(
                        querySegment, 1L,
                        boxesSegment, boxCount,
                        times, indices);
                if (hits <= 0) {
                    return null;
                }
                float time = times.getAtIndex(ValueLayout.JAVA_FLOAT, 0);
                int index = indices.getAtIndex(ValueLayout.JAVA_INT, 0);
                if (index < 0 || index >= boxCount || !Float.isFinite(time) || time < 0.0f || time > 1.0f) {
                    return null;
                }
                return new Hit(time, index);
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean validQuery(float[] query) {
        if (query == null || query.length < QUERY_STRIDE) {
            return false;
        }
        for (int i = 0; i < QUERY_STRIDE; i++) {
            if (!Float.isFinite(query[i])) {
                return false;
            }
        }
        return query[0] <= query[3] && query[1] <= query[4] && query[2] <= query[5];
    }

    private static boolean validBoxes(float[] boxes, int boxCount) {
        if (boxCount < 0 || boxCount > 1_000_000) {
            return false;
        }
        if (boxCount == 0) {
            return true;
        }
        if (boxes == null || boxes.length < boxCount * BOX_STRIDE) {
            return false;
        }
        for (int box = 0; box < boxCount; box++) {
            int base = box * BOX_STRIDE;
            for (int i = 0; i < BOX_STRIDE; i++) {
                if (!Float.isFinite(boxes[base + i])) {
                    return false;
                }
            }
            if (boxes[base] > boxes[base + 3]
                    || boxes[base + 1] > boxes[base + 4]
                    || boxes[base + 2] > boxes[base + 5]) {
                return false;
            }
        }
        return true;
    }
}
