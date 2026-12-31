package com.tungsten.client.mixin;

import com.tungsten.client.command.ClientCommandRegistry;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin {
    @Inject(method = "handleChatInput(Ljava/lang/String;Z)V", at = @At("HEAD"), cancellable = true)
    private void tungsten$handleLocalCommand(String message, boolean addToHistory, CallbackInfo ci) {
        if (ClientCommandRegistry.tryHandle(message)) {
            ci.cancel();
        }
    }
}
