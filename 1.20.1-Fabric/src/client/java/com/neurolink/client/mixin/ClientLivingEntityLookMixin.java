package com.neurolink.client.mixin;

import com.neurolink.client.ClientProjectionState;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Prevents delayed, byte-quantized server entity rotation packets from pulling the possessed
 * mob's camera backwards and locks mob look state to the local client's mouse camera each tick.
 */
@Mixin(LivingEntity.class)
public abstract class ClientLivingEntityLookMixin {
    @Shadow
    protected int bodyTrackingIncrements;

    @Shadow
    protected double serverX;

    @Shadow
    protected double serverY;

    @Shadow
    protected double serverZ;

    @Shadow
    protected double serverYaw;

    @Shadow
    protected double serverPitch;

    @Shadow
    protected int headTrackingIncrements;

    @Inject(method = "updateTrackedHeadRotation", at = @At("HEAD"), cancellable = true)
    private void neurolink$ignoreServerHeadRotation(float headYaw, int interpolationSteps, CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (ClientProjectionState.isPossessedEntity(self)) {
            this.headTrackingIncrements = 0;
            ci.cancel();
        }
    }

    @Inject(method = "updateTrackedPositionAndAngles", at = @At("HEAD"), cancellable = true)
    private void neurolink$preserveClientRotationDuringTracking(
            double x,
            double y,
            double z,
            float yaw,
            float pitch,
            int interpolationSteps,
            boolean interpolate,
            CallbackInfo ci
    ) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (ClientProjectionState.isPossessedEntity(self)) {
            this.serverX = x;
            this.serverY = y;
            this.serverZ = z;
            this.serverYaw = self.getYaw();
            this.serverPitch = self.getPitch();
            this.bodyTrackingIncrements = interpolationSteps;
            ci.cancel();
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void neurolink$pinPossessedLookAfterEntityTick(CallbackInfo ci) {
        if ((Object) this instanceof MobEntity mob && ClientProjectionState.isPossessedEntity(mob)) {
            ClientProjectionState.enforceMobLookFromClient(mob);
        }
    }
}
