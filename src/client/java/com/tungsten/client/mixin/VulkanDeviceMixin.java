package com.tungsten.client.mixin;

import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.tungsten.client.render.PipelineCacheManager;
import org.lwjgl.vulkan.VkDevice;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = VulkanDevice.class, remap = false)
public abstract class VulkanDeviceMixin {
    @Shadow
    @Final
    private VkDevice vkDevice;

    @Inject(method = "close", at = @At("HEAD"))
    private void tungsten$shutdownPipelineCache(CallbackInfo ci) {
        PipelineCacheManager.shutdown(this.vkDevice);
    }
}
