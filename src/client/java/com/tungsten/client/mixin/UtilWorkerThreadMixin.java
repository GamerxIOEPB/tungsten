package com.tungsten.client.mixin;

import com.tungsten.client.platform.ThreadAffinity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.util.Util$2")
public abstract class UtilWorkerThreadMixin {
    @Inject(method = "onStart", at = @At("HEAD"))
    private void tungsten$pinWorkerThread(CallbackInfo ci) {
        ThreadAffinity.maybePinWorkerThread();
    }
}
