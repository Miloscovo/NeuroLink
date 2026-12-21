package com.neurolink.client.mixin;

import com.neurolink.client.ClientProjectionState;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses vanilla hotbar and player status bars during consciousness projection.
 */
@Mixin(InGameHud.class)
public abstract class InGameHudMixin {
    @Inject(method = "renderHotbar", at = @At("HEAD"), cancellable = true)
    private void neurolink$hideHotbarWhileProjecting(float tickDelta, DrawContext context, CallbackInfo ci) {
        if (ClientProjectionState.isProjecting()) {
            ci.cancel();
        }
    }

    @Inject(method = "renderStatusBars", at = @At("HEAD"), cancellable = true)
    private void neurolink$hideStatusBarsWhileProjecting(DrawContext context, CallbackInfo ci) {
        if (ClientProjectionState.isProjecting()) {
            ci.cancel();
        }
    }
}
