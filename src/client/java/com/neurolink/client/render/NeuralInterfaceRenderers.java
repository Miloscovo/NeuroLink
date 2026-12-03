package com.neurolink.client.render;

import com.neurolink.client.render.model.AdvancedNeuralInterfaceModel;
import com.neurolink.client.render.model.BasicNeuralInterfaceModel;
import com.neurolink.client.render.model.IntermediateNeuralInterfaceModel;
import com.neurolink.client.render.model.NeuralHeadWearableModel;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.client.util.math.MatrixStack;

import java.util.Map;
import java.util.function.Function;

/**
 * Registers neural interface 3D entity model layers and attaches the feature renderer to players and body proxies.
 */
public final class NeuralInterfaceRenderers {
    private NeuralInterfaceRenderers() {
    }

    public static Map<Integer, NeuralHeadWearableModel> createModelsByTier(
            Function<EntityModelLayer, ModelPart> layerResolver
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
            MatrixStack matrices,
            VertexConsumerProvider vertexConsumers,
            int light,
            boolean powered,
            float emissiveAlpha
    ) {
        VertexConsumer baseConsumer = vertexConsumers.getBuffer(
                RenderLayer.getEntityCutoutNoCull(model.getBaseTexture())
        );
        model.renderBase(matrices, baseConsumer, light, OverlayTexture.DEFAULT_UV, powered);

        if (powered) {
            VertexConsumer emissiveConsumer = vertexConsumers.getBuffer(
                    RenderLayer.getEntityTranslucentEmissive(model.getEmissiveTexture())
            );
            model.renderEmissive(
                    matrices,
                    emissiveConsumer,
                    LightmapTextureManager.MAX_LIGHT_COORDINATE,
                    OverlayTexture.DEFAULT_UV,
                    emissiveAlpha
            );
        }
    }

    public static void register() {
        EntityModelLayerRegistry.registerModelLayer(
                BasicNeuralInterfaceModel.LAYER,
                BasicNeuralInterfaceModel::getTexturedModelData
        );
        EntityModelLayerRegistry.registerModelLayer(
                IntermediateNeuralInterfaceModel.LAYER,
                IntermediateNeuralInterfaceModel::getTexturedModelData
        );
        EntityModelLayerRegistry.registerModelLayer(
                AdvancedNeuralInterfaceModel.LAYER,
                AdvancedNeuralInterfaceModel::getTexturedModelData
        );
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((entityType, entityRenderer, registrationHelper, context) -> {
            if (entityRenderer instanceof PlayerEntityRenderer playerRenderer) {
                registrationHelper.register(new NeuralInterfaceFeatureRenderer<>(playerRenderer, context.getModelLoader()));
            } else if (entityRenderer instanceof NeuralBodyEntityRenderer bodyRenderer) {
                registrationHelper.register(new NeuralInterfaceFeatureRenderer<>(bodyRenderer, context.getModelLoader()));
            }
        });
    }
}
