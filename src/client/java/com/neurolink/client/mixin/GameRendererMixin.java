package com.neurolink.client.mixin;

import com.neurolink.client.ClientProjectionState;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hides first-person player hand while viewing from a possessed mob's eyes, and injects
 * projection connect/disconnect FOV pulses and backlash camera roll shake.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Shadow
    private boolean renderingPanorama;

    @Inject(method = "renderHand", at = @At("HEAD"), cancellable = true)
    private void neurolink$hideHandWhileProjecting(MatrixStack matrices, Camera camera, float tickDelta, CallbackInfo ci) {
        if (ClientProjectionState.isProjecting()) {
            ci.cancel();
        }
    }

    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void neurolink$applyProjectionTransitionFov(
            Camera camera,
            float tickDelta,
            boolean changingFov,
            CallbackInfoReturnable<Double> cir
    ) {
        if (!changingFov || this.renderingPanorama) {
            return;
        }
        double offset = ClientProjectionState.getTransitionFovOffset();
        if (Math.abs(offset) > 1.0E-4) {
            double adjusted = Math.max(30.0, Math.min(150.0, cir.getReturnValue() + offset));
            cir.setReturnValue(adjusted);
        }
    }

    @Inject(method = "tiltViewWhenHurt", at = @At("TAIL"))
    private void neurolink$applyBacklashRollShake(MatrixStack matrices, float tickDelta, CallbackInfo ci) {
        float rollDeg = ClientProjectionState.getTransitionRollDegrees();
        if (Math.abs(rollDeg) > 1.0E-3f) {
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(rollDeg));
        }
    }
}
