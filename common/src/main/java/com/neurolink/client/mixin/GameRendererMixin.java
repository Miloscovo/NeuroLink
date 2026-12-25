package com.neurolink.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.neurolink.client.ClientProjectionState;
import com.neurolink.client.ClientStealthState;
import com.neurolink.client.render.MobFirstPersonHandRenderer;
import com.neurolink.logic.ProjectionTransitionMath.TransitionKind;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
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
    private Minecraft minecraft;

    @Shadow
    private boolean panoramicMode;

    @Shadow
    private PostChain postEffect;

    @Inject(method = "checkEntityPostEffect", at = @At("HEAD"), cancellable = true)
    private void neurolink$disableEntityCameraShader(Entity entity, CallbackInfo ci) {
        if (!ClientProjectionState.isProjecting()) {
            return;
        }
        if (this.postEffect != null) {
            this.postEffect.close();
            this.postEffect = null;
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
        if (!changingFov || this.panoramicMode) {
            return;
        }
        double transitionFov = ClientProjectionState.getActiveTransitionKind() != TransitionKind.NONE
                ? ClientProjectionState.getTransitionFovOffset()
                : ClientStealthState.getEnterTransitionFovOffset();
        double offset = transitionFov
                + ClientStealthState.getPlaybackFovOffset()
                + MobFirstPersonHandRenderer.getBowDrawFovOffset(this.minecraft, tickDelta);
        if (Math.abs(offset) > 1.0E-4) {
            double adjusted = Math.max(30.0, Math.min(150.0, cir.getReturnValue() + offset));
            cir.setReturnValue(adjusted);
        }
    }

    @Inject(method = "bobHurt", at = @At("TAIL"))
    private void neurolink$applyBacklashRollShake(PoseStack matrices, float tickDelta, CallbackInfo ci) {
        float rollDeg = ClientProjectionState.getTransitionRollDegrees();
        if (Math.abs(rollDeg) > 1.0E-3f) {
            matrices.mulPose(Axis.ZP.rotationDegrees(rollDeg));
        }
    }

    @Inject(method = "getNightVisionScale", at = @At("HEAD"), cancellable = true)
    private static void neurolink$applyMobNightVisionStrength(
            LivingEntity entity,
            float tickDelta,
            CallbackInfoReturnable<Float> cir
    ) {
        if (ClientProjectionState.hasMobNightVision()
                && (entity == null || !entity.hasEffect(MobEffects.NIGHT_VISION))) {
            cir.setReturnValue(0.55f);
        }
    }
}
