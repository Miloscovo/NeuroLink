package com.neurolink.mixin;

import com.neurolink.component.ModComponents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Prevents suffocation, pushing, sculk vibrations, and environmental damage on the
 * invisible soul-companion player entity during consciousness projection.
 */
@Mixin(Entity.class)
public abstract class EntityIsolationMixin {
    private static boolean neurolink$isProjectingPlayer(Object candidate) {
        return candidate instanceof PlayerEntity player && ModComponents.PLAYER_NEURAL.get(player).isProjecting();
    }

    @Inject(method = "pushAwayFrom", at = @At("HEAD"), cancellable = true)
    private void neurolink$disablePushing(Entity other, CallbackInfo ci) {
        if (neurolink$isProjectingPlayer(this) || neurolink$isProjectingPlayer(other)) {
            ci.cancel();
        }
    }

    @Inject(method = "isInsideWall", at = @At("HEAD"), cancellable = true)
    private void neurolink$preventSuffocation(CallbackInfoReturnable<Boolean> cir) {
        if (neurolink$isProjectingPlayer(this)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "occludeVibrationSignals", at = @At("HEAD"), cancellable = true)
    private void neurolink$occludeSculkVibrations(CallbackInfoReturnable<Boolean> cir) {
        if (neurolink$isProjectingPlayer(this)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "isInvulnerableTo", at = @At("HEAD"), cancellable = true)
    private void neurolink$invulnerableCompanion(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof PlayerEntity player) {
            var comp = ModComponents.PLAYER_NEURAL.get(player);
            if (comp.isProjecting() && !comp.isForwardingBodyDamage()) {
                cir.setReturnValue(true);
            }
        }
    }
}
