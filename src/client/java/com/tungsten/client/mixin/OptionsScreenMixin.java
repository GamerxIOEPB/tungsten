package com.tungsten.client.mixin;

import com.tungsten.client.gui.TungstenVideoSettingsScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(OptionsScreen.class)
public abstract class OptionsScreenMixin {
    @Shadow
    @Final
    private Options options;

    @Inject(
            method = "lambda$init$2()Lnet/minecraft/client/gui/screens/Screen;",
            at = @At("HEAD"),
            cancellable = true)
    private void tungsten$replaceVideoSettings(CallbackInfoReturnable<Screen> cir) {
        cir.setReturnValue(new TungstenVideoSettingsScreen(
                (Screen) (Object) this,
                Minecraft.getInstance(),
                this.options));
    }
}
