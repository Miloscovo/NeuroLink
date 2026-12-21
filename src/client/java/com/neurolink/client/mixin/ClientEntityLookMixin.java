package com.neurolink.client.mixin;

import com.neurolink.client.ClientProjectionState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mirrors local player mouse look deltas onto the possessed mob on every frame
 * instead of waiting for end-of-tick sync.
 */
@Mixin(Entity.class)
public abstract class ClientEntityLookMixin {
    @Inject(method = "changeLookDirection", at = @At("TAIL"))
    private void neurolink$mirrorPlayerLookToPossessedMob(double cursorDeltaX, double cursorDeltaY, CallbackInfo ci) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null && (Object) this == client.player && ClientProjectionState.isProjecting()) {
            ClientProjectionState.syncLookFromPlayer(client);
        }
    }
}
