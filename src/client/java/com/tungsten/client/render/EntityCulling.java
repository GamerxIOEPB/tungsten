package com.tungsten.client.render;

import com.tungsten.client.mixin.FrustumAccessor;
import com.tungsten.client.mixin.FrustumIntersectionAccessor;
import com.tungsten.client.platform.BackendGuard;
import com.tungsten.platform.NativeBridge;
import com.tungsten.render.RenderTuning;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import org.joml.FrustumIntersection;
import org.joml.Vector4f;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/** Native replacement for the per-entity frustum/AABB test. */
public final class EntityCulling {
    private static final int PLANE_COUNT = 6;
    private static final int PLANE_FLOATS = PLANE_COUNT * 4;
    private static final int BOX_FLOATS = 6;

    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    private EntityCulling() {
    }

    private static final class Scratch {
        final Arena arena = Arena.ofAuto();
        final MemorySegment box = arena.allocate(ValueLayout.JAVA_FLOAT, BOX_FLOATS);
        final MemorySegment planes = arena.allocate(ValueLayout.JAVA_FLOAT, PLANE_FLOATS);
        final MemorySegment visible = arena.allocate(ValueLayout.JAVA_BYTE, 1);
    }

    public static boolean isVisible(Frustum frustum, AABB box) {
        try {
            if (frustum == null || box == null) {
                return false;
            }
            if (!RenderTuning.nativeCullingEnabled() || !BackendGuard.isVulkan()) {
                return frustum.isVisible(box);
            }
            NativeBridge bridge = NativeBridge.get();
            if (!bridge.available()) {
                return frustum.isVisible(box);
            }
            if (!validBox(box)) {
                return frustum.isVisible(box);
            }
            FrustumAccessor accessor = (FrustumAccessor) (Object) frustum;
            FrustumIntersection intersection = accessor.tungsten$getIntersection();
            if (intersection == null) {
                return frustum.isVisible(box);
            }
            Vector4f[] planes = ((FrustumIntersectionAccessor) (Object) intersection).tungsten$getPlanes();
            if (planes == null || planes.length < PLANE_COUNT) {
                return frustum.isVisible(box);
            }
            double camX = accessor.tungsten$getCamX();
            double camY = accessor.tungsten$getCamY();
            double camZ = accessor.tungsten$getCamZ();
            if (!Double.isFinite(camX) || !Double.isFinite(camY) || !Double.isFinite(camZ)) {
                return frustum.isVisible(box);
            }
            float minX = (float) (box.minX - camX);
            float minY = (float) (box.minY - camY);
            float minZ = (float) (box.minZ - camZ);
            float maxX = (float) (box.maxX - camX);
            float maxY = (float) (box.maxY - camY);
            float maxZ = (float) (box.maxZ - camZ);
            if (!Float.isFinite(minX) || !Float.isFinite(minY) || !Float.isFinite(minZ)
                    || !Float.isFinite(maxX) || !Float.isFinite(maxY) || !Float.isFinite(maxZ)
                    || minX > maxX || minY > maxY || minZ > maxZ) {
                return frustum.isVisible(box);
            }
            Scratch scratch = SCRATCH.get();
            float[] boxValues = {minX, minY, minZ, maxX, maxY, maxZ};
            for (int i = 0; i < BOX_FLOATS; i++) {
                scratch.box.setAtIndex(ValueLayout.JAVA_FLOAT, i, boxValues[i]);
            }
            for (int i = 0; i < PLANE_COUNT; i++) {
                Vector4f plane = planes[i];
                if (plane == null
                        || !Float.isFinite(plane.x) || !Float.isFinite(plane.y)
                        || !Float.isFinite(plane.z) || !Float.isFinite(plane.w)) {
                    return frustum.isVisible(box);
                }
                int base = i * 4;
                scratch.planes.setAtIndex(ValueLayout.JAVA_FLOAT, base, plane.x);
                scratch.planes.setAtIndex(ValueLayout.JAVA_FLOAT, base + 1, plane.y);
                scratch.planes.setAtIndex(ValueLayout.JAVA_FLOAT, base + 2, plane.z);
                scratch.planes.setAtIndex(ValueLayout.JAVA_FLOAT, base + 3, plane.w);
            }
            int result = bridge.cullFrustumBatch(
                    scratch.box, 1L,
                    scratch.planes, PLANE_COUNT,
                    scratch.visible, 1L);
            if (result < 0) {
                return frustum.isVisible(box);
            }
            if (result == 0) {
                return false;
            }
            return scratch.visible.get(ValueLayout.JAVA_BYTE, 0) != 0;
        } catch (Throwable ignored) {
            try {
                return frustum != null && box != null && frustum.isVisible(box);
            } catch (Throwable ignoredAgain) {
                return false;
            }
        }
    }

    private static boolean validBox(AABB box) {
        double[] values = {
                box.minX, box.minY, box.minZ,
                box.maxX, box.maxY, box.maxZ
        };
        for (double value : values) {
            if (!Double.isFinite(value)) {
                return false;
            }
        }
        return box.minX <= box.maxX && box.minY <= box.maxY && box.minZ <= box.maxZ;
    }
}
