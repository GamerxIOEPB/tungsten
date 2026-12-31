package com.tungsten.client.mixin;

import com.tungsten.client.render.DebugOverlayWidthCache;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(DebugScreenOverlay.class)
public abstract class DebugScreenOverlayMixin {
    private static final String EXTRACT_LINES =
            "extractLines(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Ljava/util/List;ZI)V";

    @Inject(method = EXTRACT_LINES, at = @At("HEAD"))
    private void tungsten$clearWidthCache(
            GuiGraphicsExtractor extractor,
            List<String> lines,
            boolean bl,
            int i,
            CallbackInfo ci) {
        DebugOverlayWidthCache.clear();
    }

    @Redirect(
            method = EXTRACT_LINES,
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/Font;width(Ljava/lang/String;)I",
                    ordinal = 0))
    private int tungsten$cachedWidth0(Font font, String text) {
        return DebugOverlayWidthCache.width(font, text);
    }

    @Redirect(
            method = EXTRACT_LINES,
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/Font;width(Ljava/lang/String;)I",
                    ordinal = 1))
    private int tungsten$cachedWidth1(Font font, String text) {
        return DebugOverlayWidthCache.width(font, text);
    }
}
