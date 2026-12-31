package com.tungsten.client.mixin;

import com.mojang.renderpearl.backend.vulkan.VulkanTransientMemory;
import com.tungsten.memory.TransientMemoryTuning;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(value = VulkanTransientMemory.class, remap = false)
public abstract class VulkanTransientMemoryMixin {
    @ModifyConstant(
            method = "<init>",
            constant = @Constant(longValue = 524288L))
    private long tungsten$tuneConstructorBlockSize(long vanilla) {
        return TransientMemoryTuning.blockSize(vanilla);
    }

    @ModifyConstant(
            method = "allocateGpuMappedVulkanBlock",
            constant = @Constant(longValue = 524288L))
    private long tungsten$tuneAssertionBlockSize(long vanilla) {
        return TransientMemoryTuning.blockSize(vanilla);
    }
}
