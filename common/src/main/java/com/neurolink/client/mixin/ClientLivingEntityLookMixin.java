package com.neurolink.client.mixin;

import com.neurolink.client.ClientProjectionState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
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
    protected int lerpSteps;

    @Shadow
    protected double lerpX;

    @Shadow
    protected double lerpY;

    @Shadow
    protected double lerpZ;

    @Shadow
    protected double lerpYRot;

    @Shadow
    protected double lerpXRot;

    @Shadow
    protected int lerpHeadSteps;

    @Inject(method = "lerpHeadTo", at = @At("HEAD"), cancellable = true)
    private void neurolink$ignoreServerHeadRotation(float headYaw, int interpolationSteps, CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (ClientProjectionState.isPossessedEntity(self)) {
            this.lerpHeadSteps = 0;
            ci.cancel();
        }
    }

    @Inject(method = "lerpTo", at = @At("HEAD"), cancellable = true)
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
            this.lerpX = x;
            this.lerpY = y;
            this.lerpZ = z;
            this.lerpYRot = self.getYRot();
            this.lerpXRot = self.getXRot();
            this.lerpSteps = interpolationSteps;
            ci.cancel();
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void neurolink$pinPossessedLookAfterEntityTick(CallbackInfo ci) {
        if ((Object) this instanceof Mob mob && ClientProjectionState.isPossessedEntity(mob)) {
            ClientProjectionState.enforceMobLookFromClient(mob);
        }
    }
}
