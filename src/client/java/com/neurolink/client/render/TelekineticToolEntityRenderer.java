package com.neurolink.client.render;

import com.neurolink.entity.TelekineticToolEntity;
import com.neurolink.logic.NeuralRenderMath;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.item.ItemRenderer;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

/**
 * Renders the floating TelekineticToolEntity using smoothed 3D flight attitude (speed pitch, turn banking),
 * dual-frequency figure-8 idle hovering, and a smooth transition into the classic symmetric working swing.
 */
public class TelekineticToolEntityRenderer extends EntityRenderer<TelekineticToolEntity> {
    private final ItemRenderer itemRenderer;

    public TelekineticToolEntityRenderer(EntityRendererFactory.Context ctx) {
        super(ctx);
        this.itemRenderer = ctx.getItemRenderer();
        this.shadowRadius = 0.25f;
    }

    @Override
    public void render(
            TelekineticToolEntity entity,
            float yaw,
            float tickDelta,
            MatrixStack matrices,
            VertexConsumerProvider vertexConsumers,
            int light
    ) {
        ItemStack stack = entity.getToolStack();
        if (stack.isEmpty()) {
            return;
        }

        matrices.push();
        float time = entity.age + tickDelta;
        float workBlend = entity.getWorkBlend(tickDelta);
        float speed = entity.getSmoothSpeed(tickDelta);
        float yawDelta = entity.getSmoothYawDelta(tickDelta);

        NeuralRenderMath.ToolIdleMotion idle = NeuralRenderMath.computeToolIdleMotion(time);
        float transitSuppress = MathHelper.clamp(speed * 2.5f, 0.0f, 1.0f);
        float idleWeight = MathHelper.clamp((1.0f - workBlend) * (1.0f - transitSuppress), 0.0f, 1.0f);

        float workBobY = NeuralRenderMath.computeClassicWorkBobY(time);
        float bobY = MathHelper.lerp(workBlend, idle.bobY() * (0.35f + 0.65f * idleWeight), workBobY);
        float driftX = idle.driftX() * idleWeight;

        matrices.translate(0.0, 0.35 + bobY, 0.0);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-entity.getYaw(tickDelta) + 90.0f));
        matrices.translate(0.0, 0.0, driftX);

        float bankRoll = NeuralRenderMath.computeToolBankRollDeg(yawDelta, speed) * (1.0f - workBlend)
                + idle.pitchDeg() * idleWeight;
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(bankRoll));

        float flightPitch = NeuralRenderMath.computeToolFlightPitchDeg(speed);
        float idleTilt = idle.rollDeg() * idleWeight;
        float nonWorkPitchZ = idleTilt + flightPitch;

        float workPitchZ = NeuralRenderMath.computeClassicWorkSwingDeg(time);
        float finalPitchZ = MathHelper.lerp(workBlend, nonWorkPitchZ, workPitchZ);
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(finalPitchZ));

        int blockLight = LightmapTextureManager.getBlockLightCoordinates(light);
        int skyLight = LightmapTextureManager.getSkyLightCoordinates(light);
        int effectiveLight = LightmapTextureManager.pack(
                NeuralRenderMath.applyMinimumBlockLight(blockLight, NeuralRenderMath.MIN_TOOL_BLOCK_LIGHT),
                skyLight
        );

        matrices.scale(1.2f, 1.2f, 1.2f);
        this.itemRenderer.renderItem(
                stack,
                ModelTransformationMode.FIXED,
                effectiveLight,
                OverlayTexture.DEFAULT_UV,
                matrices,
                vertexConsumers,
                entity.getWorld(),
                entity.getId()
        );
        matrices.pop();

        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light);
    }

    @Override
    public Identifier getTexture(TelekineticToolEntity entity) {
        return PlayerScreenHandler.BLOCK_ATLAS_TEXTURE;
    }
}
