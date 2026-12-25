package com.neurolink.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.neurolink.client.ClientProjectionState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses first-person fire screen overlay caused by the invisible companion body touching lava/fire
 * while projecting fire-immune or unburning possessed mobs (such as Striders traversing Nether lava).
 */
@Mixin(ScreenEffectRenderer.class)
public abstract class InGameOverlayRendererMixin {
    @Inject(method = "renderFire", at = @At("HEAD"), cancellable = true)
    private static void neurolink$hideFireOverlayDuringStriderProjection(
            Minecraft client,
            PoseStack matrices,
            CallbackInfo ci
    ) {
        if (!ClientProjectionState.isProjecting()) {
            return;
        }
        Entity cam = client != null ? client.getCameraEntity() : null;
        if (cam == null || cam.fireImmune() || !cam.displayFireAnimation()) {
            ci.cancel();
        }
    }
}
