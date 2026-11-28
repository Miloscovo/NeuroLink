package com.neurolink.mixin;

import com.neurolink.component.MobNeuralComponent;
import com.neurolink.component.ModComponents;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.MobEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts vanilla mob AI while possessed and keeps Creeper weakening state synced for client HUD scanning.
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

    @Inject(method = "tick", at = @At("TAIL"))
    private void neurolink$syncCreeperWeakenedState(CallbackInfo ci) {
        MobEntity self = (MobEntity) (Object) this;
        if (!self.getWorld().isClient && self instanceof CreeperEntity creeper) {
            boolean weakened = creeper.hasStatusEffect(StatusEffects.WEAKNESS)
                    || creeper.hasStatusEffect(StatusEffects.SLOWNESS);
            ModComponents.MOB_NEURAL.get(self).updateCreeperWeakened(weakened);
        }
    }
}
