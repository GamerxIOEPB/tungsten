package com.tungsten.client.mixin;

import com.tungsten.client.render.EntityCulling;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
    private static final String SHOULD_RENDER =
            "shouldRender(Lnet/minecraft/world/entity/Entity;"
                    + "Lnet/minecraft/client/renderer/culling/Frustum;DDDF)Z";
    private static final String IS_VISIBLE =
            "Lnet/minecraft/client/renderer/culling/Frustum;"
                    + "isVisible(Lnet/minecraft/world/phys/AABB;)Z";

    @Redirect(
            method = SHOULD_RENDER,
            at = @At(value = "INVOKE", target = IS_VISIBLE, ordinal = 0))
    private boolean tungsten$nativeVisibility0(Frustum frustum, AABB box) {
        return EntityCulling.isVisible(frustum, box);
    }

    @Redirect(
            method = SHOULD_RENDER,
            at = @At(value = "INVOKE", target = IS_VISIBLE, ordinal = 1))
    private boolean tungsten$nativeVisibility1(Frustum frustum, AABB box) {
        return EntityCulling.isVisible(frustum, box);
    }

    @Redirect(
            method = SHOULD_RENDER,
            at = @At(value = "INVOKE", target = IS_VISIBLE, ordinal = 2))
    private boolean tungsten$nativeVisibility2(Frustum frustum, AABB box) {
        return EntityCulling.isVisible(frustum, box);
    }
}
