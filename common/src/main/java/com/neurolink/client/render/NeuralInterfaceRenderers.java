package com.neurolink.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.neurolink.client.render.model.AdvancedNeuralInterfaceModel;
import com.neurolink.client.render.model.BasicNeuralInterfaceModel;
import com.neurolink.client.render.model.IntermediateNeuralInterfaceModel;
import com.neurolink.client.render.model.NeuralHeadWearableModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;

import java.util.Map;
import java.util.function.Function;

/**
 * Helper utilities for creating and rendering 3D neural interface headgear models.
 */
public final class NeuralInterfaceRenderers {
    private NeuralInterfaceRenderers() {
    }

    public static Map<Integer, NeuralHeadWearableModel> createModelsByTier(
            Function<ModelLayerLocation, ModelPart> layerResolver
    ) {
        return Map.of(
                1, new BasicNeuralInterfaceModel(layerResolver.apply(BasicNeuralInterfaceModel.LAYER)),
                2, new IntermediateNeuralInterfaceModel(layerResolver.apply(IntermediateNeuralInterfaceModel.LAYER)),
                3, new AdvancedNeuralInterfaceModel(layerResolver.apply(AdvancedNeuralInterfaceModel.LAYER))
        );
    }

    /**
     * Two-pass base + fullbright emissive render helper shared across worn headgear and docked charger display.
     */
    public static void renderWearableModel(
            NeuralHeadWearableModel model,
            PoseStack matrices,
            MultiBufferSource vertexConsumers,
            int light,
            boolean powered,
            float emissiveAlpha
    ) {
        VertexConsumer baseConsumer = vertexConsumers.getBuffer(
                RenderType.entityCutoutNoCull(model.getBaseTexture())
        );
        model.renderBase(matrices, baseConsumer, light, OverlayTexture.NO_OVERLAY, powered);

        if (powered) {
            VertexConsumer emissiveConsumer = vertexConsumers.getBuffer(
                    RenderType.entityTranslucentEmissive(model.getEmissiveTexture())
            );
            model.renderEmissive(
                    matrices,
                    emissiveConsumer,
                    LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY,
                    emissiveAlpha
            );
        }
    }
}
