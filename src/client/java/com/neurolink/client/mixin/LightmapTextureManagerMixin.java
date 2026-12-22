package com.neurolink.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.neurolink.client.ClientProjectionState;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Enables mild cave/nocturnal night vision in lightmap computation while projecting
 * bats, spiders/cave spiders, or phantoms, using MixinExtras WrapOperation for modpack compatibility.
 */
@Mixin(LightmapTextureManager.class)
public abstract class LightmapTextureManagerMixin {
    @WrapOperation(
            method = "update",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/network/ClientPlayerEntity;hasStatusEffect(Lnet/minecraft/entity/effect/StatusEffect;)Z"
            )
    )
    private boolean neurolink$enableMobNightVision(
            ClientPlayerEntity player,
            StatusEffect effect,
            Operation<Boolean> original
    ) {
        if (effect == StatusEffects.NIGHT_VISION && ClientProjectionState.hasMobNightVision()) {
            return true;
        }
        return original.call(player, effect);
    }
}
