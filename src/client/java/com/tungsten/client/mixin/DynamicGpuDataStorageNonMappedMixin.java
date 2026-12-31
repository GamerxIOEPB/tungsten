package com.tungsten.client.mixin;

import com.tungsten.client.platform.BackendGuard;
import com.tungsten.memory.BufferSizing;
import net.minecraft.client.renderer.DynamicGpuDataStorageNonMapped;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(DynamicGpuDataStorageNonMapped.class)
public abstract class DynamicGpuDataStorageNonMappedMixin {
    @Shadow
    private int capacity;

    @Redirect(
            method = "<init>(Ljava/lang/String;III)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/util/Mth;smallestEncompassingPowerOfTwo(I)I"))
    private static int tungsten$presizeInitialCapacity(int vanilla) {
        if (BackendGuard.isVulkan()) {
            return BufferSizing.initialCount(vanilla);
        }
        return Mth.smallestEncompassingPowerOfTwo(vanilla);
    }

    @ModifyVariable(
            method = "resizeBuffers",
            at = @At("HEAD"),
            argsOnly = true,
            index = 1)
    private int tungsten$growCapacity(int requested) {
        if (BackendGuard.isVulkan()) {
            return BufferSizing.grownCapacity(this.capacity, requested);
        }
        return requested;
    }
}
