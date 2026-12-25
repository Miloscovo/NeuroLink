package com.neurolink.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes {@link LivingEntityRenderer}'s protected transform and scale hooks so hologram
 * rendering always matches the player's true scale and pose (including scaling mods).
 */
@Mixin(LivingEntityRenderer.class)
public interface LivingEntityRendererInvoker {
    @Invoker("scale")
    void neurolink$invokeScale(LivingEntity entity, PoseStack matrices, float amount);

    @Invoker("setupRotations")
    void neurolink$invokeSetupTransforms(
            LivingEntity entity,
            PoseStack matrices,
            float animationProgress,
            float bodyYaw,
            float tickDelta
    );
}
