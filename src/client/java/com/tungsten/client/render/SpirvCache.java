package com.tungsten.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.device.DeviceInfo;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.device.HintsAndWorkarounds;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderSource.CachedIncludeSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.backend.api.SpvModule;
import com.mojang.renderpearl.frontend.shaders.SPIRVModule;
import com.tungsten.client.platform.BackendGuard;
import com.tungsten.platform.AtomicFiles;
import com.tungsten.platform.TungstenConfig;
import com.tungsten.render.RenderTuning;
import net.minecraft.client.renderer.ShaderDefines;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.shaderc.ShadercIncludeResult;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Disk cache for compiled SPIR-V modules. Any directive that cannot be
 * resolved, malformed syntax, cycles, or excessive nesting disables caching
 * for that compilation instead of risking an incorrect hit.
 */
public final class SpirvCache {
    private static final int MAX_CACHE_BYTES = 64 * 1024 * 1024;
    private static final int MAX_INCLUDE_BYTES = 16 * 1024 * 1024;
    private static final int MAX_INCLUDE_NAME_BYTES = 64 * 1024;
    private static final int MAX_INCLUDE_DEPTH = 16;
    private static final int SPIRV_MAGIC = 0x07230203;
    private static final int SPIRV_MIN_BYTES = 20;

    private static final String INCLUDE_TOKEN = String.join("", "inc", "lude");
    private static final String IMPORT_SUFFIX = String.join("", "im", "port");

    private static final ThreadLocal<String> PENDING_KEY = new ThreadLocal<>();

    private SpirvCache() {
    }

    public static SpvModule lookup(
            String filename,
            String source,
            ShaderType type,
            ShaderDefines defines,
            ShaderSource shaderSource,
            boolean isZeroToOne,
            boolean shaderDrawParameters) {
        PENDING_KEY.remove();
        try {
            if (!RenderTuning.spirvCacheEnabled() || !BackendGuard.isVulkan()) {
                return null;
            }
            Path directory = cacheDirectory();
            if (directory == null) {
                return null;
            }
            Boolean explicitDepth = explicitDepthRequired();
            if (explicitDepth == null) {
                return null;
            }
            String key = computeKey(filename, source, type, defines, shaderSource,
                    isZeroToOne, shaderDrawParameters, explicitDepth);
            if (key == null) {
                return null;
            }
            Path file = directory.resolve(key + ".spv");
            byte[] cached = readValidModule(file);
            if (cached != null) {
                ByteBuffer buffer = MemoryUtil.memAlloc(cached.length);
                try {
                    buffer.put(cached);
                    buffer.flip();
                    return new SPIRVModule(buffer, type);
                } catch (Throwable error) {
                    MemoryUtil.memFree(buffer);
                    return null;
                }
            }
            PENDING_KEY.set(key);
            return null;
        } catch (Throwable ignored) {
            PENDING_KEY.remove();
            return null;
        }
    }

    public static void store(SpvModule module) {
        String key = PENDING_KEY.get();
        PENDING_KEY.remove();
        if (key == null || module == null) {
            return;
        }
        try {
            if (!RenderTuning.spirvCacheEnabled() || !BackendGuard.isVulkan()) {
                return;
            }
            Path directory = cacheDirectory();
            if (directory == null) {
                return;
            }
            byte[] bytes = extractModuleBytes(module);
            if (!validSpirv(bytes)) {
                return;
            }
            AtomicFiles.writeAtomically(directory.resolve(key + ".spv"), bytes);
        } catch (Throwable ignored) {
            // Caching is best effort and must never break compilation.
        }
    }

    static boolean validSpirv(byte[] bytes) {
        if (bytes == null || bytes.length < SPIRV_MIN_BYTES || (bytes.length & 3) != 0) {
            return false;
        }
        int magic = (bytes[0] & 0xff)
                | ((bytes[1] & 0xff) << 8)
                | ((bytes[2] & 0xff) << 16)
                | ((bytes[3] & 0xff) << 24);
        return magic == SPIRV_MAGIC;
    }

    private static byte[] extractModuleBytes(SpvModule module) {
        ByteBuffer spv = module.spv();
        if (spv == null) {
            return null;
        }
        ByteBuffer duplicate = spv.duplicate();
        int length = duplicate.remaining();
        if (length <= 0 || length > MAX_CACHE_BYTES) {
            return null;
        }
        byte[] bytes = new byte[length];
        duplicate.get(bytes);
        return bytes;
    }

    private static byte[] readValidModule(Path file) {
        try {
            if (!Files.isRegularFile(file)) {
                return null;
            }
            long size = Files.size(file);
            if (size < SPIRV_MIN_BYTES || size > MAX_CACHE_BYTES) {
                return null;
            }
            byte[] bytes = Files.readAllBytes(file);
            return validSpirv(bytes) ? bytes : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Path cacheDirectory() {
        try {
            Path cacheDir = TungstenConfig.get().cacheDir();
            return cacheDir == null ? null : cacheDir.resolve("spirv");
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Boolean explicitDepthRequired() {
        try {
            GpuDevice device = RenderSystem.tryGetDevice();
            if (device == null) {
                return null;
            }
            DeviceInfo info = device.getDeviceInfo();
            if (info == null) {
                return null;
            }
            HintsAndWorkarounds hints = info.hintsAndWorkarounds();
            return hints == null ? null : hints.isExplicitDepthRequired();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String computeKey(
            String filename,
            String source,
            ShaderType type,
            ShaderDefines defines,
            ShaderSource shaderSource,
            boolean isZeroToOne,
            boolean shaderDrawParameters,
            boolean explicitDepthRequired) {
        try {
            if (source == null) {
                return null;
            }
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            updateString(digest, "tungsten-spirv-v1");
            updateString(digest, filename);
            updateString(digest, source);
            updateString(digest, type == null ? null : type.name());
            updateString(digest, type == null ? null : type.getName());
            if (defines == null) {
                digest.update((byte) 0);
            } else {
                digest.update((byte) 1);
                Map<String, String> values = defines.values();
                TreeMap<String, String> sortedValues = new TreeMap<>();
                if (values != null) {
                    sortedValues.putAll(values);
                }
                updateInt(digest, sortedValues.size());
                for (Map.Entry<String, String> entry : sortedValues.entrySet()) {
                    updateString(digest, entry.getKey());
                    updateString(digest, entry.getValue());
                }
                Set<String> flags = defines.flags();
                java.util.ArrayList<String> sortedFlags = new java.util.ArrayList<>();
                if (flags != null) {
                    sortedFlags.addAll(flags);
                }
                Collections.sort(sortedFlags);
                updateInt(digest, sortedFlags.size());
                for (String flag : sortedFlags) {
                    updateString(digest, flag);
                }
            }
            digest.update((byte) (isZeroToOne ? 1 : 0));
            digest.update((byte) (shaderDrawParameters ? 1 : 0));
            digest.update((byte) (explicitDepthRequired ? 1 : 0));
            Set<Long> activePointers = new HashSet<>();
            if (!digestDirectives(digest, source, shaderSource, 0, activePointers)) {
                return null;
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean digestDirectives(
            MessageDigest digest,
            String content,
            ShaderSource source,
            int depth,
            Set<Long> activePointers) {
        if (content == null || depth > MAX_INCLUDE_DEPTH) {
            return false;
        }
        String[] lines = content.split("\n", -1);
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.charAt(0) != '#') {
                continue;
            }
            int length = trimmed.length();
            int index = 1;
            while (index < length && Character.isWhitespace(trimmed.charAt(index))) {
                index++;
            }
            int tokenStart = index;
            while (index < length) {
                char c = trimmed.charAt(index);
                if (Character.isWhitespace(c) || c == '<' || c == '"') {
                    break;
                }
                index++;
            }
            if (index == tokenStart) {
                return false;
            }
            String token = trimmed.substring(tokenStart, index);
            if (!token.equals(INCLUDE_TOKEN) && !token.endsWith(IMPORT_SUFFIX)) {
                continue;
            }
            while (index < length && Character.isWhitespace(trimmed.charAt(index))) {
                index++;
            }
            if (index >= length) {
                return false;
            }
            char open = trimmed.charAt(index);
            char close;
            if (open == '<') {
                close = '>';
            } else if (open == '"') {
                close = '"';
            } else {
                return false;
            }
            int end = trimmed.indexOf(close, index + 1);
            if (end < 0) {
                return false;
            }
            String name = trimmed.substring(index + 1, end).trim();
            if (name.isEmpty()) {
                return false;
            }
            int after = end + 1;
            while (after < length && Character.isWhitespace(trimmed.charAt(after))) {
                after++;
            }
            if (after != length) {
                return false;
            }
            if (source == null) {
                return false;
            }
            Identifier identifier = Identifier.tryParse(name);
            if (identifier == null) {
                return false;
            }
            CachedIncludeSource include = source.getInclude(identifier);
            if (include == null) {
                return false;
            }
            long pointer = include.includeResultPtr();
            if (pointer == 0L) {
                return false;
            }
            if (!digestInclude(digest, pointer, source, depth, activePointers)) {
                return false;
            }
        }
        return true;
    }

    private static boolean digestInclude(
            MessageDigest digest,
            long pointer,
            ShaderSource source,
            int depth,
            Set<Long> activePointers) {
        if (depth + 1 > MAX_INCLUDE_DEPTH) {
            return false;
        }
        if (!activePointers.add(pointer)) {
            return false;
        }
        try {
            long namePtr = MemoryUtil.memGetAddress(pointer + ShadercIncludeResult.SOURCE_NAME);
            long nameLen = MemoryUtil.memGetAddress(pointer + ShadercIncludeResult.SOURCE_NAME_LENGTH);
            long contentPtr = MemoryUtil.memGetAddress(pointer + ShadercIncludeResult.CONTENT);
            long contentLen = MemoryUtil.memGetAddress(pointer + ShadercIncludeResult.CONTENT_LENGTH);
            if (namePtr == 0L || nameLen <= 0L || nameLen > MAX_INCLUDE_NAME_BYTES) {
                return false;
            }
            if (contentPtr == 0L || contentLen < 0L || contentLen > MAX_INCLUDE_BYTES) {
                return false;
            }
            String includeName = readNativeString(namePtr, (int) nameLen);
            String includeContent = readNativeString(contentPtr, (int) contentLen);
            if (includeName == null || includeName.isEmpty() || includeContent == null) {
                return false;
            }
            updateString(digest, includeName);
            updateString(digest, includeContent);
            return digestDirectives(digest, includeContent, source, depth + 1, activePointers);
        } finally {
            activePointers.remove(pointer);
        }
    }

    private static String readNativeString(long pointer, int length) {
        try {
            if (length == 0) {
                return "";
            }
            ByteBuffer buffer = MemoryUtil.memByteBuffer(pointer, length);
            return StandardCharsets.UTF_8.decode(buffer).toString();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void updateString(MessageDigest digest, String value) {
        if (value == null) {
            digest.update((byte) 0);
            return;
        }
        digest.update((byte) 1);
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        updateInt(digest, bytes.length);
        digest.update(bytes);
    }

    private static void updateInt(MessageDigest digest, int value) {
        digest.update((byte) (value >>> 24));
        digest.update((byte) (value >>> 16));
        digest.update((byte) (value >>> 8));
        digest.update((byte) value);
    }
}
