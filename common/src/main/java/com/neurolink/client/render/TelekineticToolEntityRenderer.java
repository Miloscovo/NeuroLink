package com.neurolink.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.neurolink.entity.TelekineticToolEntity;
import com.neurolink.logic.NeuralRenderMath;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * Renders the floating TelekineticToolEntity at vanilla 1.0x item size with smoothed
 * 3D flight attitude (speed pitch, turn banking), idle hovering, and classic symmetric work swing.
 */
public class TelekineticToolEntityRenderer extends EntityRenderer<TelekineticToolEntity> {
    private final ItemRenderer itemRenderer;

    public TelekineticToolEntityRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.itemRenderer = ctx.getItemRenderer();
        this.shadowRadius = 0.25f;
    }

    @Override
    public void render(
            TelekineticToolEntity entity,
            float yaw,
            float tickDelta,
            PoseStack matrices,
            MultiBufferSource vertexConsumers,
            int light
    ) {
        ItemStack stack = entity.getToolStack();
        if (stack.isEmpty()) {
            return;
        }

        matrices.pushPose();
        float time = entity.tickCount + tickDelta;
        float workBlend = entity.getWorkBlend(tickDelta);
        float speed = entity.getSmoothSpeed(tickDelta);
        float yawDelta = entity.getSmoothYawDelta(tickDelta);

        NeuralRenderMath.ToolIdleMotion idle = NeuralRenderMath.computeToolIdleMotion(time);
        float transitSuppress = Mth.clamp(speed * 2.5f, 0.0f, 1.0f);
        float idleWeight = Mth.clamp((1.0f - workBlend) * (1.0f - transitSuppress), 0.0f, 1.0f);

        float workBobY = NeuralRenderMath.computeClassicWorkBobY(time);
        float bobY = Mth.lerp(workBlend, idle.bobY() * (0.35f + 0.65f * idleWeight), workBobY);
        float driftX = idle.driftX() * idleWeight;

        matrices.translate(0.0, 0.35 + bobY, 0.0);
        matrices.mulPose(Axis.YP.rotationDegrees(-entity.getViewYRot(tickDelta) + 90.0f));
        matrices.translate(0.0, 0.0, driftX);

        float bankRoll = NeuralRenderMath.computeToolBankRollDeg(yawDelta, speed) * (1.0f - workBlend)
                + idle.pitchDeg() * idleWeight;
        matrices.mulPose(Axis.XP.rotationDegrees(bankRoll));

        float flightPitch = NeuralRenderMath.computeToolFlightPitchDeg(speed);
        float idleTilt = idle.rollDeg() * idleWeight;
        float nonWorkPitchZ = idleTilt + flightPitch;

        float workPitchZ = NeuralRenderMath.computeClassicWorkSwingDeg(time);
        float finalPitchZ = Mth.lerp(workBlend, nonWorkPitchZ, workPitchZ);
        matrices.mulPose(Axis.ZP.rotationDegrees(finalPitchZ));

        int blockLight = LightTexture.block(light);
        int skyLight = LightTexture.sky(light);
        int effectiveLight = LightTexture.pack(
                NeuralRenderMath.applyMinimumBlockLight(blockLight, NeuralRenderMath.MIN_TOOL_BLOCK_LIGHT),
                skyLight
        );

        this.itemRenderer.renderStatic(
                stack,
                ItemDisplayContext.FIXED,
                effectiveLight,
                OverlayTexture.NO_OVERLAY,
                matrices,
                vertexConsumers,
                entity.level(),
                entity.getId()
        );
        matrices.popPose();

        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(TelekineticToolEntity entity) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
