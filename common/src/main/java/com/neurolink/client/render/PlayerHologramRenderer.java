package com.neurolink.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.neurolink.client.mixin.LivingEntityRendererInvoker;
import com.neurolink.logic.ConsciousnessStealthRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;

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
            AbstractClientPlayer player,
            PlayerModel<AbstractClientPlayer> model,
            LivingEntityRendererInvoker invoker,
            float tickDelta,
            PoseStack matrices,
            MultiBufferSource consumers
    ) {
        if (player == null || model == null || invoker == null || matrices == null || consumers == null) {
            return;
        }
        long now = System.currentTimeMillis();
        float mix = ConsciousnessStealthRules.computeHologramColorMix(now);
        float alpha = ConsciousnessStealthRules.computeHologramAlpha(now);
        float r = Mth.lerp(mix, 0.36f, 0.72f);
        float g = Mth.lerp(mix, 0.91f, 0.52f);
        float b = Mth.lerp(mix, 0.92f, 1.00f);

        matrices.pushPose();
        float bodyYaw = Mth.rotLerp(tickDelta, player.yBodyRotO, player.yBodyRot);
        float headYaw = Mth.rotLerp(tickDelta, player.yHeadRotO, player.yHeadRot);
        float netHeadYaw = Mth.wrapDegrees(headYaw - bodyYaw);
        float pitch = Mth.lerp(tickDelta, player.xRotO, player.getXRot());
        float limbSpeed = Math.min(1.0f, player.walkAnimation.speed(tickDelta));
        float limbPos = player.walkAnimation.position(tickDelta);
        float age = player.tickCount + tickDelta;

        invoker.neurolink$invokeSetupTransforms(player, matrices, age, bodyYaw, tickDelta);
        matrices.scale(-1.0f, -1.0f, 1.0f);
        invoker.neurolink$invokeScale(player, matrices, tickDelta);
        matrices.translate(0.0f, -1.501f, 0.0f);

        boolean prevSneaking = model.crouching;
        float prevHandSwing = model.attackTime;
        boolean prevRiding = model.riding;
        boolean prevChild = model.young;
        model.young = false;
        applyCleanPlayerPose(player, model, player.isCrouching());
        model.prepareMobModel(player, limbPos, limbSpeed, tickDelta);
        model.setupAnim(player, limbPos, limbSpeed, age, netHeadYaw, pitch);

        VertexConsumer holoConsumer = consumers.getBuffer(RenderType.entityTranslucentEmissive(player.getSkinTextureLocation()));
        model.renderToBuffer(
                matrices,
                holoConsumer,
                LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY,
                r, g, b, alpha
        );

        model.crouching = prevSneaking;
        model.riding = prevRiding;
        model.young = prevChild;
        model.attackTime = prevHandSwing;
        matrices.popPose();
    }

    public static void renderFirstPersonArm(
            Minecraft client,
            AbstractClientPlayer player,
            float tickDelta,
            PoseStack matrices,
            MultiBufferSource consumers
    ) {
        if (client == null || player == null || matrices == null || consumers == null) {
            return;
        }
        EntityRenderer<? super AbstractClientPlayer> rawRenderer =
                client.getEntityRenderDispatcher().getRenderer(player);
        if (!(rawRenderer instanceof PlayerRenderer playerRenderer)) {
            return;
        }
        PlayerModel<AbstractClientPlayer> model = playerRenderer.getModel();

        HumanoidArm mainArm = player.getMainArm();
        boolean isRight = mainArm != HumanoidArm.LEFT;
        float side = isRight ? 1.0f : -1.0f;

        long now = System.currentTimeMillis();
        float mix = ConsciousnessStealthRules.computeHologramColorMix(now);
        float alpha = Math.min(0.72f, ConsciousnessStealthRules.computeHologramAlpha(now) + 0.14f);
        float r = Mth.lerp(mix, 0.36f, 0.72f);
        float g = Mth.lerp(mix, 0.91f, 0.52f);
        float b = Mth.lerp(mix, 0.92f, 1.00f);

        matrices.pushPose();
        // Match vanilla HeldItemRenderer#renderArmHoldingItem resting empty-hand transform
        float idleBreath = Mth.sin((player.tickCount + tickDelta) * 0.08f) * 0.012f;
        matrices.translate(side * 0.64000005f, -0.6f + idleBreath, -0.71999997f);
        matrices.mulPose(Axis.YP.rotationDegrees(side * 45.0f));
        matrices.translate(side * -1.0f, 3.6f, 3.5f);
        matrices.mulPose(Axis.ZP.rotationDegrees(side * 120.0f));
        matrices.mulPose(Axis.XP.rotationDegrees(200.0f));
        matrices.mulPose(Axis.YP.rotationDegrees(side * -135.0f));
        matrices.translate(side * 5.6f, 0.0f, 0.0f);

        boolean prevSneaking = model.crouching;
        float prevHandSwing = model.attackTime;
        float prevLeaning = model.swimAmount;
        model.attackTime = 0.0f;
        model.crouching = false;
        model.swimAmount = 0.0f;
        model.setupAnim(player, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f);

        ModelPart armPart = isRight ? model.rightArm : model.leftArm;
        ModelPart sleevePart = isRight ? model.rightSleeve : model.leftSleeve;
        armPart.xRot = 0.0f;
        sleevePart.xRot = 0.0f;
        armPart.visible = true;
        sleevePart.visible = player.isModelPartShown(isRight ? PlayerModelPart.RIGHT_SLEEVE : PlayerModelPart.LEFT_SLEEVE);

        VertexConsumer holoConsumer = consumers.getBuffer(RenderType.entityTranslucentEmissive(player.getSkinTextureLocation()));
        armPart.render(matrices, holoConsumer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, r, g, b, alpha);
        if (sleevePart.visible) {
            sleevePart.render(matrices, holoConsumer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, r, g, b, alpha);
        }

        model.crouching = prevSneaking;
        model.attackTime = prevHandSwing;
        model.swimAmount = prevLeaning;
        matrices.popPose();
    }

    private static void applyCleanPlayerPose(
            AbstractClientPlayer player,
            PlayerModel<AbstractClientPlayer> model,
            boolean sneaking
    ) {
        model.crouching = sneaking;
        model.riding = false;
        model.attackTime = 0.0f;
        model.leftArmPose = HumanoidModel.ArmPose.EMPTY;
        model.rightArmPose = HumanoidModel.ArmPose.EMPTY;
        model.setAllVisible(true);
        model.hat.visible = player.isModelPartShown(PlayerModelPart.HAT);
        model.jacket.visible = player.isModelPartShown(PlayerModelPart.JACKET);
        model.leftSleeve.visible = player.isModelPartShown(PlayerModelPart.LEFT_SLEEVE);
        model.rightSleeve.visible = player.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE);
        model.leftPants.visible = player.isModelPartShown(PlayerModelPart.LEFT_PANTS_LEG);
        model.rightPants.visible = player.isModelPartShown(PlayerModelPart.RIGHT_PANTS_LEG);
    }
}
