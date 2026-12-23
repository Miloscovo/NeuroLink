package com.neurolink.client.mixin;

import com.neurolink.client.ClientProjectionState;
import com.neurolink.client.ClientStealthState;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.entity.JumpingMount;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses vanilla hotbar, player status bars, XP bar/level, mount bars,
 * and held-item tooltip during consciousness projection or stealth/playback.
 */
@Mixin(InGameHud.class)
public abstract class InGameHudMixin {
    private static boolean shouldHideVanillaBottomHud() {
        return ClientProjectionState.isProjecting() || ClientStealthState.isStealthingOrPlayingBack();
    }

    @Inject(method = "renderHotbar", at = @At("HEAD"), cancellable = true)
    private void neurolink$hideHotbarWhileDetached(float tickDelta, DrawContext context, CallbackInfo ci) {
        if (shouldHideVanillaBottomHud()) {
            ci.cancel();
        }
    }

    @Inject(method = "renderStatusBars", at = @At("HEAD"), cancellable = true)
    private void neurolink$hideStatusBarsWhileDetached(DrawContext context, CallbackInfo ci) {
        if (shouldHideVanillaBottomHud()) {
            ci.cancel();
        }
    }

    @Inject(method = "renderExperienceBar", at = @At("HEAD"), cancellable = true)
    private void neurolink$hideExperienceBarWhileDetached(DrawContext context, int x, CallbackInfo ci) {
        if (shouldHideVanillaBottomHud()) {
            ci.cancel();
        }
    }

    @Inject(method = "renderMountHealth", at = @At("HEAD"), cancellable = true)
    private void neurolink$hideMountHealthWhileDetached(DrawContext context, CallbackInfo ci) {
        if (shouldHideVanillaBottomHud()) {
            ci.cancel();
        }
    }

    @Inject(method = "renderMountJumpBar", at = @At("HEAD"), cancellable = true)
    private void neurolink$hideMountJumpBarWhileDetached(JumpingMount mount, DrawContext context, int x, CallbackInfo ci) {
        if (shouldHideVanillaBottomHud()) {
            ci.cancel();
        }
    }

    @Inject(method = "renderHeldItemTooltip", at = @At("HEAD"), cancellable = true)
    private void neurolink$hideHeldItemTooltipWhileDetached(DrawContext context, CallbackInfo ci) {
        if (shouldHideVanillaBottomHud()) {
            ci.cancel();
        }
    }
}
