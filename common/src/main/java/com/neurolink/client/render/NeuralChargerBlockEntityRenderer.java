package com.neurolink.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.neurolink.block.NeuralChargerBlock;
import com.neurolink.block.NeuralChargerBlockEntity;
import com.neurolink.client.render.model.NeuralHeadWearableModel;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralRenderMath;
import java.util.Map;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Renders the docked T1/T2/T3 3D Neural Interface hovering and rotating atop the
 * Neural Charger Precision Docking Station, with pulsing emissive feedback while charging.
 */
public class NeuralChargerBlockEntityRenderer implements BlockEntityRenderer<NeuralChargerBlockEntity> {
    private static final float DOCKED_MODEL_SCALE = 0.55f;
    private static final float DOCK_BASE_Y = 0.50f;

    private final Map<Integer, NeuralHeadWearableModel> modelsByTier;

    public NeuralChargerBlockEntityRenderer(BlockEntityRendererProvider.Context ctx) {
        this.modelsByTier = NeuralInterfaceRenderers.createModelsByTier(ctx::bakeLayer);
    }

    @Override
    public void render(
            NeuralChargerBlockEntity entity,
            float tickDelta,
            PoseStack matrices,
            MultiBufferSource vertexConsumers,
            int light,
            int overlay
    ) {
        ItemStack docked = entity.getDockedInterfaceStack();
        if (docked.isEmpty() || !(docked.getItem() instanceof NeuralInterfaceItem ifaceItem)) {
            return;
        }

        NeuralHeadWearableModel model = modelsByTier.get(ifaceItem.getTier());
        if (model == null) {
            return;
        }

        BlockState state = entity.getBlockState();
        boolean charging = state.hasProperty(NeuralChargerBlock.CHARGING) && state.getValue(NeuralChargerBlock.CHARGING);
        boolean powered = charging || NeuralInterfaceItem.getEnergy(docked) > 0;
        Direction facing = state.hasProperty(NeuralChargerBlock.FACING) ? state.getValue(NeuralChargerBlock.FACING) : Direction.NORTH;

        float timeTicks = entity.getLevel() != null ? entity.getLevel().getGameTime() + tickDelta : tickDelta;
        NeuralRenderMath.DockedHeadsetPose pose = NeuralRenderMath.computeDockedHeadsetPose(timeTicks, charging);
        model.animateWearable(timeTicks, powered, charging);

        matrices.pushPose();
        matrices.translate(0.5f, DOCK_BASE_Y + pose.bobY(), 0.5f);
        float totalYawDeg = (180.0f - facing.toYRot()) + pose.yawDeg();
        matrices.mulPose(Axis.YP.rotationDegrees(totalYawDeg));
        matrices.scale(-DOCKED_MODEL_SCALE, -DOCKED_MODEL_SCALE, DOCKED_MODEL_SCALE);

        NeuralInterfaceRenderers.renderWearableModel(
                model,
                matrices,
                vertexConsumers,
                light,
                powered,
                pose.emissiveAlpha()
        );

        matrices.popPose();
    }
}
