package com.neurolink.client.mixin;

import com.neurolink.client.ClientProjectionState;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Enables mild cave night vision in lightmap computation exclusively while projecting a BatEntity.
 */
@Mixin(LightmapTextureManager.class)
public abstract class LightmapTextureManagerMixin {
    @Redirect(
            method = "update",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/network/ClientPlayerEntity;hasStatusEffect(Lnet/minecraft/entity/effect/StatusEffect;)Z"
            )
    )
    private boolean neurolink$enableBatCaveVision(ClientPlayerEntity player, StatusEffect effect) {
        if (effect == StatusEffects.NIGHT_VISION && ClientProjectionState.isPossessingBat()) {
            return true;
        }
        return player.hasStatusEffect(effect);
    }
}
