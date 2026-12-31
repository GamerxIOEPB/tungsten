package com.tungsten.client.mixin;

import com.tungsten.client.platform.BackendGuard;
import com.tungsten.client.platform.ThreadAffinity;
import com.tungsten.render.RenderTuning;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void tungsten$pinRenderThread(CallbackInfo ci) {
        ThreadAffinity.maybePinRenderThread();
    }

    @Inject(method = "useImprovedTransparency", at = @At("HEAD"), cancellable = true)
    private void tungsten$disableImprovedTransparency(CallbackInfoReturnable<Boolean> cir) {
        if (RenderTuning.oitDisabled() && BackendGuard.isVulkan()) {
            cir.setReturnValue(false);
            cir.cancel();
        }
    }
}
