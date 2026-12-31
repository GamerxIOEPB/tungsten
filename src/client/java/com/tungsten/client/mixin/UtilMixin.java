package com.tungsten.client.mixin;

import com.tungsten.tick.ThreadBudget;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Util.class)
public abstract class UtilMixin {
    @Inject(method = "maxAllowedExecutorThreads", at = @At("RETURN"), cancellable = true)
    private static void tungsten$limitExecutorThreads(CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(ThreadBudget.maxAllowedExecutorThreads(cir.getReturnValueI()));
    }
}
