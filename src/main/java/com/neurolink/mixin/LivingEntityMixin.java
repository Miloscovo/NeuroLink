package com.neurolink.mixin;

import com.neurolink.component.ModComponents;
import com.neurolink.logic.NeuralProjectionManager;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Handles LivingEntity-declared hooks: water breathing while projecting and overload spikes
 * when a controlled mob takes damage.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Inject(method = "canBreatheInWater", at = @At("HEAD"), cancellable = true)
    private void neurolink$breatheWhileProjecting(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof PlayerEntity player
                && ModComponents.PLAYER_NEURAL.get(player).isConsciousnessDetached()) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "damage", at = @At("RETURN"))
    private void neurolink$onMobDamaged(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValue() && (Object) this instanceof MobEntity mob) {
            NeuralProjectionManager.onControlledMobDamaged(mob, amount);
        }
    }
}
