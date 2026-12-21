package com.neurolink.client.mixin;

import com.neurolink.client.ClientVirtualSpaceTransition;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.world.WorldView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Coordinates surrounding entity holographic conversion, low-terrain height synchronization,
 * scan-ring sweeps, and smooth near-camera suppression during Neural Network Space transitions.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private <E extends Entity> void neurolink$suppressShouldRenderOverlappingEntity(
            E entity,
            Frustum frustum,
            double x,
            double y,
            double z,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (ClientVirtualSpaceTransition.shouldSuppressEntityRender(entity)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "shouldRender", at = @At("RETURN"), cancellable = true)
    private <E extends Entity> void neurolink$keepLiftedLowEntityInFrustum(
            E entity,
            Frustum frustum,
            double x,
            double y,
            double z,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (cir.getReturnValueZ() || entity == null || frustum == null) {
            return;
        }
        if (ClientVirtualSpaceTransition.shouldSuppressEntityRender(entity)) {
            return;
        }
        float liftDelta = ClientVirtualSpaceTransition.getEntityLowLiftDelta(entity);
        if (liftDelta > 0.05f && entity.shouldRender(x, y - liftDelta, z)) {
            if (frustum.isVisible(entity.getVisibilityBoundingBox().offset(0.0, liftDelta, 0.0).expand(0.5))) {
                cir.setReturnValue(true);
            }
        }
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private <E extends Entity> void neurolink$suppressRenderOverlappingEntity(
            E entity,
            double x,
            double y,
            double z,
            float yaw,
            float tickDelta,
            MatrixStack matrices,
            VertexConsumerProvider vertexConsumers,
            int light,
            CallbackInfo ci
    ) {
        if (ClientVirtualSpaceTransition.shouldSuppressEntityRender(entity)) {
            ci.cancel();
        }
    }

    @ModifyVariable(method = "render", at = @At("HEAD"), ordinal = 1, argsOnly = true)
    private <E extends Entity> double neurolink$applyEntityLowTerrainLift(
            double y,
            E entity,
            double x,
            double origY,
            double z,
            float yaw,
            float tickDelta,
            MatrixStack matrices,
            VertexConsumerProvider vertexConsumers,
            int light
    ) {
        return y + ClientVirtualSpaceTransition.getEntityLowLiftDelta(entity);
    }

    @ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true)
    private <E extends Entity> VertexConsumerProvider neurolink$wrapEntityHologramConsumers(
            VertexConsumerProvider vertexConsumers,
            E entity,
            double x,
            double y,
            double z,
            float yaw,
            float tickDelta,
            MatrixStack matrices,
            VertexConsumerProvider origVertexConsumers,
            int light
    ) {
        return ClientVirtualSpaceTransition.beginEntityHologramScope(entity, matrices, vertexConsumers);
    }

    @Inject(method = "render", at = @At("TAIL"))
    private <E extends Entity> void neurolink$finishEntityHologramPass(
            E entity,
            double x,
            double y,
            double z,
            float yaw,
            float tickDelta,
            MatrixStack matrices,
            VertexConsumerProvider vertexConsumers,
            int light,
            CallbackInfo ci
    ) {
        ClientVirtualSpaceTransition.finishEntityHologramScope(matrices, vertexConsumers);
    }

    @Inject(method = "renderFire", at = @At("HEAD"), cancellable = true)
    private void neurolink$suppressFireOnHologramEntity(
            MatrixStack matrices,
            VertexConsumerProvider vertexConsumers,
            Entity entity,
            CallbackInfo ci
    ) {
        if (ClientVirtualSpaceTransition.shouldHideEntityExtras(entity)) {
            ci.cancel();
        }
    }

    @Inject(method = "renderShadow", at = @At("HEAD"), cancellable = true)
    private static void neurolink$suppressShadowOnHologramEntity(
            MatrixStack matrices,
            VertexConsumerProvider vertexConsumers,
            Entity entity,
            float opacity,
            float tickDelta,
            WorldView world,
            float radius,
            CallbackInfo ci
    ) {
        if (ClientVirtualSpaceTransition.shouldHideEntityExtras(entity)) {
            ci.cancel();
        }
    }

    @ModifyVariable(method = "renderShadow", at = @At("HEAD"), argsOnly = true)
    private static VertexConsumerProvider neurolink$unwrapShadowConsumers(
            VertexConsumerProvider vertexConsumers
    ) {
        return ClientVirtualSpaceTransition.unwrapEntityVertexConsumers(vertexConsumers);
    }
}
