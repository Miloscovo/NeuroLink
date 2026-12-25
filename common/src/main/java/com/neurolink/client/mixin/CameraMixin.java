package com.neurolink.client.mixin;

import com.neurolink.client.ClientStealthState;
import com.neurolink.logic.ConsciousnessStealthRules.PlaybackSample;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replays the camera smoothly backwards along the sampled scout trail during the 450ms
 * consciousness stealth transition after the server has safely restored the player to origin.
 */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    protected abstract void setRotation(float yaw, float pitch);

    @Shadow
    protected abstract void setPosition(double x, double y, double z);

    @Inject(method = "setup", at = @At("TAIL"))
    private void neurolink$applyStealthPlaybackCamera(
            BlockGetter area,
            Entity focusedEntity,
            boolean thirdPerson,
            boolean inverseView,
            float tickDelta,
            CallbackInfo ci
    ) {
        if (!ClientStealthState.isPlayingBack() || focusedEntity == null) {
            return;
        }
        PlaybackSample sample = ClientStealthState.sampleActivePlayback();
        float eyeHeight = focusedEntity.getEyeHeight();
        this.setPosition(sample.x(), sample.y() + eyeHeight, sample.z());
        this.setRotation(sample.yaw(), sample.pitch());
    }
}
