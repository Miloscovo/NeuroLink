package com.neurolink.mixin;

import com.neurolink.registry.ModDimensions;
import net.minecraft.fluid.FlowableFluid;
import net.minecraft.fluid.FluidState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Freezes scheduled fluid spread ticks inside the Virtual Space dimension.
 */
@Mixin(FlowableFluid.class)
public abstract class VirtualSpaceFlowableFluidMixin {
    @Inject(method = "onScheduledTick", at = @At("HEAD"), cancellable = true)
    private void neurolink$freezeFluidFlow(World world, BlockPos pos, FluidState state, CallbackInfo ci) {
        if (world.getRegistryKey().equals(ModDimensions.VIRTUAL_SPACE_WORLD)) {
            ci.cancel();
        }
    }
}
