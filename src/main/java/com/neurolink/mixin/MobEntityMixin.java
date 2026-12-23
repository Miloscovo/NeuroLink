package com.neurolink.mixin;

import com.neurolink.component.MobNeuralComponent;
import com.neurolink.component.ModComponents;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts vanilla mob AI while possessed by a player and prevents mobs from acquiring
 * aggro on an invisible stealthing scout player (NeuralBodyEntity remains targetable).
 */
@Mixin(MobEntity.class)
public abstract class MobEntityMixin {
    @Inject(method = "tickNewAi", at = @At("HEAD"), cancellable = true)
    private void neurolink$skipAiWhenControlled(CallbackInfo ci) {
        MobEntity self = (MobEntity) (Object) this;
        MobNeuralComponent comp = ModComponents.MOB_NEURAL.get(self);
        if (comp.isControlledByPlayer()) {
            ci.cancel();
        }
    }

    @Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
    private void neurolink$ignoreStealthingScoutTarget(LivingEntity target, CallbackInfo ci) {
        if (target instanceof PlayerEntity player
                && ModComponents.PLAYER_NEURAL.get(player).isConsciousnessDetached()) {
            ci.cancel();
        }
    }
}
