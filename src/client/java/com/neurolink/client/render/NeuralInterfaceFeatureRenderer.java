package com.neurolink.client.render;

import com.neurolink.client.render.model.AdvancedNeuralInterfaceModel;
import com.neurolink.client.render.model.BasicNeuralInterfaceModel;
import com.neurolink.client.render.model.IntermediateNeuralInterfaceModel;
import com.neurolink.client.render.model.NeuralHeadWearableModel;
import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.logic.NeuralRenderMath;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLoader;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;

import java.util.Map;

/**
 * Renders T1/T2/T3 neural interface headgear on players and consciousness-projection body proxies,
 * expanding cleanly outside equipped head armor and rendering powered emissive/visor details at fullbright.
 */
public class NeuralInterfaceFeatureRenderer<T extends LivingEntity, M extends BipedEntityModel<T>>
        extends FeatureRenderer<T, M> {
    private final Map<Integer, NeuralHeadWearableModel> modelsByTier;

    public NeuralInterfaceFeatureRenderer(FeatureRendererContext<T, M> context, EntityModelLoader modelLoader) {
        super(context);
        this.modelsByTier = Map.of(
                1, new BasicNeuralInterfaceModel(modelLoader.getModelPart(BasicNeuralInterfaceModel.LAYER)),
                2, new IntermediateNeuralInterfaceModel(modelLoader.getModelPart(IntermediateNeuralInterfaceModel.LAYER)),
                3, new AdvancedNeuralInterfaceModel(modelLoader.getModelPart(AdvancedNeuralInterfaceModel.LAYER))
        );
    }

    @Override
    public void render(
            MatrixStack matrices,
            VertexConsumerProvider vertexConsumers,
            int light,
            T entity,
            float limbAngle,
            float limbDistance,
            float tickDelta,
            float animationProgress,
            float headYaw,
            float headPitch
    ) {
        if (entity.isInvisible()) {
            return;
        }

        RenderState state = resolveRenderState(entity);
        if (state == null || state.tier() <= 0) {
            return;
        }

        NeuralHeadWearableModel wearable = modelsByTier.get(state.tier());
        if (wearable == null) {
            return;
        }

        wearable.animateWearable(animationProgress, state.powered(), state.projectingBody());

        matrices.push();
        getContextModel().getHead().rotate(matrices);

        float scale = NeuralRenderMath.resolveHeadScale(!entity.getEquippedStack(EquipmentSlot.HEAD).isEmpty());
        if (scale != 1.0f) {
            matrices.translate(0.0f, NeuralRenderMath.HEAD_CENTER_Y_BLOCKS, 0.0f);
            matrices.scale(scale, scale, scale);
            matrices.translate(0.0f, -NeuralRenderMath.HEAD_CENTER_Y_BLOCKS, 0.0f);
        }

        VertexConsumer baseConsumer = vertexConsumers.getBuffer(
                RenderLayer.getEntityCutoutNoCull(wearable.getBaseTexture())
        );
        wearable.renderBase(matrices, baseConsumer, light, OverlayTexture.DEFAULT_UV, state.powered());

        if (state.powered()) {
            float alpha = state.projectingBody()
                    ? NeuralRenderMath.computeProjectionPulseAlpha(animationProgress)
                    : 1.0f;
            VertexConsumer emissiveConsumer = vertexConsumers.getBuffer(
                    RenderLayer.getEntityTranslucentEmissive(wearable.getEmissiveTexture())
            );
            wearable.renderEmissive(
                    matrices,
                    emissiveConsumer,
                    LightmapTextureManager.MAX_LIGHT_COORDINATE,
                    OverlayTexture.DEFAULT_UV,
                    alpha
            );
        }

        matrices.pop();
    }

    private RenderState resolveRenderState(T entity) {
        if (entity instanceof PlayerEntity player) {
            PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
            return new RenderState(comp.getVisibleInterfaceTier(), comp.isVisibleInterfacePowered(), false);
        }
        if (entity instanceof NeuralBodyEntity body) {
            return new RenderState(body.getInterfaceTier(), body.isInterfacePowered(), true);
        }
        return null;
    }

    private record RenderState(int tier, boolean powered, boolean projectingBody) {
    }
}
