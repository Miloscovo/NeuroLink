package com.neurolink.client.mixin;

import com.neurolink.client.ClientProjectionState;
import net.minecraft.client.input.Input;
import net.minecraft.client.input.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Captures WASD/Jump/Sneak input for possessed mob control and zeroes local player movement.
 */
@Mixin(KeyboardInput.class)
public abstract class ClientPlayerInputMixin extends Input {
    @Inject(method = "tick", at = @At("TAIL"))
    private void neurolink$captureAndZeroMovement(boolean slowDown, float slowDownFactor, CallbackInfo ci) {
        if (!ClientProjectionState.isProjecting()) {
            return;
        }
        ClientProjectionState.captureMovementInput(
                this.movementForward,
                this.movementSideways,
                this.jumping,
                this.sneaking
        );
        this.movementForward = 0.0f;
        this.movementSideways = 0.0f;
        this.pressingForward = false;
        this.pressingBack = false;
        this.pressingLeft = false;
        this.pressingRight = false;
        this.jumping = false;
        this.sneaking = false;
    }
}
