package com.neurolink.client.mixin;

import com.neurolink.client.VirtualSpaceDimensionEffects;
import com.neurolink.logic.VirtualSpaceRules;
import net.minecraft.client.render.DimensionEffects;
import net.minecraft.world.dimension.DimensionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Provides custom sculk cyber DimensionEffects for neurolink:virtual_space without mutating static maps.
 */
@Mixin(DimensionEffects.class)
public abstract class VirtualSpaceDimensionEffectsMixin {
    @Inject(method = "byDimensionType", at = @At("HEAD"), cancellable = true)
    private static void neurolink$resolveVirtualSpaceEffects(
            DimensionType dimensionType,
            CallbackInfoReturnable<DimensionEffects> cir
    ) {
        if (dimensionType != null && VirtualSpaceRules.DIMENSION_ID.equals(dimensionType.effects())) {
            cir.setReturnValue(VirtualSpaceDimensionEffects.INSTANCE);
        }
    }
}
