package com.tungsten.client.mixin;

import com.tungsten.client.platform.BackendGuard;
import com.tungsten.particles.ParticleBudget;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleGroup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ParticleGroup.class)
public abstract class ParticleGroupMixin {
    @Shadow
    public abstract int size();

    @Inject(
            method = "add(Lnet/minecraft/client/particle/Particle;)Z",
            at = @At("HEAD"),
            cancellable = true)
    private void tungsten$enforceParticleCap(Particle particle, CallbackInfoReturnable<Boolean> cir) {
        if (BackendGuard.isVulkan() && ParticleBudget.shouldReject(this.size())) {
            cir.setReturnValue(false);
            cir.cancel();
        }
    }
}
