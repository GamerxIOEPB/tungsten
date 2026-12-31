package com.tungsten.client.render;

import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.tungsten.Tungsten;
import com.tungsten.platform.AtomicFiles;
import com.tungsten.platform.TungstenConfig;
import com.tungsten.render.RenderTuning;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkAllocationCallbacks;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkGraphicsPipelineCreateInfo;
import org.lwjgl.vulkan.VkPhysicalDevice;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;
import org.lwjgl.vulkan.VkPipelineCacheCreateInfo;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.LongBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Manages one persistent Vulkan pipeline cache per logical device. Cache files
 * are validated against the physical device identity before use and written
 * via atomic replacement on shutdown.
 */
public final class PipelineCacheManager {
    public static final int HEADER_SIZE = 32;
    public static final int HEADER_VERSION = 1;
    public static final int MAX_CACHE_FILE_BYTES = 8 * 1024 * 1024;
    private static final int MAX_CACHE_DATA_BYTES = MAX_CACHE_FILE_BYTES - HEADER_SIZE;
    private static final int VK_SUCCESS = 0;

    private static final Map<Long, State> STATES = new HashMap<>();

    private static final class State {
        final VkDevice device;
        long cache;
        final int vendorId;
        final int deviceId;
        final byte[] uuid;

        State(VkDevice device, long cache, int vendorId, int deviceId, byte[] uuid) {
            this.device = device;
            this.cache = cache;
            this.vendorId = vendorId;
            this.deviceId = deviceId;
            this.uuid = uuid;
        }
    }

    private PipelineCacheManager() {
    }

    public static synchronized void prepare(VulkanDevice vulkanDevice) {
        try {
            if (vulkanDevice == null) {
                return;
            }
            VkDevice device = vulkanDevice.vkDevice();
            if (device == null) {
                return;
            }
            if (!RenderTuning.pipelineCacheEnabled()) {
                return;
            }
            long key = device.address();
            if (STATES.containsKey(key)) {
                return;
            }
            VkPhysicalDevice physical = device.getPhysicalDevice();
            if (physical == null) {
                return;
            }
            int vendorId;
            int deviceId;
            byte[] uuid = new byte[16];
            VkPhysicalDeviceProperties properties = VkPhysicalDeviceProperties.calloc();
            try {
                VK10.vkGetPhysicalDeviceProperties(physical, properties);
                vendorId = properties.vendorID();
                deviceId = properties.deviceID();
                for (int i = 0; i < 16; i++) {
                    uuid[i] = properties.pipelineCacheUUID(i);
                }
            } finally {
                properties.free();
            }
            Path file = cacheFile();
            byte[] initialData = file == null ? null : loadInitialData(file, vendorId, deviceId, uuid);
            long handle = createCache(device, initialData);
            STATES.put(key, new State(device, handle, vendorId, deviceId, uuid));
        } catch (Throwable ignored) {
            // A cache is optional; pipeline compilation continues without it.
        }
    }

    public static synchronized int createGraphicsPipelines(
            VkDevice device,
            long pipelineCache,
            VkGraphicsPipelineCreateInfo.Buffer createInfos,
            VkAllocationCallbacks allocator,
            LongBuffer pipelines) {
        long resolved = pipelineCache;
        State state = null;
        try {
            if (device != null && RenderTuning.pipelineCacheEnabled()) {
                state = STATES.get(device.address());
                if (state != null && state.cache != 0L) {
                    resolved = state.cache;
                }
            }
        } catch (Throwable ignored) {
            state = null;
        }
        int result = VK12.vkCreateGraphicsPipelines(device, resolved, createInfos, allocator, pipelines);
        if (result != VK_SUCCESS && resolved != 0L) {
            try {
                invalidate(device, state);
            } catch (Throwable ignored) {
            }
            result = VK12.vkCreateGraphicsPipelines(device, 0L, createInfos, allocator, pipelines);
        }
        return result;
    }

    public static synchronized void shutdown(VkDevice device) {
        if (device == null) {
            return;
        }
        State state;
        try {
            state = STATES.remove(device.address());
        } catch (Throwable ignored) {
            return;
        }
        if (state == null) {
            return;
        }
        try {
            if (state.cache != 0L && RenderTuning.pipelineCacheEnabled()) {
                save(device, state);
            }
        } catch (Throwable ignored) {
        } finally {
            if (state.cache != 0L) {
                try {
                    VK10.vkDestroyPipelineCache(device, state.cache, null);
                } catch (Throwable ignored) {
                }
                state.cache = 0L;
            }
        }
    }

    private static void invalidate(VkDevice device, State state) {
        if (state != null) {
            try {
                STATES.remove(device.address(), state);
            } catch (Throwable ignored) {
            }
            if (state.cache != 0L) {
                try {
                    VK10.vkDestroyPipelineCache(device, state.cache, null);
                } catch (Throwable ignored) {
                }
                state.cache = 0L;
            }
        }
        Path file = cacheFile();
        if (file != null) {
            try {
                Files.deleteIfExists(file);
            } catch (Throwable ignored) {
            }
        }
    }

    private static long createCache(VkDevice device, byte[] initialData) {
        ByteBuffer initialBuffer = null;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkPipelineCacheCreateInfo createInfo = VkPipelineCacheCreateInfo.calloc(stack).sType$Default();
            if (initialData != null && initialData.length > 0) {
                initialBuffer = MemoryUtil.memAlloc(initialData.length);
                initialBuffer.put(initialData);
                initialBuffer.flip();
                createInfo.pInitialData(initialBuffer);
                VkPipelineCacheCreateInfo.ninitialDataSize(createInfo.address(), initialData.length);
            }
            LongBuffer result = stack.callocLong(1);
            int status = VK10.vkCreatePipelineCache(device, createInfo, null, result);
            if (status != VK_SUCCESS) {
                return 0L;
            }
            return result.get(0);
        } catch (Throwable ignored) {
            return 0L;
        } finally {
            if (initialBuffer != null) {
                MemoryUtil.memFree(initialBuffer);
            }
        }
    }

    private static void save(VkDevice device, State state) {
        Path file = cacheFile();
        if (file == null) {
            return;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer size = stack.callocPointer(1);
            int status = VK10.vkGetPipelineCacheData(device, state.cache, size, null);
            if (status != VK_SUCCESS) {
                return;
            }
            long required = size.get(0);
            if (required <= 0L || required > MAX_CACHE_DATA_BYTES) {
                return;
            }
            ByteBuffer data = MemoryUtil.memAlloc((int) required);
            try {
                size.put(0, required);
                status = VK10.vkGetPipelineCacheData(device, state.cache, size, data);
                if (status != VK_SUCCESS) {
                    return;
                }
                long written = size.get(0);
                if (written <= 0L || written > required) {
                    return;
                }
                byte[] cached = new byte[(int) written];
                data.position(0);
                data.limit((int) written);
                data.get(cached);
                AtomicFiles.writeAtomically(
                        file,
                        encodeCacheFile(state.vendorId, state.deviceId, state.uuid, cached));
            } finally {
                MemoryUtil.memFree(data);
            }
        } catch (Throwable error) {
            Tungsten.LOGGER.debug("Could not save Vulkan pipeline cache: {}", error.toString());
        }
    }

    private static Path cacheFile() {
        try {
            Path cacheDir = TungstenConfig.get().cacheDir();
            return cacheDir == null ? null : cacheDir.resolve("pipeline_cache.bin");
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static byte[] loadInitialData(Path file, int vendorId, int deviceId, byte[] uuid) {
        try {
            if (!Files.isRegularFile(file)) {
                return null;
            }
            long size = Files.size(file);
            if (size <= HEADER_SIZE || size > MAX_CACHE_FILE_BYTES) {
                return null;
            }
            byte[] bytes = Files.readAllBytes(file);
            if (!matchesHeader(bytes, vendorId, deviceId, uuid)) {
                return null;
            }
            return Arrays.copyOfRange(bytes, HEADER_SIZE, bytes.length);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean matchesHeader(byte[] file, int vendorId, int deviceId, byte[] uuid) {
        if (file == null || file.length <= HEADER_SIZE || uuid == null || uuid.length != 16) {
            return false;
        }
        ByteBuffer buffer = ByteBuffer.wrap(file, 0, HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        int headerSize = buffer.getInt();
        int headerVersion = buffer.getInt();
        int storedVendor = buffer.getInt();
        int storedDevice = buffer.getInt();
        byte[] storedUuid = new byte[16];
        buffer.get(storedUuid);
        return headerSize == HEADER_SIZE
                && headerVersion == HEADER_VERSION
                && storedVendor == vendorId
                && storedDevice == deviceId
                && Arrays.equals(storedUuid, uuid);
    }

    public static byte[] encodeCacheFile(int vendorId, int deviceId, byte[] uuid, byte[] data) {
        if (uuid == null || uuid.length != 16 || data == null) {
            return null;
        }
        if (data.length <= 0 || data.length > MAX_CACHE_DATA_BYTES) {
            return null;
        }
        ByteBuffer buffer = ByteBuffer.allocate(HEADER_SIZE + data.length).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(HEADER_SIZE);
        buffer.putInt(HEADER_VERSION);
        buffer.putInt(vendorId);
        buffer.putInt(deviceId);
        buffer.put(uuid);
        buffer.put(data);
        return buffer.array();
    }
}
