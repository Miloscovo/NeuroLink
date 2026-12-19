package com.neurolink.client.render;

import com.neurolink.client.ClientSpatialImprintHandler;
import com.neurolink.client.ClientVirtualSpaceState;
import com.neurolink.logic.SpatialImprintRules.SelectionBox;
import com.neurolink.logic.VirtualSpaceInteractionRules.BuildBounds;
import com.neurolink.logic.VirtualSpaceInteractionRules.ResizeFace;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Renders the glowing sculk-cyan (or warning red when oversized) 3D wireframe bounding box,
 * corner voxel highlights, vertical plumb beam, P1-altitude projection frame, and ground
 * landing reticle during Spatial Imprint region selection.
 */
public final class SpatialSelectionRenderer {
    private static final int COLOR_VALID = 0x2CF5E6;
    private static final int COLOR_INVALID = 0xFF5555;
    private static final int COLOR_CORNER = 0xB873FF;
    private static final int COLOR_CORNER_OUTLINE = 0xDFAAFF;
    private static final int COLOR_PLUMB = 0xC88BFF;
    private static final int MAX_GROUND_SCAN_DEPTH = 48;

    private SpatialSelectionRenderer() {
    }

    public static void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientWorld world = context.world();
        if (client == null || world == null) {
            return;
        }
        MatrixStack matrices = context.matrixStack();
        VertexConsumerProvider consumers = context.consumers();
        if (matrices == null || consumers == null) {
            return;
        }
        if (ClientSpatialImprintHandler.isResizeModeActive(client)) {
            renderResizePreview(context, matrices, consumers);
            return;
        }
        SelectionBox box = ClientSpatialImprintHandler.getPreviewBox();
        BlockPos p1 = ClientSpatialImprintHandler.getCornerP1();
        if (box == null || p1 == null) {
            return;
        }

        boolean valid = ClientSpatialImprintHandler.isPreviewBoxValid(client);
        boolean editActive = ClientSpatialImprintHandler.isScannerEditActive(client);
        int hex = valid ? COLOR_VALID : COLOR_INVALID;
        float r = red(hex);
        float g = green(hex);
        float b = blue(hex);

        Vec3d cam = context.camera().getPos();
        double minX = box.min().getX() - cam.x - 0.004;
        double minY = box.min().getY() - cam.y - 0.004;
        double minZ = box.min().getZ() - cam.z - 0.004;
        double maxX = box.max().getX() + 1.0 - cam.x + 0.004;
        double maxY = box.max().getY() + 1.0 - cam.y + 0.004;
        double maxZ = box.max().getZ() + 1.0 - cam.z + 0.004;

        float boxFillAlpha = editActive ? 0.11f : 0.03f;
        float boxLineAlpha = editActive ? 0.95f : 0.36f;

        VertexConsumer fillConsumer = consumers.getBuffer(RenderLayer.getDebugFilledBox());
        WorldRenderer.renderFilledBox(
                matrices, fillConsumer,
                minX, minY, minZ, maxX, maxY, maxZ,
                r, g, b, boxFillAlpha
        );

        VertexConsumer lineConsumer = consumers.getBuffer(RenderLayer.getLines());
        VoxelShape boxShape = VoxelShapes.cuboid(0.0, 0.0, 0.0, box.width() + 0.008, box.height() + 0.008, box.depth() + 0.008);
        WorldRenderer.drawShapeOutline(
                matrices, lineConsumer, boxShape,
                minX, minY, minZ,
                r, g, b, boxLineAlpha, false
        );

        BlockPos lockedP2 = ClientSpatialImprintHandler.getCornerP2();
        if (!editActive) {
            drawCornerMarker(matrices, consumers, p1, cam, 0.05f, COLOR_CORNER_OUTLINE, 0.32f, false);
            if (lockedP2 != null && !lockedP2.equals(p1)) {
                int p2OutlineHex = valid ? COLOR_CORNER_OUTLINE : COLOR_INVALID;
                drawCornerMarker(matrices, consumers, lockedP2, cam, 0.05f, p2OutlineHex, 0.32f, false);
            }
            return;
        }

        // Active scanner edit mode: bright corner markers, airborne inner core, and plumb/plane guides
        BlockPos liveP2 = ClientSpatialImprintHandler.getLiveAimedBlock();
        BlockPos activeP2 = lockedP2 != null ? lockedP2 : liveP2;
        boolean airborneLiveP2 = lockedP2 == null && liveP2 != null && ClientSpatialImprintHandler.isLiveAimedInAir();

        drawCornerMarker(
                matrices, consumers, p1, cam,
                0.22f, COLOR_CORNER_OUTLINE, 0.88f, false
        );

        if (activeP2 != null && !activeP2.equals(p1)) {
            int p2OutlineHex = valid ? COLOR_CORNER_OUTLINE : COLOR_INVALID;
            float p2FillAlpha = lockedP2 != null ? 0.22f : (airborneLiveP2 ? 0.19f : 0.14f);
            float p2OutlineAlpha = lockedP2 != null ? 0.95f : (airborneLiveP2 ? 0.98f : 0.78f);
            drawCornerMarker(
                    matrices, consumers, activeP2, cam,
                    p2FillAlpha, p2OutlineHex, p2OutlineAlpha, airborneLiveP2
            );
            drawAlignmentGuides(matrices, consumers, world, p1, activeP2, cam, valid);
        }
    }

    private static void renderResizePreview(
            WorldRenderContext context,
            MatrixStack matrices,
            VertexConsumerProvider consumers
    ) {
        BuildBounds preview = ClientSpatialImprintHandler.getResizePreviewBounds();
        ResizeFace face = ClientSpatialImprintHandler.getResizeSelectedFace();
        if (preview == null || face == null) {
            return;
        }
        Vec3d cam = context.camera().getPos();
        double minX = preview.originX() - cam.x - 0.008;
        double minY = preview.originY() - cam.y - 0.008;
        double minZ = preview.originZ() - cam.z - 0.008;
        double maxX = preview.originX() + preview.width() - cam.x + 0.008;
        double maxY = preview.originY() + preview.height() - cam.y + 0.008;
        double maxZ = preview.originZ() + preview.depth() - cam.z + 0.008;

        VertexConsumer fillConsumer = consumers.getBuffer(RenderLayer.getDebugFilledBox());
        WorldRenderer.renderFilledBox(
                matrices, fillConsumer,
                minX, minY, minZ, maxX, maxY, maxZ,
                red(COLOR_VALID), green(COLOR_VALID), blue(COLOR_VALID), 0.06f
        );

        VertexConsumer lineConsumer = consumers.getBuffer(RenderLayer.getLines());
        VoxelShape previewShape = VoxelShapes.cuboid(
                0.0, 0.0, 0.0, preview.width() + 0.016, preview.height() + 0.016, preview.depth() + 0.016
        );
        WorldRenderer.drawShapeOutline(
                matrices, lineConsumer, previewShape,
                minX, minY, minZ,
                red(COLOR_VALID), green(COLOR_VALID), blue(COLOR_VALID), 0.95f, false
        );

        BuildBounds current = ClientVirtualSpaceState.getActiveBuildBounds();
        if (current != null && !current.equals(preview)) {
            double cMinX = current.originX() - cam.x - 0.003;
            double cMinY = current.originY() - cam.y - 0.003;
            double cMinZ = current.originZ() - cam.z - 0.003;
            VoxelShape currentShape = VoxelShapes.cuboid(
                    0.0, 0.0, 0.0, current.width() + 0.006, current.height() + 0.006, current.depth() + 0.006
            );
            WorldRenderer.drawShapeOutline(
                    matrices, lineConsumer, currentShape,
                    cMinX, cMinY, cMinZ,
                    red(0xF5B041), green(0xF5B041), blue(0xF5B041), 0.55f, false
            );
        }

        double fx0 = minX;
        double fy0 = minY;
        double fz0 = minZ;
        double fx1 = maxX;
        double fy1 = maxY;
        double fz1 = maxZ;
        double eps = 0.03;
        switch (face) {
            case EAST -> fx0 = fx1 - eps;
            case WEST -> fx1 = fx0 + eps;
            case SOUTH -> fz0 = fz1 - eps;
            case NORTH -> fz1 = fz0 + eps;
            case TOP -> fy0 = fy1 - eps;
        }
        WorldRenderer.renderFilledBox(
                matrices, fillConsumer,
                fx0, fy0, fz0, fx1, fy1, fz1,
                red(COLOR_CORNER), green(COLOR_CORNER), blue(COLOR_CORNER), 0.24f
        );
        WorldRenderer.drawBox(
                matrices, lineConsumer,
                fx0, fy0, fz0, fx1, fy1, fz1,
                red(COLOR_CORNER_OUTLINE), green(COLOR_CORNER_OUTLINE), blue(COLOR_CORNER_OUTLINE), 0.98f
        );
    }

    private static void drawCornerMarker(
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            BlockPos pos,
            Vec3d cam,
            float fillAlpha,
            int outlineHex,
            float outlineAlpha,
            boolean drawInnerCore
    ) {
        float cr = red(COLOR_CORNER);
        float cg = green(COLOR_CORNER);
        float cb = blue(COLOR_CORNER);

        double ox = pos.getX() - cam.x - 0.01;
        double oy = pos.getY() - cam.y - 0.01;
        double oz = pos.getZ() - cam.z - 0.01;
        VertexConsumer fillConsumer = consumers.getBuffer(RenderLayer.getDebugFilledBox());
        WorldRenderer.renderFilledBox(
                matrices, fillConsumer,
                ox, oy, oz, ox + 1.02, oy + 1.02, oz + 1.02,
                cr, cg, cb, fillAlpha
        );
        if (drawInnerCore) {
            double cx = pos.getX() + 0.5 - cam.x;
            double cy = pos.getY() + 0.5 - cam.y;
            double cz = pos.getZ() + 0.5 - cam.z;
            WorldRenderer.renderFilledBox(
                    matrices, fillConsumer,
                    cx - 0.14, cy - 0.14, cz - 0.14,
                    cx + 0.14, cy + 0.14, cz + 0.14,
                    red(outlineHex), green(outlineHex), blue(outlineHex), 0.42f
            );
        }

        VertexConsumer lineConsumer = consumers.getBuffer(RenderLayer.getLines());
        WorldRenderer.drawBox(
                matrices, lineConsumer,
                ox, oy, oz, ox + 1.02, oy + 1.02, oz + 1.02,
                red(outlineHex), green(outlineHex), blue(outlineHex), outlineAlpha
        );
    }

    /**
     * Draws a CAD-style coordinate projection connecting P1 and active P2:
     * - Horizontal footprint frame on P1's altitude slice (P1.y + 0.5)
     * - Vertical plumb beam passing through P2 down to P1's plane and any solid ground below
     * - Ground/roof landing reticle directly below P2 for 1-block alignment in open air
     */
    private static void drawAlignmentGuides(
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            ClientWorld world,
            BlockPos p1,
            BlockPos activeP2,
            Vec3d cam,
            boolean valid
    ) {
        double p1Cx = p1.getX() + 0.5 - cam.x;
        double p1Cy = p1.getY() + 0.5 - cam.y;
        double p1Cz = p1.getZ() + 0.5 - cam.z;

        double p2Cx = activeP2.getX() + 0.5 - cam.x;
        double p2Cy = activeP2.getY() + 0.5 - cam.y;
        double p2Cz = activeP2.getZ() + 0.5 - cam.z;

        @Nullable Double groundSurfaceWorldY = findGroundSurfaceBelow(world, activeP2);
        Double groundCamY = groundSurfaceWorldY != null ? groundSurfaceWorldY - cam.y : null;

        int planeHex = valid ? COLOR_VALID : COLOR_INVALID;
        int plumbHex = valid ? COLOR_PLUMB : COLOR_INVALID;
        float pr = red(planeHex);
        float pg = green(planeHex);
        float pb = blue(planeHex);
        float br = red(plumbHex);
        float bg = green(plumbHex);
        float bb = blue(plumbHex);

        Matrix4f posMat = matrices.peek().getPositionMatrix();
        Matrix3f normMat = matrices.peek().getNormalMatrix();
        VertexConsumer lines = consumers.getBuffer(RenderLayer.getLines());

        // 1. Horizontal alignment rectangle on P1's altitude slice showing X/Z span to P2's column
        boolean sameXZ = p1.getX() == activeP2.getX() && p1.getZ() == activeP2.getZ();
        if (!sameXZ) {
            drawLineSegment(posMat, normMat, lines, p1Cx, p1Cy, p1Cz, p2Cx, p1Cy, p1Cz, pr, pg, pb, 0.52f);
            drawLineSegment(posMat, normMat, lines, p2Cx, p1Cy, p1Cz, p2Cx, p1Cy, p2Cz, pr, pg, pb, 0.52f);
            drawLineSegment(posMat, normMat, lines, p1Cx, p1Cy, p1Cz, p1Cx, p1Cy, p2Cz, pr, pg, pb, 0.35f);
            drawLineSegment(posMat, normMat, lines, p1Cx, p1Cy, p2Cz, p2Cx, p1Cy, p2Cz, pr, pg, pb, 0.35f);
        }

        // Small column marker on P1's plane directly under/over P2 when P2 differs vertically from P1
        if (p1.getY() != activeP2.getY()) {
            drawHorizontalSquare(posMat, normMat, lines, activeP2.getX() - cam.x + 0.08, activeP2.getZ() - cam.z + 0.08,
                    activeP2.getX() - cam.x + 0.92, activeP2.getZ() - cam.z + 0.92, p1Cy, br, bg, bb, 0.72f);
        }

        // 2. Vertical plumb beam connecting P2, P1's plane, and ground below (if suspended in air)
        double topY = Math.max(p1Cy, p2Cy);
        double bottomY = Math.min(p1Cy, p2Cy);
        if (groundCamY != null && groundCamY < bottomY) {
            bottomY = groundCamY;
        }
        if (topY - bottomY > 0.05) {
            drawLineSegment(posMat, normMat, lines, p2Cx, topY, p2Cz, p2Cx, bottomY, p2Cz, br, bg, bb, 0.85f);
        }

        // 3. Solid surface landing reticle directly beneath P2 (if below P2 block bottom)
        if (groundCamY != null && groundSurfaceWorldY < activeP2.getY() + 0.05) {
            double gx0 = activeP2.getX() - cam.x + 0.06;
            double gx1 = activeP2.getX() - cam.x + 0.94;
            double gz0 = activeP2.getZ() - cam.z + 0.06;
            double gz1 = activeP2.getZ() - cam.z + 0.94;
            drawHorizontalSquare(posMat, normMat, lines, gx0, gz0, gx1, gz1, groundCamY, br, bg, bb, 0.90f);
            drawLineSegment(posMat, normMat, lines, gx0, groundCamY, gz0, gx1, groundCamY, gz1, pr, pg, pb, 0.55f);
            drawLineSegment(posMat, normMat, lines, gx1, groundCamY, gz0, gx0, groundCamY, gz1, pr, pg, pb, 0.55f);
        }
    }

    private static @Nullable Double findGroundSurfaceBelow(ClientWorld world, BlockPos origin) {
        int minY = Math.max(world.getBottomY(), origin.getY() - MAX_GROUND_SCAN_DEPTH);
        BlockPos.Mutable scan = new BlockPos.Mutable();
        for (int y = origin.getY() - 1; y >= minY; y--) {
            scan.set(origin.getX(), y, origin.getZ());
            if (!world.isChunkLoaded(scan.getX() >> 4, scan.getZ() >> 4)) {
                return null;
            }
            if (!world.getBlockState(scan).isAir()) {
                return y + 1.008;
            }
        }
        return null;
    }

    private static void drawHorizontalSquare(
            Matrix4f posMat,
            Matrix3f normMat,
            VertexConsumer lines,
            double minX,
            double minZ,
            double maxX,
            double maxZ,
            double y,
            float r,
            float g,
            float b,
            float a
    ) {
        drawLineSegment(posMat, normMat, lines, minX, y, minZ, maxX, y, minZ, r, g, b, a);
        drawLineSegment(posMat, normMat, lines, maxX, y, minZ, maxX, y, maxZ, r, g, b, a);
        drawLineSegment(posMat, normMat, lines, maxX, y, maxZ, minX, y, maxZ, r, g, b, a);
        drawLineSegment(posMat, normMat, lines, minX, y, maxZ, minX, y, minZ, r, g, b, a);
    }

    private static void drawLineSegment(
            Matrix4f posMat,
            Matrix3f normMat,
            VertexConsumer lines,
            double x1,
            double y1,
            double z1,
            double x2,
            double y2,
            double z2,
            float r,
            float g,
            float b,
            float a
    ) {
        float dx = (float) (x2 - x1);
        float dy = (float) (y2 - y1);
        float dz = (float) (z2 - z1);
        float len = MathHelper.sqrt(dx * dx + dy * dy + dz * dz);
        float nx = len > 1.0E-5f ? dx / len : 0.0f;
        float ny = len > 1.0E-5f ? dy / len : 1.0f;
        float nz = len > 1.0E-5f ? dz / len : 0.0f;
        lines.vertex(posMat, (float) x1, (float) y1, (float) z1).color(r, g, b, a).normal(normMat, nx, ny, nz).next();
        lines.vertex(posMat, (float) x2, (float) y2, (float) z2).color(r, g, b, a).normal(normMat, nx, ny, nz).next();
    }

    private static float red(int hex) {
        return ((hex >> 16) & 0xFF) / 255.0f;
    }

    private static float green(int hex) {
        return ((hex >> 8) & 0xFF) / 255.0f;
    }

    private static float blue(int hex) {
        return (hex & 0xFF) / 255.0f;
    }
}
