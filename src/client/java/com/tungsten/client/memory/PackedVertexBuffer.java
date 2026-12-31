package com.tungsten.client.memory;

import com.tungsten.client.platform.BackendGuard;
import com.tungsten.platform.NativeBridge;
import com.tungsten.render.RenderTuning;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/** Config-gated 16-byte vertex packer with a nullable fallback path. */
public final class PackedVertexBuffer {
    public static final int UNPACKED_FLOATS = 12;
    public static final int PACKED_BYTES = 16;

    private PackedVertexBuffer() {
    }

    /**
     * Packs {@code vertexCount} unpacked vertices into 16-byte quantized
     * vertices. Returns {@code null} when disabled, unavailable, or invalid so
     * the caller can use the vanilla path.
     */
    public static byte[] pack(float[] vertices, int vertexCount) {
        try {
            if (vertices == null || vertexCount < 0) {
                return null;
            }
            if (vertexCount > Integer.MAX_VALUE / PACKED_BYTES
                    || vertexCount > Integer.MAX_VALUE / UNPACKED_FLOATS) {
                return null;
            }
            if (vertexCount > 0 && vertices.length < vertexCount * UNPACKED_FLOATS) {
                return null;
            }
            if (!RenderTuning.nativeVertexPackingEnabled() || !BackendGuard.isVulkan()) {
                return null;
            }
            NativeBridge bridge = NativeBridge.get();
            if (!bridge.available()) {
                return null;
            }
            if (vertexCount == 0) {
                return new byte[0];
            }
            int outputBytes = vertexCount * PACKED_BYTES;
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment source = arena.allocate(
                        ValueLayout.JAVA_FLOAT, (long) vertexCount * UNPACKED_FLOATS);
                int sourceLength = vertexCount * UNPACKED_FLOATS;
                for (int i = 0; i < sourceLength; i++) {
                    source.setAtIndex(ValueLayout.JAVA_FLOAT, i, vertices[i]);
                }
                MemorySegment destination = arena.allocate(ValueLayout.JAVA_BYTE, outputBytes);
                int written = bridge.packVertices16b(source, vertexCount, destination, outputBytes);
                if (written != outputBytes) {
                    return null;
                }
                byte[] result = new byte[outputBytes];
                MemorySegment.copy(destination, ValueLayout.JAVA_BYTE, 0L, result, 0, outputBytes);
                return result;
            }
        } catch (Throwable ignored) {
            return null;
        }
    }
}
