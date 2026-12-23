package com.neurolink.client.mixin;

import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes {@link LivingEntityRenderer}'s protected transform and scale hooks so hologram
 * rendering always matches the player's true scale and pose (including scaling mods).
 */
@Mixin(LivingEntityRenderer.class)
public interface LivingEntityRendererInvoker {
    @Invoker("scale")
    void neurolink$invokeScale(LivingEntity entity, MatrixStack matrices, float amount);

    @Invoker("setupTransforms")
    void neurolink$invokeSetupTransforms(
            LivingEntity entity,
            MatrixStack matrices,
            float animationProgress,
            float bodyYaw,
            float tickDelta
    );
}
