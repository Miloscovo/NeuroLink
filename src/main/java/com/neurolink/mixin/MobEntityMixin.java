package com.neurolink.mixin;

import com.neurolink.component.MobNeuralComponent;
import com.neurolink.component.ModComponents;
import net.minecraft.entity.mob.MobEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts vanilla mob AI when a mob is actively controlled by a projecting player.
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
}
