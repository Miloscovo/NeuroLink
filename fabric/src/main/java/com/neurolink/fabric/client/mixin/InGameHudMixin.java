package com.neurolink.fabric.client.mixin;

import com.neurolink.client.ClientProjectionState;
import com.neurolink.client.ClientStealthState;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.PlayerRideableJumping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fabric-only mixin hiding vanilla bottom HUD elements while projecting or stealthing.
 * Forge achieves the equivalent via {@code RenderGuiOverlayEvent.Pre}.
 */
@Mixin(Gui.class)
public abstract class InGameHudMixin {
    private static boolean shouldHideVanillaBottomHud() {
        return ClientProjectionState.isProjecting() || ClientStealthState.isStealthingOrPlayingBack();
    }

    @Inject(method = "renderHotbar", at = @At("HEAD"), cancellable = true)
    private void neurolink$hideHotbarWhileDetached(float tickDelta, GuiGraphics context, CallbackInfo ci) {
        if (shouldHideVanillaBottomHud()) {
            ci.cancel();
        }
    }

    @Inject(method = "renderPlayerHealth", at = @At("HEAD"), cancellable = true)
    private void neurolink$hideStatusBarsWhileDetached(GuiGraphics context, CallbackInfo ci) {
        if (shouldHideVanillaBottomHud()) {
            ci.cancel();
        }
    }

    @Inject(method = "renderExperienceBar", at = @At("HEAD"), cancellable = true)
    private void neurolink$hideExperienceBarWhileDetached(GuiGraphics context, int x, CallbackInfo ci) {
        if (shouldHideVanillaBottomHud()) {
            ci.cancel();
        }
    }

    @Inject(method = "renderVehicleHealth", at = @At("HEAD"), cancellable = true)
    private void neurolink$hideMountHealthWhileDetached(GuiGraphics context, CallbackInfo ci) {
        if (shouldHideVanillaBottomHud()) {
            ci.cancel();
        }
    }

    @Inject(method = "renderJumpMeter", at = @At("HEAD"), cancellable = true)
    private void neurolink$hideMountJumpBarWhileDetached(PlayerRideableJumping mount, GuiGraphics context, int x, CallbackInfo ci) {
        if (shouldHideVanillaBottomHud()) {
            ci.cancel();
        }
    }

    @Inject(method = "renderSelectedItemName", at = @At("HEAD"), cancellable = true)
    private void neurolink$hideHeldItemTooltipWhileDetached(GuiGraphics context, CallbackInfo ci) {
        if (shouldHideVanillaBottomHud()) {
            ci.cancel();
        }
    }
}
