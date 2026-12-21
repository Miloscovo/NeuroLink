package com.neurolink.mixin;

import com.neurolink.registry.ModDimensions;
import net.minecraft.block.BlockState;
import net.minecraft.block.FireBlock;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Prevents decorative reproduced fire from spreading or burning blocks inside Virtual Space.
 */
@Mixin(FireBlock.class)
public abstract class VirtualSpaceFireBlockMixin {
    @Inject(method = "scheduledTick", at = @At("HEAD"), cancellable = true)
    private void neurolink$freezeFireSpread(BlockState state, ServerWorld world, BlockPos pos, Random random, CallbackInfo ci) {
        if (world.getRegistryKey().equals(ModDimensions.VIRTUAL_SPACE_WORLD)) {
            ci.cancel();
        }
    }
}
