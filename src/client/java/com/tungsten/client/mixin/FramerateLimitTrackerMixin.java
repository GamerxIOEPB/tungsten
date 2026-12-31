package com.tungsten.client.mixin;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import com.tungsten.client.tick.UnfocusedFps;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FramerateLimitTracker.class)
public abstract class FramerateLimitTrackerMixin {
    @Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true)
    private void tungsten$capUnfocusedFramerate(CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(UnfocusedFps.applyFramerateLimit(cir.getReturnValueI()));
    }
}
