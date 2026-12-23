package com.neurolink.client.render;

import com.neurolink.client.mixin.LivingEntityRendererInvoker;
import com.neurolink.logic.ConsciousnessStealthRules;
import com.neurolink.logic.ConsciousnessStealthRules.GhostSnapshot;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.PlayerModelPart;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Arm;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

/**
 * Renders the local player's consciousness hologram:
 * - Self-only third-person (F5) translucent emissive cyan-violet silhouette matched to true player scale & pose
 * - Standing hologram ghost afterimages left along the scout path (no rings, no armor, no shadows)
 * - First-person empty holographic main-hand arm while scouting
 */
public final class PlayerHologramRenderer {
    private PlayerHologramRenderer() {
    }

    public static void render(
            AbstractClientPlayerEntity player,
            PlayerEntityModel<AbstractClientPlayerEntity> model,
            LivingEntityRendererInvoker invoker,
            float tickDelta,
            MatrixStack matrices,
            VertexConsumerProvider consumers
    ) {
        if (player == null || model == null || invoker == null || matrices == null || consumers == null) {
            return;
        }
        long now = System.currentTimeMillis();
        float mix = ConsciousnessStealthRules.computeHologramColorMix(now);
        float alpha = ConsciousnessStealthRules.computeHologramAlpha(now);
        float r = MathHelper.lerp(mix, 0.36f, 0.72f);
        float g = MathHelper.lerp(mix, 0.91f, 0.52f);
        float b = MathHelper.lerp(mix, 0.92f, 1.00f);

        matrices.push();
        float bodyYaw = MathHelper.lerpAngleDegrees(tickDelta, player.prevBodyYaw, player.bodyYaw);
        float headYaw = MathHelper.lerpAngleDegrees(tickDelta, player.prevHeadYaw, player.headYaw);
        float netHeadYaw = MathHelper.wrapDegrees(headYaw - bodyYaw);
        float pitch = MathHelper.lerp(tickDelta, player.prevPitch, player.getPitch());
        float limbSpeed = Math.min(1.0f, player.limbAnimator.getSpeed(tickDelta));
        float limbPos = player.limbAnimator.getPos(tickDelta);
        float age = player.age + tickDelta;

        invoker.neurolink$invokeSetupTransforms(player, matrices, age, bodyYaw, tickDelta);
        matrices.scale(-1.0f, -1.0f, 1.0f);
        invoker.neurolink$invokeScale(player, matrices, tickDelta);
        matrices.translate(0.0f, -1.501f, 0.0f);

        boolean prevSneaking = model.sneaking;
        float prevHandSwing = model.handSwingProgress;
        boolean prevRiding = model.riding;
        boolean prevChild = model.child;
        model.child = false;
        applyCleanPlayerPose(player, model, player.isInSneakingPose());
        model.animateModel(player, limbPos, limbSpeed, tickDelta);
        model.setAngles(player, limbPos, limbSpeed, age, netHeadYaw, pitch);

        VertexConsumer holoConsumer = consumers.getBuffer(RenderLayer.getEntityTranslucentEmissive(player.getSkinTexture()));
        model.render(
                matrices,
                holoConsumer,
                LightmapTextureManager.MAX_LIGHT_COORDINATE,
                OverlayTexture.DEFAULT_UV,
                r, g, b, alpha
        );

        model.sneaking = prevSneaking;
        model.riding = prevRiding;
        model.child = prevChild;
        model.handSwingProgress = prevHandSwing;
        matrices.pop();
    }

    public static void renderGhost(
            AbstractClientPlayerEntity player,
            PlayerEntityModel<AbstractClientPlayerEntity> model,
            LivingEntityRendererInvoker invoker,
            GhostSnapshot ghost,
            float alpha,
            float colorMix,
            float tickDelta,
            MatrixStack matrices,
            VertexConsumerProvider consumers
    ) {
        if (player == null || model == null || invoker == null || ghost == null || consumers == null || alpha <= 0.01f) {
            return;
        }
        float r = MathHelper.lerp(colorMix, 0.36f, 0.72f);
        float g = MathHelper.lerp(colorMix, 0.91f, 0.52f);
        float b = MathHelper.lerp(colorMix, 0.92f, 1.00f);

        matrices.push();
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180.0f - ghost.bodyYaw()));
        if (ghost.leaningPitch() > 0.0f) {
            float tilt = MathHelper.lerp(ghost.leaningPitch(), 0.0f, -90.0f - ghost.pitch());
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(tilt));
            matrices.translate(0.0f, -1.0f, 0.3f);
        }
        matrices.scale(-1.0f, -1.0f, 1.0f);
        invoker.neurolink$invokeScale(player, matrices, tickDelta);
        matrices.translate(0.0f, -1.501f, 0.0f);
        if (ghost.sneaking()) {
            matrices.translate(0.0f, 0.125f, 0.0f);
        }

        boolean prevSneaking = model.sneaking;
        float prevHandSwing = model.handSwingProgress;
        boolean prevRiding = model.riding;
        boolean prevChild = model.child;
        float prevLeaning = model.leaningPitch;
        model.child = false;
        applyCleanPlayerPose(player, model, ghost.sneaking());
        model.leaningPitch = ghost.leaningPitch();
        float netHeadYaw = MathHelper.wrapDegrees(ghost.headYaw() - ghost.bodyYaw());
        model.setAngles(player, ghost.limbPos(), ghost.limbSpeed(), 0.0f, netHeadYaw, ghost.pitch());

        VertexConsumer holoConsumer = consumers.getBuffer(RenderLayer.getEntityTranslucentEmissive(player.getSkinTexture()));
        model.render(
                matrices,
                holoConsumer,
                LightmapTextureManager.MAX_LIGHT_COORDINATE,
                OverlayTexture.DEFAULT_UV,
                r, g, b, alpha
        );

        model.sneaking = prevSneaking;
        model.riding = prevRiding;
        model.child = prevChild;
        model.handSwingProgress = prevHandSwing;
        model.leaningPitch = prevLeaning;
        matrices.pop();
    }

    public static void renderFirstPersonArm(
            MinecraftClient client,
            AbstractClientPlayerEntity player,
            float tickDelta,
            MatrixStack matrices,
            VertexConsumerProvider consumers
    ) {
        if (client == null || player == null || matrices == null || consumers == null) {
            return;
        }
        EntityRenderer<? super AbstractClientPlayerEntity> rawRenderer =
                client.getEntityRenderDispatcher().getRenderer(player);
        if (!(rawRenderer instanceof PlayerEntityRenderer playerRenderer)) {
            return;
        }
        PlayerEntityModel<AbstractClientPlayerEntity> model = playerRenderer.getModel();

        Arm mainArm = player.getMainArm();
        boolean isRight = mainArm != Arm.LEFT;
        float side = isRight ? 1.0f : -1.0f;

        long now = System.currentTimeMillis();
        float mix = ConsciousnessStealthRules.computeHologramColorMix(now);
        float alpha = Math.min(0.72f, ConsciousnessStealthRules.computeHologramAlpha(now) + 0.14f);
        float r = MathHelper.lerp(mix, 0.36f, 0.72f);
        float g = MathHelper.lerp(mix, 0.91f, 0.52f);
        float b = MathHelper.lerp(mix, 0.92f, 1.00f);

        matrices.push();
        // Match vanilla HeldItemRenderer#renderArmHoldingItem resting empty-hand transform
        float idleBreath = MathHelper.sin((player.age + tickDelta) * 0.08f) * 0.012f;
        matrices.translate(side * 0.64000005f, -0.6f + idleBreath, -0.71999997f);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(side * 45.0f));
        matrices.translate(side * -1.0f, 3.6f, 3.5f);
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * 120.0f));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(200.0f));
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(side * -135.0f));
        matrices.translate(side * 5.6f, 0.0f, 0.0f);

        boolean prevSneaking = model.sneaking;
        float prevHandSwing = model.handSwingProgress;
        float prevLeaning = model.leaningPitch;
        model.handSwingProgress = 0.0f;
        model.sneaking = false;
        model.leaningPitch = 0.0f;
        model.setAngles(player, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f);

        ModelPart armPart = isRight ? model.rightArm : model.leftArm;
        ModelPart sleevePart = isRight ? model.rightSleeve : model.leftSleeve;
        armPart.pitch = 0.0f;
        sleevePart.pitch = 0.0f;
        armPart.visible = true;
        sleevePart.visible = player.isPartVisible(isRight ? PlayerModelPart.RIGHT_SLEEVE : PlayerModelPart.LEFT_SLEEVE);

        VertexConsumer holoConsumer = consumers.getBuffer(RenderLayer.getEntityTranslucentEmissive(player.getSkinTexture()));
        armPart.render(matrices, holoConsumer, LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV, r, g, b, alpha);
        if (sleevePart.visible) {
            sleevePart.render(matrices, holoConsumer, LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV, r, g, b, alpha);
        }

        model.sneaking = prevSneaking;
        model.handSwingProgress = prevHandSwing;
        model.leaningPitch = prevLeaning;
        matrices.pop();
    }

    private static void applyCleanPlayerPose(
            AbstractClientPlayerEntity player,
            PlayerEntityModel<AbstractClientPlayerEntity> model,
            boolean sneaking
    ) {
        model.sneaking = sneaking;
        model.riding = false;
        model.handSwingProgress = 0.0f;
        model.leftArmPose = BipedEntityModel.ArmPose.EMPTY;
        model.rightArmPose = BipedEntityModel.ArmPose.EMPTY;
        model.setVisible(true);
        model.hat.visible = player.isPartVisible(PlayerModelPart.HAT);
        model.jacket.visible = player.isPartVisible(PlayerModelPart.JACKET);
        model.leftSleeve.visible = player.isPartVisible(PlayerModelPart.LEFT_SLEEVE);
        model.rightSleeve.visible = player.isPartVisible(PlayerModelPart.RIGHT_SLEEVE);
        model.leftPants.visible = player.isPartVisible(PlayerModelPart.LEFT_PANTS_LEG);
        model.rightPants.visible = player.isPartVisible(PlayerModelPart.RIGHT_PANTS_LEG);
    }
}
