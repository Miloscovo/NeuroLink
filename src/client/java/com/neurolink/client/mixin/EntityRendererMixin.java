package com.neurolink.client.mixin;

import com.neurolink.client.ClientVirtualSpaceTransition;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Suppresses floating entity nameplates once surrounding entities cross into cyber-grid hologram mode.
 */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin<T extends Entity> {
    @Inject(method = "hasLabel", at = @At("HEAD"), cancellable = true)
    private void neurolink$suppressHologramLabelCheck(T entity, CallbackInfoReturnable<Boolean> cir) {
        if (ClientVirtualSpaceTransition.shouldHideEntityExtras(entity)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "renderLabelIfPresent", at = @At("HEAD"), cancellable = true)
    private void neurolink$suppressHologramLabel(
            T entity,
            Text text,
            MatrixStack matrices,
            VertexConsumerProvider vertexConsumers,
            int light,
            CallbackInfo ci
    ) {
        if (ClientVirtualSpaceTransition.shouldHideEntityExtras(entity)) {
            ci.cancel();
        }
    }
}
