package com.neurolink.client.mixin;

import com.neurolink.client.ClientVirtualSpaceTransition;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.DownloadingTerrainScreen;
import net.minecraft.client.gui.screen.ProgressScreen;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses vanilla dirt/black dimension loading screens while transitioning seamlessly
 * between reality and the Virtual Space dimension.
 */
@Mixin(MinecraftClient.class)
public abstract class VirtualSpaceScreenSuppressMixin {
    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void neurolink$suppressVirtualSpaceLoadingScreen(Screen screen, CallbackInfo ci) {
        if (ClientVirtualSpaceTransition.shouldSuppressLoadingScreens()
                && (screen instanceof ProgressScreen || screen instanceof DownloadingTerrainScreen)) {
            ci.cancel();
        }
    }
}
