package com.neurolink.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.neurolink.client.render.model.NeuralHeadWearableModel;
import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.logic.NeuralRenderMath;
import java.util.Map;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Renders T1/T2/T3 neural interface headgear on players and consciousness-projection body proxies,
 * expanding cleanly outside equipped head armor and rendering powered emissive/visor details at fullbright.
 */
public class NeuralInterfaceFeatureRenderer<T extends LivingEntity, M extends HumanoidModel<T>>
        extends RenderLayer<T, M> {
    private final Map<Integer, NeuralHeadWearableModel> modelsByTier;

    public NeuralInterfaceFeatureRenderer(RenderLayerParent<T, M> context, EntityModelSet modelLoader) {
        super(context);
        this.modelsByTier = NeuralInterfaceRenderers.createModelsByTier(modelLoader::bakeLayer);
    }

    @Override
    public void render(
            PoseStack matrices,
            MultiBufferSource vertexConsumers,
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

        matrices.pushPose();
        getParentModel().getHead().translateAndRotate(matrices);

        float scale = NeuralRenderMath.resolveHeadScale(!entity.getItemBySlot(EquipmentSlot.HEAD).isEmpty());
        if (scale != 1.0f) {
            matrices.translate(0.0f, NeuralRenderMath.HEAD_CENTER_Y_BLOCKS, 0.0f);
            matrices.scale(scale, scale, scale);
            matrices.translate(0.0f, -NeuralRenderMath.HEAD_CENTER_Y_BLOCKS, 0.0f);
        }

        float emissiveAlpha = state.projectingBody()
                ? NeuralRenderMath.computeProjectionPulseAlpha(animationProgress)
                : 1.0f;
        NeuralInterfaceRenderers.renderWearableModel(
                wearable,
                matrices,
                vertexConsumers,
                light,
                state.powered(),
                emissiveAlpha
        );

        matrices.popPose();
    }

    private RenderState resolveRenderState(T entity) {
        if (entity instanceof Player player) {
            PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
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
