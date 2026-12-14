package com.neurolink.client.mixin;

import com.neurolink.client.VirtualSpaceDimensionEffects;
import com.neurolink.registry.ModDimensions;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Applies deep sculk cyber night sky coloring inside neurolink:virtual_space.
 */
@Mixin(ClientWorld.class)
public abstract class VirtualSpaceClientWorldMixin {
    @Inject(method = "getSkyColor", at = @At("HEAD"), cancellable = true)
    private void neurolink$virtualSpaceSkyColor(
            Vec3d cameraPos,
            float tickDelta,
            CallbackInfoReturnable<Vec3d> cir
    ) {
        ClientWorld self = (ClientWorld) (Object) this;
        if (self.getRegistryKey().equals(ModDimensions.VIRTUAL_SPACE_WORLD)) {
            cir.setReturnValue(VirtualSpaceDimensionEffects.CYBER_SKY_COLOR);
        }
    }
}
