package com.neurolink.mixin;

import com.neurolink.registry.ModDimensions;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.LavaFluid;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Prevents decorative reproduced lava from spawning fires inside the Virtual Space dimension.
 */
@Mixin(LavaFluid.class)
public abstract class VirtualSpaceLavaFluidMixin {
    @Inject(method = "onRandomTick", at = @At("HEAD"), cancellable = true)
    private void neurolink$freezeLavaIgnition(World world, BlockPos pos, FluidState state, Random random, CallbackInfo ci) {
        if (world.getRegistryKey().equals(ModDimensions.VIRTUAL_SPACE_WORLD)) {
            ci.cancel();
        }
    }
}
