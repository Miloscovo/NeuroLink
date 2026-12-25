package com.neurolink.mixin;

import com.neurolink.component.ModComponents;
import com.neurolink.logic.NeuralProjectionManager;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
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
    @Inject(method = "canBreatheUnderwater", at = @At("HEAD"), cancellable = true)
    private void neurolink$breatheWhileProjecting(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Player player
                && ModComponents.getPlayerNeural(player).isConsciousnessDetached()) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "hurt", at = @At("RETURN"))
    private void neurolink$onMobDamaged(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValue() && (Object) this instanceof Mob mob) {
            NeuralProjectionManager.onControlledMobDamaged(mob, amount);
        }
    }
}
