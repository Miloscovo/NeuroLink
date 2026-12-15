package com.neurolink.client.mixin;

import com.neurolink.client.ClientVirtualSpaceTransition;
import com.neurolink.client.VirtualSpaceDimensionEffects;
import com.neurolink.registry.ModDimensions;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Applies deep sculk cyber night sky coloring inside neurolink:virtual_space
 * and smoothly cross-fades reality sky/clouds into the cyber horizon during dive transitions.
 */
@Mixin(ClientWorld.class)
public abstract class VirtualSpaceClientWorldMixin {
    @Inject(method = "getSkyColor", at = @At("RETURN"), cancellable = true)
    private void neurolink$virtualSpaceSkyColor(
            Vec3d cameraPos,
            float tickDelta,
            CallbackInfoReturnable<Vec3d> cir
    ) {
        ClientWorld self = (ClientWorld) (Object) this;
        if (self.getRegistryKey().equals(ModDimensions.VIRTUAL_SPACE_WORLD)) {
            cir.setReturnValue(VirtualSpaceDimensionEffects.CYBER_SKY_COLOR);
            return;
        }
        float blend = ClientVirtualSpaceTransition.getRealityCyberBlend();
        if (blend > 0.001f) {
            Vec3d original = cir.getReturnValue();
            if (original != null) {
                cir.setReturnValue(original.lerp(VirtualSpaceDimensionEffects.CYBER_SKY_COLOR, blend));
            }
        }
    }

    @Inject(method = "getCloudsColor", at = @At("RETURN"), cancellable = true)
    private void neurolink$crossFadeCloudsIntoCyberHorizon(
            float tickDelta,
            CallbackInfoReturnable<Vec3d> cir
    ) {
        ClientWorld self = (ClientWorld) (Object) this;
        if (self.getRegistryKey().equals(ModDimensions.VIRTUAL_SPACE_WORLD)) {
            return;
        }
        float blend = ClientVirtualSpaceTransition.getRealityCyberBlend();
        if (blend > 0.001f) {
            Vec3d original = cir.getReturnValue();
            if (original != null) {
                cir.setReturnValue(original.lerp(VirtualSpaceDimensionEffects.CYBER_FOG_COLOR, blend));
            }
        }
    }
}
