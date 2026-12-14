package com.neurolink.client.render;

import com.neurolink.client.ClientSpatialImprintHandler;
import com.neurolink.logic.SpatialImprintRules.SelectionBox;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;

/**
 * Renders the glowing sculk-cyan (or warning red when oversized) 3D wireframe bounding box
 * and anchor corner highlights during Spatial Imprint region selection.
 */
public final class SpatialSelectionRenderer {
    private static final int COLOR_VALID = 0x2CF5E6;
    private static final int COLOR_INVALID = 0xFF5555;
    private static final int COLOR_CORNER = 0xB873FF;

    private SpatialSelectionRenderer() {
    }

    public static void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || context.world() == null) {
            return;
        }
        SelectionBox box = ClientSpatialImprintHandler.getPreviewBox();
        BlockPos p1 = ClientSpatialImprintHandler.getCornerP1();
        if (box == null || p1 == null) {
            return;
        }

        MatrixStack matrices = context.matrixStack();
        VertexConsumerProvider consumers = context.consumers();
        if (matrices == null || consumers == null) {
            return;
        }

        boolean valid = ClientSpatialImprintHandler.isPreviewBoxValid(client);
        int hex = valid ? COLOR_VALID : COLOR_INVALID;
        float r = ((hex >> 16) & 0xFF) / 255.0f;
        float g = ((hex >> 8) & 0xFF) / 255.0f;
        float b = (hex & 0xFF) / 255.0f;

        Vec3d cam = context.camera().getPos();
        double minX = box.min().getX() - cam.x - 0.004;
        double minY = box.min().getY() - cam.y - 0.004;
        double minZ = box.min().getZ() - cam.z - 0.004;
        double maxX = box.max().getX() + 1.0 - cam.x + 0.004;
        double maxY = box.max().getY() + 1.0 - cam.y + 0.004;
        double maxZ = box.max().getZ() + 1.0 - cam.z + 0.004;

        VertexConsumer fillConsumer = consumers.getBuffer(RenderLayer.getDebugFilledBox());
        WorldRenderer.renderFilledBox(
                matrices, fillConsumer,
                minX, minY, minZ, maxX, maxY, maxZ,
                r, g, b, 0.11f
        );

        VertexConsumer lineConsumer = consumers.getBuffer(RenderLayer.getLines());
        VoxelShape boxShape = VoxelShapes.cuboid(0.0, 0.0, 0.0, box.width() + 0.008, box.height() + 0.008, box.depth() + 0.008);
        WorldRenderer.drawShapeOutline(
                matrices, lineConsumer, boxShape,
                minX, minY, minZ,
                r, g, b, 0.95f, false
        );

        // Highlight corner anchor P1 (and P2 if set) in amethyst accent
        drawCornerMarker(matrices, consumers, p1, cam);
        BlockPos p2 = ClientSpatialImprintHandler.getCornerP2();
        if (p2 != null && !p2.equals(p1)) {
            drawCornerMarker(matrices, consumers, p2, cam);
        }
    }

    private static void drawCornerMarker(MatrixStack matrices, VertexConsumerProvider consumers, BlockPos pos, Vec3d cam) {
        float cr = ((COLOR_CORNER >> 16) & 0xFF) / 255.0f;
        float cg = ((COLOR_CORNER >> 8) & 0xFF) / 255.0f;
        float cb = (COLOR_CORNER & 0xFF) / 255.0f;

        double ox = pos.getX() - cam.x - 0.01;
        double oy = pos.getY() - cam.y - 0.01;
        double oz = pos.getZ() - cam.z - 0.01;
        VertexConsumer fillConsumer = consumers.getBuffer(RenderLayer.getDebugFilledBox());
        WorldRenderer.renderFilledBox(
                matrices, fillConsumer,
                ox, oy, oz, ox + 1.02, oy + 1.02, oz + 1.02,
                cr, cg, cb, 0.22f
        );
    }
}
