package com.neurolink.client.render;

import com.neurolink.client.ClientOperationHandler;
import com.neurolink.logic.TelekineticOperationConstants;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;

/**
 * Renders a neural-cyan (or amber when tool tier/type is suboptimal) 3D wireframe outline
 * and translucent fill over the distant block currently aimed at for telekinetic operation.
 */
public final class TelekineticBlockHighlightRenderer {
    private TelekineticBlockHighlightRenderer() {
    }

    public static void render(WorldRenderContext context) {
        BlockPos pos = ClientOperationHandler.getAimedBlockPos();
        BlockState state = ClientOperationHandler.getAimedBlockState();
        if (pos == null || state == null || context.world() == null) {
            return;
        }

        MatrixStack matrices = context.matrixStack();
        VertexConsumerProvider consumers = context.consumers();
        if (matrices == null || consumers == null) {
            return;
        }

        VoxelShape shape = state.getOutlineShape(context.world(), pos);
        if (shape.isEmpty()) {
            return;
        }

        int hex = ClientOperationHandler.isAimedBlockOptimal()
                ? TelekineticOperationConstants.HIGHLIGHT_OPTIMAL_COLOR
                : TelekineticOperationConstants.HIGHLIGHT_WARN_COLOR;
        float r = ((hex >> 16) & 0xFF) / 255.0f;
        float g = ((hex >> 8) & 0xFF) / 255.0f;
        float b = (hex & 0xFF) / 255.0f;

        Vec3d cam = context.camera().getPos();
        double ox = pos.getX() - cam.x;
        double oy = pos.getY() - cam.y;
        double oz = pos.getZ() - cam.z;

        // 1. Subtle translucent face tint
        VertexConsumer fillConsumer = consumers.getBuffer(RenderLayer.getDebugFilledBox());
        for (Box box : shape.getBoundingBoxes()) {
            WorldRenderer.renderFilledBox(
                    matrices,
                    fillConsumer,
                    ox + box.minX - 0.002,
                    oy + box.minY - 0.002,
                    oz + box.minZ - 0.002,
                    ox + box.maxX + 0.002,
                    oy + box.maxY + 0.002,
                    oz + box.maxZ + 0.002,
                    r, g, b, 0.18f
            );
        }

        // 2. Crisp VoxelShape wireframe outline
        VertexConsumer lineConsumer = consumers.getBuffer(RenderLayer.getLines());
        WorldRenderer.drawShapeOutline(
                matrices,
                lineConsumer,
                shape,
                ox, oy, oz,
                r, g, b, 0.92f,
                false
        );
    }
}
