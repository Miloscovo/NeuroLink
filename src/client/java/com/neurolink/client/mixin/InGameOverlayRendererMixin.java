package com.neurolink.client.mixin;

import com.neurolink.client.ClientProjectionState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.InGameOverlayRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses first-person fire screen overlay caused by the invisible companion body touching lava/fire
 * while projecting fire-immune or unburning possessed mobs (such as Striders traversing Nether lava).
 */
@Mixin(InGameOverlayRenderer.class)
public abstract class InGameOverlayRendererMixin {
    @Inject(method = "renderFireOverlay", at = @At("HEAD"), cancellable = true)
    private static void neurolink$hideFireOverlayDuringStriderProjection(
            MinecraftClient client,
            MatrixStack matrices,
            CallbackInfo ci
    ) {
        if (!ClientProjectionState.isProjecting()) {
            return;
        }
        Entity cam = client != null ? client.getCameraEntity() : null;
        if (cam == null || cam.isFireImmune() || !cam.doesRenderOnFire()) {
            ci.cancel();
        }
    }
}
