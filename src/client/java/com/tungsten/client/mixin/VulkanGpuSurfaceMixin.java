package com.tungsten.client.mixin;

import com.mojang.renderpearl.api.device.GpuSurface;
import com.mojang.renderpearl.backend.vulkan.VulkanConst;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuSurface;
import com.tungsten.render.RenderTuning;
import org.lwjgl.vulkan.KHRSurface;
import org.lwjgl.vulkan.KHRSwapchain;
import org.lwjgl.vulkan.VkAllocationCallbacks;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkPhysicalDevice;
import org.lwjgl.vulkan.VkSurfaceCapabilitiesKHR;
import org.lwjgl.vulkan.VkSwapchainCreateInfoKHR;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.LongBuffer;
import java.util.Set;

@Mixin(value = VulkanGpuSurface.class, remap = false)
public abstract class VulkanGpuSurfaceMixin {
    private static final int VK_SUCCESS = 0;
    private static final ThreadLocal<SurfaceState> SURFACE_STATE =
            ThreadLocal.withInitial(SurfaceState::new);

    @Shadow
    @Final
    private Set<GpuSurface.PresentMode> supportedPresentModes;

    private static final class SurfaceState {
        boolean active;
        boolean mailboxSupported;
        int minImageCount;
        int maxImageCount;

        void reset() {
            active = false;
            mailboxSupported = false;
            minImageCount = 0;
            maxImageCount = 0;
        }
    }

    @Inject(method = "configure", at = @At("HEAD"))
    private void tungsten$beginConfigure(GpuSurface.Configuration configuration, CallbackInfo ci) {
        SurfaceState state = SURFACE_STATE.get();
        state.reset();
        state.active = RenderTuning.swapchainTuningEnabled();
        Set<GpuSurface.PresentMode> modes = this.supportedPresentModes;
        state.mailboxSupported = modes != null && modes.contains(GpuSurface.PresentMode.MAILBOX);
    }

    @Inject(method = "configure", at = @At("RETURN"))
    private void tungsten$endConfigure(GpuSurface.Configuration configuration, CallbackInfo ci) {
        SURFACE_STATE.remove();
    }

    @Redirect(
            method = "configure",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/lwjgl/vulkan/KHRSurface;vkGetPhysicalDeviceSurfaceCapabilitiesKHR(Lorg/lwjgl/vulkan/VkPhysicalDevice;JLorg/lwjgl/vulkan/VkSurfaceCapabilitiesKHR;)I"))
    private static int tungsten$captureSurfaceCapabilities(
            VkPhysicalDevice physicalDevice,
            long surface,
            VkSurfaceCapabilitiesKHR capabilities) {
        int status = KHRSurface.vkGetPhysicalDeviceSurfaceCapabilitiesKHR(
                physicalDevice, surface, capabilities);
        if (status == VK_SUCCESS) {
            SurfaceState state = SURFACE_STATE.get();
            if (state.active) {
                state.minImageCount = capabilities.minImageCount();
                state.maxImageCount = capabilities.maxImageCount();
            }
        }
        return status;
    }

    @Redirect(
            method = "configure",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/lwjgl/vulkan/KHRSwapchain;vkCreateSwapchainKHR(Lorg/lwjgl/vulkan/VkDevice;Lorg/lwjgl/vulkan/VkSwapchainCreateInfoKHR;Lorg/lwjgl/vulkan/VkAllocationCallbacks;Ljava/nio/LongBuffer;)I"))
    private static int tungsten$createSwapchain(
            VkDevice device,
            VkSwapchainCreateInfoKHR createInfo,
            VkAllocationCallbacks allocator,
            LongBuffer swapchain) {
        SurfaceState state = SURFACE_STATE.get();
        int originalMinImageCount = createInfo.minImageCount();
        int originalPresentMode = createInfo.presentMode();
        boolean modified = false;
        if (state.active) {
            int tunedCount = RenderTuning.swapchainImageCount(
                    originalMinImageCount, state.minImageCount, state.maxImageCount);
            if (tunedCount != originalMinImageCount) {
                createInfo.minImageCount(tunedCount);
                modified = true;
            }
            if (state.mailboxSupported && RenderTuning.preferMailbox()) {
                int fifo = VulkanConst.toVk(GpuSurface.PresentMode.FIFO);
                int fifoRelaxed = VulkanConst.toVk(GpuSurface.PresentMode.FIFO_RELAXED);
                if (originalPresentMode == fifo || originalPresentMode == fifoRelaxed) {
                    int mailbox = VulkanConst.toVk(GpuSurface.PresentMode.MAILBOX);
                    if (mailbox != originalPresentMode) {
                        createInfo.presentMode(mailbox);
                        modified = true;
                    }
                }
            }
        }
        int status;
        try {
            status = KHRSwapchain.vkCreateSwapchainKHR(device, createInfo, allocator, swapchain);
        } finally {
            createInfo.minImageCount(originalMinImageCount);
            createInfo.presentMode(originalPresentMode);
        }
        if (status != VK_SUCCESS && modified) {
            return KHRSwapchain.vkCreateSwapchainKHR(device, createInfo, allocator, swapchain);
        }
        return status;
    }
}
