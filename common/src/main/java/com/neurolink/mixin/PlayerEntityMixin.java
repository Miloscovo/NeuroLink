package com.neurolink.mixin;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Isolates a projecting or stealthing player from world pickups, attacks,
 * and stray damage (only damage forwarded from NeuralBodyEntity applies).
 */
@Mixin(Player.class)
public abstract class PlayerEntityMixin {
    @Inject(method = "touch", at = @At("HEAD"), cancellable = true)
    private void neurolink$blockPickupsAndCollisions(Entity entity, CallbackInfo ci) {
        Player self = (Player) (Object) this;
        if (ModComponents.getPlayerNeural(self).isConsciousnessDetached()) {
            ci.cancel();
        }
    }

    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void neurolink$blockDirectAttack(Entity target, CallbackInfo ci) {
        Player self = (Player) (Object) this;
        if (ModComponents.getPlayerNeural(self).isConsciousnessDetached()) {
            ci.cancel();
        }
    }

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void neurolink$filterCompanionDamage(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        Player self = (Player) (Object) this;
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(self);
        if (comp.isConsciousnessDetached() && !comp.isForwardingBodyDamage()) {
            cir.setReturnValue(false);
        }
    }
}
