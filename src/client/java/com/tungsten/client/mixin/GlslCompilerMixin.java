package com.tungsten.client.mixin;

import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.backend.api.SpvModule;
import com.mojang.renderpearl.frontend.shaders.GlslCompiler;
import com.tungsten.client.render.SpirvCache;
import net.minecraft.client.renderer.ShaderDefines;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = GlslCompiler.class, remap = false)
public abstract class GlslCompilerMixin {
    @Shadow
    @Final
    private boolean isZeroToOne;

    @Shadow
    @Final
    private boolean shaderDrawParameters;

    @Inject(method = "compileToSpv", at = @At("HEAD"), cancellable = true)
    private void tungsten$lookupCachedSpirv(
            String filename,
            String source,
            ShaderType type,
            ShaderDefines defines,
            ShaderSource shaderSource,
            CallbackInfoReturnable<SpvModule> cir) {
        SpvModule cached = SpirvCache.lookup(
                filename, source, type, defines, shaderSource,
                this.isZeroToOne, this.shaderDrawParameters);
        if (cached != null) {
            cir.setReturnValue(cached);
            cir.cancel();
        }
    }

    @Inject(method = "compileToSpv", at = @At("RETURN"))
    private void tungsten$storeCompiledSpirv(
            String filename,
            String source,
            ShaderType type,
            ShaderDefines defines,
            ShaderSource shaderSource,
            CallbackInfoReturnable<SpvModule> cir) {
        SpirvCache.store(cir.getReturnValue());
    }
}
