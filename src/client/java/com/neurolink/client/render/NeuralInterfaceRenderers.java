package com.neurolink.client.render;

import com.neurolink.client.render.model.AdvancedNeuralInterfaceModel;
import com.neurolink.client.render.model.BasicNeuralInterfaceModel;
import com.neurolink.client.render.model.IntermediateNeuralInterfaceModel;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.minecraft.client.render.entity.PlayerEntityRenderer;

/**
 * Registers neural interface 3D entity model layers and attaches the feature renderer to players and body proxies.
 */
public final class NeuralInterfaceRenderers {
    private NeuralInterfaceRenderers() {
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
