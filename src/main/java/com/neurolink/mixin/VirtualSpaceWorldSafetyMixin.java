package com.neurolink.mixin;

import com.neurolink.registry.ModDimensions;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.TntEntity;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Prevents item drops, experience orbs, and primed TNT entities from spawning inside Neural Network Space.
 */
@Mixin(ServerWorld.class)
public abstract class VirtualSpaceWorldSafetyMixin {
    @Inject(method = "spawnEntity", at = @At("HEAD"), cancellable = true)
    private void neurolink$blockDropsAndTnt(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        ServerWorld self = (ServerWorld) (Object) this;
        if (self.getRegistryKey().equals(ModDimensions.VIRTUAL_SPACE_WORLD)
                && (entity instanceof ItemEntity
                || entity instanceof ExperienceOrbEntity
                || entity instanceof TntEntity)) {
            cir.setReturnValue(false);
        }
    }
}
