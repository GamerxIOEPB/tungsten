package com.tungsten.client.mixin;

import net.minecraft.client.renderer.culling.Frustum;
import org.joml.FrustumIntersection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Frustum.class)
public interface FrustumAccessor {
    @Accessor("intersection")
    FrustumIntersection tungsten$getIntersection();

    @Accessor("camX")
    double tungsten$getCamX();

    @Accessor("camY")
    double tungsten$getCamY();

    @Accessor("camZ")
    double tungsten$getCamZ();
}
