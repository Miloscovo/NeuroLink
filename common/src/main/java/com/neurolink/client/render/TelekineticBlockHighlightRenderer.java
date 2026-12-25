package com.neurolink.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.neurolink.client.ClientOperationHandler;
import com.neurolink.logic.TelekineticOperationConstants;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Renders a neural-cyan (or amber when tool tier/type is suboptimal) 3D wireframe outline
 * and translucent fill over the distant block currently aimed at for telekinetic operation.
 */
public final class TelekineticBlockHighlightRenderer {
    private TelekineticBlockHighlightRenderer() {
    }

    public static void render(
            ClientLevel level,
            PoseStack matrices,
            MultiBufferSource consumers,
            Camera camera,
            float partialTick
    ) {
        BlockPos pos = ClientOperationHandler.getAimedBlockPos();
        BlockState state = ClientOperationHandler.getAimedBlockState();
        if (pos == null || state == null || level == null || matrices == null || consumers == null || camera == null) {
            return;
        }

        VoxelShape shape = state.getShape(level, pos);
        if (shape.isEmpty()) {
            return;
        }

        int hex = ClientOperationHandler.isAimedBlockOptimal()
                ? TelekineticOperationConstants.HIGHLIGHT_OPTIMAL_COLOR
                : TelekineticOperationConstants.HIGHLIGHT_WARN_COLOR;
        float r = ((hex >> 16) & 0xFF) / 255.0f;
        float g = ((hex >> 8) & 0xFF) / 255.0f;
        float b = (hex & 0xFF) / 255.0f;

        Vec3 cam = camera.getPosition();
        double ox = pos.getX() - cam.x;
        double oy = pos.getY() - cam.y;
        double oz = pos.getZ() - cam.z;

        // 1. Subtle translucent face tint
        VertexConsumer fillConsumer = consumers.getBuffer(RenderType.debugFilledBox());
        for (AABB box : shape.toAabbs()) {
            LevelRenderer.addChainedFilledBoxVertices(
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
        VertexConsumer lineConsumer = consumers.getBuffer(RenderType.lines());
        LevelRenderer.renderVoxelShape(
                matrices,
                lineConsumer,
                shape,
                ox, oy, oz,
                r, g, b, 0.92f,
                false
        );
    }
}
