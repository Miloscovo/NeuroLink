package com.neurolink.client.mixin;

import com.neurolink.client.ClientProjectionState;
import com.neurolink.client.ClientStealthState;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Captures WASD/Jump/Sneak input for possessed mob control and zeroes local player movement,
 * and locks player movement briefly during 450ms stealth playback.
 */
@Mixin(KeyboardInput.class)
public abstract class ClientPlayerInputMixin extends Input {
    @Inject(method = "tick", at = @At("TAIL"))
    private void neurolink$captureAndZeroMovement(boolean slowDown, float slowDownFactor, CallbackInfo ci) {
        if (ClientStealthState.isPlayingBack()) {
            this.forwardImpulse = 0.0f;
            this.leftImpulse = 0.0f;
            this.up = false;
            this.down = false;
            this.left = false;
            this.right = false;
            this.jumping = false;
            this.shiftKeyDown = false;
            return;
        }
        if (!ClientProjectionState.isProjecting()) {
            return;
        }
        ClientProjectionState.captureMovementInput(
                this.forwardImpulse,
                this.leftImpulse,
                this.jumping,
                this.shiftKeyDown
        );
        this.forwardImpulse = 0.0f;
        this.leftImpulse = 0.0f;
        this.up = false;
        this.down = false;
        this.left = false;
        this.right = false;
        this.jumping = false;
        this.shiftKeyDown = false;
    }
}
