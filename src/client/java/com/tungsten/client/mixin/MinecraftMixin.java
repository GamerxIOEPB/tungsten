package com.tungsten.client.mixin;

import com.tungsten.client.profile.ClientProfiler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Inject(method = "runTick(Z)V", at = @At("HEAD"))
    private void tungsten$onFrameStart(boolean render, CallbackInfo ci) {
        ClientProfiler.onClientFrame();
    }

    @Inject(method = "tick()V", at = @At("RETURN"))
    private void tungsten$onClientTick(CallbackInfo ci) {
        ClientProfiler.onClientTick();
    }
}
