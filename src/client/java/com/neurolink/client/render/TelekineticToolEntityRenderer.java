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
 * Renders the floating TelekineticToolEntity using vanilla ItemRenderer with gentle hover bobbing
 * and a sinusoidal chopping/swinging animation while actively working.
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
        float bob = MathHelper.sin(time * 0.14f) * 0.08f;
        matrices.translate(0.0, 0.35 + bob, 0.0);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-entity.getYaw(tickDelta) + 90.0f));

        if (entity.isWorking()) {
            float swing = MathHelper.sin(time * 0.85f) * 40.0f;
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(swing));
        } else {
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-15.0f));
        }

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
