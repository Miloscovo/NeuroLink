package com.neurolink.client.mixin;

import com.neurolink.client.ClientProjectionState;
import com.neurolink.client.ClientStealthState;
import com.neurolink.client.render.MobFirstPersonHandRenderer;
import com.neurolink.logic.ProjectionTransitionMath.TransitionKind;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.PostEffectProcessor;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.util.math.RotationAxis;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Prevents vanilla spectator camera post-processing filters (Creeper/Spider/Enderman) while
 * projecting, and applies bow draw FOV zoom, transition FOV pulses, backlash shake, and mob night vision.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Shadow
    @Final
    private MinecraftClient client;

    @Shadow
    private boolean renderingPanorama;

    @Shadow
    private PostEffectProcessor postProcessor;

    @Inject(method = "onCameraEntitySet", at = @At("HEAD"), cancellable = true)
    private void neurolink$disableEntityCameraShader(Entity entity, CallbackInfo ci) {
        if (!ClientProjectionState.isProjecting()) {
            return;
        }
        if (this.postProcessor != null) {
            this.postProcessor.close();
            this.postProcessor = null;
        }
        ci.cancel();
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
        double transitionFov = ClientProjectionState.getActiveTransitionKind() != TransitionKind.NONE
                ? ClientProjectionState.getTransitionFovOffset()
                : ClientStealthState.getEnterTransitionFovOffset();
        double offset = transitionFov
                + ClientStealthState.getPlaybackFovOffset()
                + MobFirstPersonHandRenderer.getBowDrawFovOffset(this.client, tickDelta);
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

    @Inject(method = "getNightVisionStrength", at = @At("HEAD"), cancellable = true)
    private static void neurolink$applyMobNightVisionStrength(
            LivingEntity entity,
            float tickDelta,
            CallbackInfoReturnable<Float> cir
    ) {
        if (ClientProjectionState.hasMobNightVision()
                && (entity == null || !entity.hasStatusEffect(StatusEffects.NIGHT_VISION))) {
            cir.setReturnValue(0.55f);
        }
    }
}
