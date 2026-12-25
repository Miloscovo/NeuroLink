package com.neurolink.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.neurolink.client.ClientProjectionState;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Enables mild cave/nocturnal night vision in lightmap computation while projecting
 * bats, spiders/cave spiders, or phantoms, using MixinExtras WrapOperation for modpack compatibility.
 */
@Mixin(LightTexture.class)
public abstract class LightmapTextureManagerMixin {
    @WrapOperation(
            method = "updateLightTexture",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/player/LocalPlayer;hasEffect(Lnet/minecraft/world/effect/MobEffect;)Z"
            )
    )
    private boolean neurolink$enableMobNightVision(
            LocalPlayer player,
            MobEffect effect,
            Operation<Boolean> original
    ) {
        if (effect == MobEffects.NIGHT_VISION && ClientProjectionState.hasMobNightVision()) {
            return true;
        }
        return original.call(player, effect);
    }
}
