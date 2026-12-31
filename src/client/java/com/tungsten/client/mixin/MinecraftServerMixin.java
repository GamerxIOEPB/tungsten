package com.tungsten.client.mixin;

import com.tungsten.client.profile.ClientProfiler;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BooleanSupplier;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {
    private static final String TICK_SERVER = "tickServer(Ljava/util/function/BooleanSupplier;)V";

    @Unique
    private long tungsten$tickStartNanos;

    @Inject(method = TICK_SERVER, at = @At("HEAD"))
    private void tungsten$onTickStart(BooleanSupplier haveTime, CallbackInfo ci) {
        this.tungsten$tickStartNanos = System.nanoTime();
    }

    @Inject(method = TICK_SERVER, at = @At("RETURN"))
    private void tungsten$onTickEnd(BooleanSupplier haveTime, CallbackInfo ci) {
        long start = this.tungsten$tickStartNanos;
        if (start == 0L) {
            return;
        }
        this.tungsten$tickStartNanos = 0L;
        long elapsed = System.nanoTime() - start;
        if (elapsed > 0L) {
            ClientProfiler.onServerTick(elapsed);
        }
    }
}
