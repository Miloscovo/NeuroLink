package com.neurolink.mixin;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.VirtualSpaceManager;
import com.neurolink.registry.ModDimensions;
import net.minecraft.entity.Entity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.tag.DamageTypeTags;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Isolates a projecting player's soul-companion entity from world pickups, attacks,
 * and stray damage (only damage forwarded from NeuralBodyEntity applies).
 */
@Mixin(PlayerEntity.class)
public abstract class PlayerEntityMixin {
    @Inject(method = "collideWithEntity", at = @At("HEAD"), cancellable = true)
    private void neurolink$blockPickupsAndCollisions(Entity entity, CallbackInfo ci) {
        PlayerEntity self = (PlayerEntity) (Object) this;
        if (ModComponents.PLAYER_NEURAL.get(self).isProjecting()) {
            ci.cancel();
        }
    }

    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void neurolink$blockDirectAttack(Entity target, CallbackInfo ci) {
        PlayerEntity self = (PlayerEntity) (Object) this;
        if (ModComponents.PLAYER_NEURAL.get(self).isProjecting()) {
            ci.cancel();
        }
    }

    @Inject(method = "damage", at = @At("HEAD"), cancellable = true)
    private void neurolink$filterCompanionDamage(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        PlayerEntity self = (PlayerEntity) (Object) this;
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(self);
        if (comp.isProjecting() && !comp.isForwardingBodyDamage()) {
            cir.setReturnValue(false);
            return;
        }
        if ((comp.isDivingVirtualSpace()
                || VirtualSpaceManager.isPendingDive(self.getUuid())
                || self.getWorld().getRegistryKey().equals(ModDimensions.VIRTUAL_SPACE_WORLD))
                && !comp.isForwardingBodyDamage()
                && !source.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            cir.setReturnValue(false);
        }
    }
}
