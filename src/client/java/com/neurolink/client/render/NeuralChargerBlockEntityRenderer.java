package com.neurolink.client.render;

import com.neurolink.block.NeuralChargerBlock;
import com.neurolink.block.NeuralChargerBlockEntity;
import com.neurolink.client.render.model.NeuralHeadWearableModel;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralRenderMath;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.RotationAxis;

import java.util.Map;

/**
 * Renders the docked T1/T2/T3 3D Neural Interface hovering and rotating atop the
 * Neural Charger Precision Docking Station, with pulsing emissive feedback while charging.
 */
public class NeuralChargerBlockEntityRenderer implements BlockEntityRenderer<NeuralChargerBlockEntity> {
    private static final float DOCKED_MODEL_SCALE = 0.55f;
    private static final float DOCK_BASE_Y = 0.50f;

    private final Map<Integer, NeuralHeadWearableModel> modelsByTier;

    public NeuralChargerBlockEntityRenderer(BlockEntityRendererFactory.Context ctx) {
        this.modelsByTier = NeuralInterfaceRenderers.createModelsByTier(ctx::getLayerModelPart);
    }

    @Override
    public void render(
            NeuralChargerBlockEntity entity,
            float tickDelta,
            MatrixStack matrices,
            VertexConsumerProvider vertexConsumers,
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

        BlockState state = entity.getCachedState();
        boolean charging = state.contains(NeuralChargerBlock.CHARGING) && state.get(NeuralChargerBlock.CHARGING);
        boolean powered = charging || NeuralInterfaceItem.getEnergy(docked) > 0;
        Direction facing = state.contains(NeuralChargerBlock.FACING) ? state.get(NeuralChargerBlock.FACING) : Direction.NORTH;

        float timeTicks = entity.getWorld() != null ? entity.getWorld().getTime() + tickDelta : tickDelta;
        NeuralRenderMath.DockedHeadsetPose pose = NeuralRenderMath.computeDockedHeadsetPose(timeTicks, charging);
        model.animateWearable(timeTicks, powered, charging);

        matrices.push();
        matrices.translate(0.5f, DOCK_BASE_Y + pose.bobY(), 0.5f);
        float totalYawDeg = (180.0f - facing.asRotation()) + pose.yawDeg();
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(totalYawDeg));
        matrices.scale(-DOCKED_MODEL_SCALE, -DOCKED_MODEL_SCALE, DOCKED_MODEL_SCALE);

        NeuralInterfaceRenderers.renderWearableModel(
                model,
                matrices,
                vertexConsumers,
                light,
                powered,
                pose.emissiveAlpha()
        );

        matrices.pop();
    }
}
