package com.neurolink.mixin;

import com.neurolink.component.ModComponents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Prevents suffocation (projection only), pushing, sculk vibrations, and environmental damage on
 * invisible detached-consciousness player entities during projection or consciousness stealth.
 */
@Mixin(Entity.class)
public abstract class EntityIsolationMixin {
    private static boolean neurolink$isProjectingPlayer(Object candidate) {
        return candidate instanceof Player player && ModComponents.getPlayerNeural(player).isProjecting();
    }

    private static boolean neurolink$isDetachedPlayer(Object candidate) {
        return candidate instanceof Player player && ModComponents.getPlayerNeural(player).isConsciousnessDetached();
    }

    @Inject(method = "push(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"), cancellable = true)
    private void neurolink$disablePushing(Entity other, CallbackInfo ci) {
        if (neurolink$isDetachedPlayer(this) || neurolink$isDetachedPlayer(other)) {
            ci.cancel();
        }
    }

    @Inject(method = "isInWall", at = @At("HEAD"), cancellable = true)
    private void neurolink$preventSuffocation(CallbackInfoReturnable<Boolean> cir) {
        // Stealth scouts obey real block collisions; only projection disables suffocation checks.
        if (neurolink$isProjectingPlayer(this)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "dampensVibrations", at = @At("HEAD"), cancellable = true)
    private void neurolink$occludeSculkVibrations(CallbackInfoReturnable<Boolean> cir) {
        if (neurolink$isDetachedPlayer(this)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "isInvulnerableTo", at = @At("HEAD"), cancellable = true)
    private void neurolink$invulnerableCompanion(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Player player) {
            var comp = ModComponents.getPlayerNeural(player);
            if (comp.isConsciousnessDetached() && !comp.isForwardingBodyDamage()) {
                cir.setReturnValue(true);
            }
        }
    }
}
