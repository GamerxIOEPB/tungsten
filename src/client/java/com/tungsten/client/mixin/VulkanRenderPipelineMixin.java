package com.tungsten.client.mixin;

import com.mojang.renderpearl.backend.api.BackendRenderPipeline;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPipeline;
import com.tungsten.client.render.PipelineCacheManager;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkAllocationCallbacks;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkGraphicsPipelineCreateInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.LongBuffer;

@Mixin(value = VulkanRenderPipeline.class, remap = false)
public abstract class VulkanRenderPipelineMixin {
    private static final String CREATE_PIPELINES =
            "Lorg/lwjgl/vulkan/VK12;vkCreateGraphicsPipelines"
                    + "(Lorg/lwjgl/vulkan/VkDevice;J"
                    + "Lorg/lwjgl/vulkan/VkGraphicsPipelineCreateInfo$Buffer;"
                    + "Lorg/lwjgl/vulkan/VkAllocationCallbacks;"
                    + "Ljava/nio/LongBuffer;)I";

    @Inject(method = "compile", at = @At("HEAD"))
    private static void tungsten$preparePipelineCache(
            VulkanDevice device,
            BackendRenderPipeline.CreateInfo createInfo,
            CallbackInfoReturnable<VulkanRenderPipeline> cir) {
        PipelineCacheManager.prepare(device);
    }

    @Redirect(
            method = "compile",
            at = @At(value = "INVOKE", target = CREATE_PIPELINES, ordinal = 0))
    private static int tungsten$createPipelines0(
            VkDevice device,
            long pipelineCache,
            VkGraphicsPipelineCreateInfo.Buffer createInfos,
            VkAllocationCallbacks allocator,
            LongBuffer pipelines) {
        return PipelineCacheManager.createGraphicsPipelines(
                device, pipelineCache, createInfos, allocator, pipelines);
    }

    @Redirect(
            method = "compile",
            at = @At(value = "INVOKE", target = CREATE_PIPELINES, ordinal = 1))
    private static int tungsten$createPipelines1(
            VkDevice device,
            long pipelineCache,
            VkGraphicsPipelineCreateInfo.Buffer createInfos,
            VkAllocationCallbacks allocator,
            LongBuffer pipelines) {
        return PipelineCacheManager.createGraphicsPipelines(
                device, pipelineCache, createInfos, allocator, pipelines);
    }
}
