package com.neurolink.mixin;

import com.neurolink.component.MobNeuralComponent;
import com.neurolink.component.ModComponents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts vanilla mob AI while possessed by a player and prevents mobs from acquiring
 * aggro on an invisible stealthing scout player (NeuralBodyEntity remains targetable).
 */
@Mixin(Mob.class)
public abstract class MobEntityMixin {
    @Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true)
    private void neurolink$skipAiWhenControlled(CallbackInfo ci) {
        Mob self = (Mob) (Object) this;
        MobNeuralComponent comp = ModComponents.getMobNeural(self);
        if (comp.isControlledByPlayer()) {
            ci.cancel();
        }
    }

    @Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
    private void neurolink$ignoreStealthingScoutTarget(LivingEntity target, CallbackInfo ci) {
        if (target instanceof Player player
                && ModComponents.getPlayerNeural(player).isConsciousnessDetached()) {
            ci.cancel();
        }
    }
}
