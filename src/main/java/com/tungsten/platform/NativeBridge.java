package com.tungsten.platform;

import com.tungsten.Tungsten;

import java.io.IOException;
import java.io.InputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Java 25 FFM binding for the bundled Rust library. Any failure to extract,
 * load, or validate the library leaves the bridge cleanly unavailable so all
 * callers fall back to vanilla behaviour.
 */
public final class NativeBridge {
    public static final int HEALTH_MAGIC = 0x54554E47;
    public static final int ABI_VERSION = 1;
    public static final int CPU_SETSIZE = 1024;

    private static final Linker LINKER = Linker.nativeLinker();
    private static final Arena LIBRARY_ARENA = Arena.global();
    private static final AtomicBoolean FAILURE_LOGGED = new AtomicBoolean();

    private static final class Holder {
        static final NativeBridge INSTANCE = load();
    }

    private final boolean available;
    private final String unavailableReason;
    private final MethodHandle healthCheck;
    private final MethodHandle abiVersion;
    private final MethodHandle currentCpu;
    private final MethodHandle pinCurrentThread;
    private final MethodHandle cullFrustumBatch;
    private final MethodHandle aabbSweepBatch;
    private final MethodHandle packVertices;
    private final MethodHandle packParticles;

    private NativeBridge(
            boolean available,
            String unavailableReason,
            MethodHandle healthCheck,
            MethodHandle abiVersion,
            MethodHandle currentCpu,
            MethodHandle pinCurrentThread,
            MethodHandle cullFrustumBatch,
            MethodHandle aabbSweepBatch,
            MethodHandle packVertices,
            MethodHandle packParticles) {
        this.available = available;
        this.unavailableReason = unavailableReason;
        this.healthCheck = healthCheck;
        this.abiVersion = abiVersion;
        this.currentCpu = currentCpu;
        this.pinCurrentThread = pinCurrentThread;
        this.cullFrustumBatch = cullFrustumBatch;
        this.aabbSweepBatch = aabbSweepBatch;
        this.packVertices = packVertices;
        this.packParticles = packParticles;
    }

    public static NativeBridge get() {
        return Holder.INSTANCE;
    }

    private static NativeBridge load() {
        try {
            byte[] libraryBytes = readResource();
            if (libraryBytes == null || libraryBytes.length == 0) {
                return unavailable("bundled native library resource is missing");
            }
            String hash = sha256Hex(libraryBytes);
            Path temp = Paths.get(System.getProperty("java.io.tmpdir", "/tmp"), "tungsten-" + hash + ".so");
            if (!Files.isRegularFile(temp) || !filesMatch(temp, libraryBytes)) {
                AtomicFiles.writeAtomically(temp, libraryBytes);
            }
            try {
                System.load(temp.toAbsolutePath().toString());
            } catch (UnsatisfiedLinkError alreadyLoaded) {
                // A previous class loader may have loaded this exact path; the
                // symbol lookup below still resolves it.
            }

            SymbolLookup lookup = resolveLookup(temp);
            MethodHandle health = downcall(lookup, "tungsten_health_check",
                    FunctionDescriptor.of(ValueLayout.JAVA_INT));
            MethodHandle abi = downcall(lookup, "tungsten_abi_version",
                    FunctionDescriptor.of(ValueLayout.JAVA_INT));
            MethodHandle currentCpu = downcall(lookup, "tungsten_current_cpu",
                    FunctionDescriptor.of(ValueLayout.JAVA_INT));
            MethodHandle pin = downcall(lookup, "tungsten_pin_current_thread",
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG));
            MethodHandle cull = downcall(lookup, "tungsten_cull_frustum_batch_avx2",
                    FunctionDescriptor.of(ValueLayout.JAVA_INT,
                            ValueLayout.ADDRESS, ValueLayout.JAVA_LONG,
                            ValueLayout.ADDRESS, ValueLayout.JAVA_LONG,
                            ValueLayout.ADDRESS, ValueLayout.JAVA_LONG));
            MethodHandle sweep = downcall(lookup, "tungsten_aabb_sweep_batch",
                    FunctionDescriptor.of(ValueLayout.JAVA_INT,
                            ValueLayout.ADDRESS, ValueLayout.JAVA_LONG,
                            ValueLayout.ADDRESS, ValueLayout.JAVA_LONG,
                            ValueLayout.ADDRESS, ValueLayout.ADDRESS));
            MethodHandle vertices = downcall(lookup, "tungsten_pack_vertices_16b",
                    FunctionDescriptor.of(ValueLayout.JAVA_INT,
                            ValueLayout.ADDRESS, ValueLayout.JAVA_LONG,
                            ValueLayout.ADDRESS, ValueLayout.JAVA_LONG));
            MethodHandle particles = downcall(lookup, "tungsten_pack_particles",
                    FunctionDescriptor.of(ValueLayout.JAVA_INT,
                            ValueLayout.ADDRESS, ValueLayout.JAVA_LONG,
                            ValueLayout.ADDRESS, ValueLayout.JAVA_LONG,
                            ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                            ValueLayout.JAVA_LONG,
                            ValueLayout.ADDRESS, ValueLayout.JAVA_LONG,
                            ValueLayout.ADDRESS));

            int healthValue = (int) health.invokeExact();
            int abiValue = (int) abi.invokeExact();
            if (healthValue != HEALTH_MAGIC || abiValue != ABI_VERSION) {
                return unavailable("native handshake mismatch: health=0x"
                        + Integer.toHexString(healthValue) + " abi=" + abiValue);
            }
            Tungsten.LOGGER.info("Loaded Tungsten native core (abi {}, {} bytes, sha256 {})",
                    abiValue, libraryBytes.length, hash.substring(0, 12));
            return new NativeBridge(true, null, health, abi, currentCpu, pin, cull, sweep, vertices, particles);
        } catch (Throwable error) {
            return unavailable(error.getClass().getSimpleName() + ": " + error.getMessage());
        }
    }

    private static SymbolLookup resolveLookup(Path path) {
        SymbolLookup loader = SymbolLookup.loaderLookup();
        if (loader.find("tungsten_health_check").isPresent()) {
            return loader;
        }
        return SymbolLookup.libraryLookup(path.toAbsolutePath(), LIBRARY_ARENA);
    }

    private static MethodHandle downcall(SymbolLookup lookup, String name, FunctionDescriptor descriptor) {
        Optional<MemorySegment> symbol = lookup.find(name);
        if (symbol.isEmpty()) {
            throw new IllegalStateException("missing native symbol " + name);
        }
        return LINKER.downcallHandle(symbol.get(), descriptor);
    }

    private static NativeBridge unavailable(String reason) {
        if (FAILURE_LOGGED.compareAndSet(false, true)) {
            Tungsten.LOGGER.warn("Tungsten native core unavailable; using vanilla fallbacks ({})", reason);
        }
        return new NativeBridge(false, reason, null, null, null, null, null, null, null, null);
    }

    private static byte[] readResource() throws IOException {
        try (InputStream stream = NativeBridge.class.getResourceAsStream("/natives/libcore.so")) {
            return stream == null ? null : stream.readAllBytes();
        }
    }

    private static boolean filesMatch(Path path, byte[] expected) {
        try {
            return Files.size(path) == expected.length && java.util.Arrays.equals(Files.readAllBytes(path), expected);
        } catch (IOException error) {
            return false;
        }
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    public boolean available() {
        return available;
    }

    public String unavailableReason() {
        return unavailableReason;
    }

    public int healthCheck() {
        if (!available) {
            return 0;
        }
        try {
            return (int) healthCheck.invokeExact();
        } catch (Throwable error) {
            return 0;
        }
    }

    public int abiVersion() {
        if (!available) {
            return 0;
        }
        try {
            return (int) abiVersion.invokeExact();
        } catch (Throwable error) {
            return 0;
        }
    }

    public int currentCpu() {
        if (!available) {
            return -1;
        }
        try {
            return (int) currentCpu.invokeExact();
        } catch (Throwable error) {
            return -1;
        }
    }

    public int pinCurrentThread(int[] cpus) {
        if (!available || cpus == null || cpus.length == 0 || cpus.length > CPU_SETSIZE) {
            return -22;
        }
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment segment = arena.allocate(ValueLayout.JAVA_INT, cpus.length);
            for (int i = 0; i < cpus.length; i++) {
                segment.setAtIndex(ValueLayout.JAVA_INT, i, cpus[i]);
            }
            return (int) pinCurrentThread.invokeExact(segment, (long) cpus.length);
        } catch (Throwable error) {
            return -1;
        }
    }

    public int cullFrustumBatch(
            MemorySegment aabbs, long aabbCount,
            MemorySegment planes, long planeCount,
            MemorySegment outVisible, long outLen) {
        if (!available || aabbs == null || outVisible == null || planes == null) {
            return -22;
        }
        try {
            return (int) cullFrustumBatch.invokeExact(aabbs, aabbCount, planes, planeCount, outVisible, outLen);
        } catch (Throwable error) {
            return -1;
        }
    }

    public int aabbSweepBatch(
            MemorySegment queries, long queryCount,
            MemorySegment boxes, long boxCount,
            MemorySegment outTimes, MemorySegment outIndices) {
        if (!available || queries == null || outTimes == null || outIndices == null || boxes == null) {
            return -22;
        }
        try {
            return (int) aabbSweepBatch.invokeExact(queries, queryCount, boxes, boxCount, outTimes, outIndices);
        } catch (Throwable error) {
            return -1;
        }
    }

    public int packVertices16b(
            MemorySegment src, long vertexCount,
            MemorySegment dst, long dstLength) {
        if (!available || src == null || dst == null) {
            return -22;
        }
        try {
            return (int) packVertices.invokeExact(src, vertexCount, dst, dstLength);
        } catch (Throwable error) {
            return -1;
        }
    }

    public int packParticles(
            MemorySegment particles, long particleCount,
            MemorySegment planes, long planeCount,
            MemorySegment cameraRight, MemorySegment cameraUp,
            long maxOutParticles,
            MemorySegment outVertices, long outVertexCapacity,
            MemorySegment outParticleCount) {
        if (!available || outParticleCount == null || cameraRight == null || cameraUp == null
                || particles == null || planes == null || outVertices == null) {
            return -22;
        }
        try {
            return (int) packParticles.invokeExact(
                    particles, particleCount,
                    planes, planeCount,
                    cameraRight, cameraUp,
                    maxOutParticles,
                    outVertices, outVertexCapacity,
                    outParticleCount);
        } catch (Throwable error) {
            return -1;
        }
    }
}
