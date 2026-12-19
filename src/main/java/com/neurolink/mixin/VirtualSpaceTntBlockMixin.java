package com.neurolink.mixin;

import com.neurolink.registry.ModDimensions;
import net.minecraft.block.TntBlock;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Prevents TNT blocks from priming inside Neural Network Space.
 */
@Mixin(TntBlock.class)
public abstract class VirtualSpaceTntBlockMixin {
    @Inject(
            method = "primeTnt(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/entity/LivingEntity;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void neurolink$preventTntPrime(World world, BlockPos pos, LivingEntity igniter, CallbackInfo ci) {
        if (world != null && world.getRegistryKey().equals(ModDimensions.VIRTUAL_SPACE_WORLD)) {
            ci.cancel();
        }
    }
}
