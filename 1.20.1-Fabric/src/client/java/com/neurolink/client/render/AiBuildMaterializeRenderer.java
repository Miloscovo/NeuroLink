package com.neurolink.client.render;

import com.neurolink.client.ClientVirtualSpaceState;
import com.neurolink.client.ClientVirtualSpaceTransition;
import com.neurolink.logic.aibuild.AiBuildMaterializeMath;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Renders per-block Sculk Cyber-Grid fading shells and a bottom-up horizontal cyan scanline
 * during AI Builder construction inside Neural Network Space.
 *
 * <p>Uses interior-face culling for adjacent full-cube shells and {@code OutlineShape} fitting
 * for stairs, slabs, fences, doors, torches, lanterns, and other non-full blocks.
 */
public final class AiBuildMaterializeRenderer {
    private static final Map<Long, ShellEntry> ACTIVE_SHELLS = new HashMap<>();

    private static boolean active = false;
    private static boolean hasBounds = false;
    private static int originX;
    private static int originY;
    private static int originZ;
    private static int width = 1;
    private static int height = 1;
    private static int depth = 1;
    private static long startMs = -1L;
    private static long finishMs = -1L;
    private static long lastFrameMs = -1L;
    private static double currentBeamY = 64.0;
    private static double targetBeamY = 64.0;

    private record ShellEntry(int x, int y, int z, long startMs) {
    }

    private AiBuildMaterializeRenderer() {
    }

    public static void reset() {
        ACTIVE_SHELLS.clear();
        active = false;
        hasBounds = false;
        startMs = -1L;
        finishMs = -1L;
        lastFrameMs = -1L;
    }

    public static void onStart(int ox, int oy, int oz, int w, int h, int d) {
        long now = System.currentTimeMillis();
        ACTIVE_SHELLS.clear();
        originX = ox;
        originY = oy;
        originZ = oz;
        width = Math.max(1, w);
        height = Math.max(1, h);
        depth = Math.max(1, d);
        hasBounds = true;
        active = true;
        startMs = now;
        finishMs = -1L;
        lastFrameMs = now;
        currentBeamY = oy;
        targetBeamY = oy;
    }

    public static void onBatch(List<BlockPos> positions, int frontierY) {
        long now = System.currentTimeMillis();
        if (!hasBounds && positions != null && !positions.isEmpty()) {
            BlockPos first = positions.get(0);
            originX = first.getX();
            originY = first.getY();
            originZ = first.getZ();
            width = 1;
            height = 1;
            depth = 1;
            hasBounds = true;
            active = true;
            startMs = now;
            finishMs = -1L;
            currentBeamY = frontierY;
            targetBeamY = frontierY;
            lastFrameMs = now;
        }
        if (positions != null) {
            for (BlockPos p : positions) {
                ACTIVE_SHELLS.put(p.asLong(), new ShellEntry(p.getX(), p.getY(), p.getZ(), now));
            }
        }
        if (frontierY > targetBeamY) {
            targetBeamY = frontierY;
        }
    }

    public static void onFinish() {
        long now = System.currentTimeMillis();
        active = false;
        finishMs = now;
        if (hasBounds) {
            targetBeamY = Math.max(targetBeamY, originY + height);
        }
    }

    public static void render(WorldRenderContext context) {
        if (ACTIVE_SHELLS.isEmpty() && !active && !hasBounds) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        ClientWorld world = context.world();
        if (client == null || client.player == null || world == null || !ClientVirtualSpaceState.isInVirtualSpace(client)) {
            reset();
            return;
        }
        MatrixStack matrices = context.matrixStack();
        VertexConsumerProvider consumers = context.consumers();
        if (matrices == null || consumers == null) {
            return;
        }

        long now = System.currentTimeMillis();
        float deltaSec = lastFrameMs < 0L ? 0.016f : Math.max(0.0f, Math.min(0.25f, (now - lastFrameMs) / 1000.0f));
        lastFrameMs = now;

        // Prune expired fading shells
        Iterator<Map.Entry<Long, ShellEntry>> it = ACTIVE_SHELLS.entrySet().iterator();
        while (it.hasNext()) {
            if (AiBuildMaterializeMath.isBlockExpired(now - it.next().getValue().startMs())) {
                it.remove();
            }
        }

        Vec3d cam = context.camera().getPos();
        MatrixStack.Entry stackEntry = matrices.peek();
        Matrix4f posMat = stackEntry.getPositionMatrix();
        Matrix3f normMat = stackEntry.getNormalMatrix();

        // Pass 1: per-block cyber-grid fading shells
        if (!ACTIVE_SHELLS.isEmpty()) {
            RenderLayer gridLayer = RenderLayer.getEntityTranslucentEmissive(
                    ClientVirtualSpaceTransition.SCULK_GRID_TEXTURE, false
            );
            VertexConsumer gridBuf = consumers.getBuffer(gridLayer);
            BlockPos.Mutable pos = new BlockPos.Mutable();
            BlockPos.Mutable nPos = new BlockPos.Mutable();
            float nudge = AiBuildMaterializeMath.SHELL_FACE_NUDGE;

            for (ShellEntry e : ACTIVE_SHELLS.values()) {
                long age = now - e.startMs();
                float alphaF = AiBuildMaterializeMath.computeBlockGridAlpha(age);
                int alpha = MathHelper.clamp(Math.round(alphaF * 255.0f), 0, 255);
                if (alpha <= 2) {
                    continue;
                }
                pos.set(e.x(), e.y(), e.z());
                BlockState state = world.getBlockState(pos);
                if (state.isAir()) {
                    continue;
                }
                float glow = AiBuildMaterializeMath.computeBlockEdgeGlow(age);
                int r = MathHelper.clamp(Math.round(165 + 90 * glow), 0, 255);
                int g = MathHelper.clamp(Math.round(235 + 20 * glow), 0, 255);
                int b = 255;

                if (state.isFullCube(world, pos)) {
                    emitCulledFullCube(gridBuf, posMat, normMat, cam, world, nPos, e.x(), e.y(), e.z(), nudge, r, g, b, alpha, now);
                } else {
                    VoxelShape shape = state.getOutlineShape(world, pos);
                    if (shape.isEmpty()) {
                        continue;
                    }
                    List<Box> boxes = shape.getBoundingBoxes();
                    int limit = Math.min(boxes.size(), AiBuildMaterializeMath.MAX_OUTLINE_BOXES_PER_BLOCK);
                    for (int i = 0; i < limit; i++) {
                        Box box = boxes.get(i);
                        emitBoxFaces(
                                gridBuf, posMat, normMat, cam,
                                e.x() + box.minX - nudge, e.y() + box.minY - nudge, e.z() + box.minZ - nudge,
                                e.x() + box.maxX + nudge, e.y() + box.maxY + nudge, e.z() + box.maxZ + nudge,
                                (float) (box.maxX - box.minX), (float) (box.maxY - box.minY), (float) (box.maxZ - box.minZ),
                                r, g, b, alpha
                        );
                    }
                }
            }
            if (consumers instanceof VertexConsumerProvider.Immediate immediate) {
                immediate.draw(gridLayer);
            }
        }

        // Pass 2: horizontal cyan scanline plane and minimal bounds wireframe
        if (hasBounds) {
            long sinceStart = Math.max(0L, now - startMs);
            long sinceFinish = finishMs >= 0L ? Math.max(0L, now - finishMs) : -1L;
            float beamAlpha = AiBuildMaterializeMath.computeBeamAlpha(active, sinceStart, sinceFinish);
            if (!active && finishMs >= 0L && beamAlpha <= 0.005f) {
                hasBounds = false;
                return;
            }
            if (beamAlpha > 0.01f) {
                currentBeamY = AiBuildMaterializeMath.smoothBeamY(currentBeamY, targetBeamY, deltaSec);
                double maxAllowedY = originY + height;
                double clampedBeamY = Math.max(originY, Math.min(maxAllowedY, currentBeamY));
                renderScanlinePlane(matrices, consumers, cam, posMat, normMat, clampedBeamY, beamAlpha, now);
            }
        }
    }

    private static boolean hasActiveFullCubeNeighbor(ClientWorld world, BlockPos.Mutable nPos, int x, int y, int z, long now) {
        long key = BlockPos.asLong(x, y, z);
        ShellEntry neighbor = ACTIVE_SHELLS.get(key);
        if (neighbor == null) {
            return false;
        }
        if (AiBuildMaterializeMath.computeBlockGridAlpha(now - neighbor.startMs()) <= 0.05f) {
            return false;
        }
        nPos.set(x, y, z);
        return world.getBlockState(nPos).isFullCube(world, nPos);
    }

    private static void emitCulledFullCube(
            VertexConsumer out,
            Matrix4f posMat,
            Matrix3f normMat,
            Vec3d cam,
            ClientWorld world,
            BlockPos.Mutable nPos,
            int bx, int by, int bz,
            float nudge,
            int r, int g, int b, int a,
            long now
    ) {
        double x0 = bx - nudge;
        double y0 = by - nudge;
        double z0 = bz - nudge;
        double x1 = bx + 1.0 + nudge;
        double y1 = by + 1.0 + nudge;
        double z1 = bz + 1.0 + nudge;

        // Top (+Y)
        if (!hasActiveFullCubeNeighbor(world, nPos, bx, by + 1, bz, now)) {
            emitQuad(out, posMat, normMat, cam, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0f, 0f, 1f, 1f, 0f, 1f, 0f, r, g, b, a);
        }
        // Bottom (-Y)
        if (!hasActiveFullCubeNeighbor(world, nPos, bx, by - 1, bz, now)) {
            emitQuad(out, posMat, normMat, cam, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, 0f, 0f, 1f, 1f, 0f, -1f, 0f, r, g, b, a);
        }
        // North (-Z)
        if (!hasActiveFullCubeNeighbor(world, nPos, bx, by, bz - 1, now)) {
            emitQuad(out, posMat, normMat, cam, x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0, 0f, 0f, 1f, 1f, 0f, 0f, -1f, r, g, b, a);
        }
        // South (+Z)
        if (!hasActiveFullCubeNeighbor(world, nPos, bx, by, bz + 1, now)) {
            emitQuad(out, posMat, normMat, cam, x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1, 0f, 0f, 1f, 1f, 0f, 0f, 1f, r, g, b, a);
        }
        // West (-X)
        if (!hasActiveFullCubeNeighbor(world, nPos, bx - 1, by, bz, now)) {
            emitQuad(out, posMat, normMat, cam, x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1, 0f, 0f, 1f, 1f, -1f, 0f, 0f, r, g, b, a);
        }
        // East (+X)
        if (!hasActiveFullCubeNeighbor(world, nPos, bx + 1, by, bz, now)) {
            emitQuad(out, posMat, normMat, cam, x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0, 0f, 0f, 1f, 1f, 1f, 0f, 0f, r, g, b, a);
        }
    }

    private static void emitBoxFaces(
            VertexConsumer out,
            Matrix4f posMat,
            Matrix3f normMat,
            Vec3d cam,
            double x0, double y0, double z0,
            double x1, double y1, double z1,
            float sx, float sy, float sz,
            int r, int g, int b, int a
    ) {
        float uX = Math.max(0.25f, sx);
        float uY = Math.max(0.25f, sy);
        float uZ = Math.max(0.25f, sz);
        emitQuad(out, posMat, normMat, cam, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0f, 0f, uX, uZ, 0f, 1f, 0f, r, g, b, a);
        emitQuad(out, posMat, normMat, cam, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, 0f, 0f, uX, uZ, 0f, -1f, 0f, r, g, b, a);
        emitQuad(out, posMat, normMat, cam, x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0, 0f, 0f, uX, uY, 0f, 0f, -1f, r, g, b, a);
        emitQuad(out, posMat, normMat, cam, x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1, 0f, 0f, uX, uY, 0f, 0f, 1f, r, g, b, a);
        emitQuad(out, posMat, normMat, cam, x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1, 0f, 0f, uZ, uY, -1f, 0f, 0f, r, g, b, a);
        emitQuad(out, posMat, normMat, cam, x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0, 0f, 0f, uZ, uY, 1f, 0f, 0f, r, g, b, a);
    }

    private static void renderScanlinePlane(
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            Vec3d cam,
            Matrix4f posMat,
            Matrix3f normMat,
            double worldBeamY,
            float beamAlpha,
            long now
    ) {
        RenderLayer borderLayer = RenderLayer.getEntityTranslucentEmissive(
                ClientVirtualSpaceTransition.SCULK_GRID_BORDER_TEXTURE, false
        );
        VertexConsumer borderBuf = consumers.getBuffer(borderLayer);
        double wMinX = originX - 0.05;
        double wMaxX = originX + width + 0.05;
        double wMinZ = originZ - 0.05;
        double wMaxZ = originZ + depth + 0.05;
        float uScroll = ((now % 1600L) / 1600.0f);
        float uSpan = Math.max(1.0f, width * 0.5f);
        float vSpan = Math.max(1.0f, depth * 0.5f);
        int texAlpha = MathHelper.clamp(Math.round(beamAlpha * 165.0f), 0, 255);

        emitQuad(borderBuf, posMat, normMat, cam,
                wMinX, worldBeamY, wMinZ, wMinX, worldBeamY, wMaxZ, wMaxX, worldBeamY, wMaxZ, wMaxX, worldBeamY, wMinZ,
                uScroll, 0.0f, uScroll + uSpan, vSpan, 0.0f, 1.0f, 0.0f, 96, 248, 255, texAlpha);
        emitQuad(borderBuf, posMat, normMat, cam,
                wMinX, worldBeamY, wMaxZ, wMinX, worldBeamY, wMinZ, wMaxX, worldBeamY, wMinZ, wMaxX, worldBeamY, wMaxZ,
                uScroll, vSpan, uScroll + uSpan, 0.0f, 0.0f, -1.0f, 0.0f, 96, 248, 255, texAlpha);
        if (consumers instanceof VertexConsumerProvider.Immediate immediate) {
            immediate.draw(borderLayer);
        }

        double minX = originX - cam.x;
        double minY = originY - cam.y;
        double minZ = originZ - cam.z;
        double maxX = originX + width - cam.x;
        double maxY = originY + height - cam.y;
        double maxZ = originZ + depth - cam.z;
        double beamY = worldBeamY - cam.y;

        VertexConsumer fillBuf = consumers.getBuffer(RenderLayer.getDebugFilledBox());
        WorldRenderer.renderFilledBox(
                matrices, fillBuf,
                minX - 0.06, beamY - 0.035, minZ - 0.06,
                maxX + 0.06, beamY + 0.035, maxZ + 0.06,
                0.17f, 0.96f, 0.90f, 0.22f * beamAlpha
        );
        double trailMinY = Math.max(minY, beamY - 0.45);
        if (beamY - trailMinY > 0.02) {
            WorldRenderer.renderFilledBox(
                    matrices, fillBuf,
                    minX, trailMinY, minZ,
                    maxX, beamY, maxZ,
                    0.50f, 0.85f, 0.98f, 0.07f * beamAlpha
            );
        }

        VertexConsumer lineBuf = consumers.getBuffer(RenderLayer.getLines());
        WorldRenderer.drawBox(
                matrices, lineBuf,
                minX - 0.01, minY - 0.01, minZ - 0.01,
                maxX + 0.01, maxY + 0.01, maxZ + 0.01,
                0.70f, 0.56f, 0.98f, 0.45f * beamAlpha
        );
        WorldRenderer.drawBox(
                matrices, lineBuf,
                minX - 0.07, beamY - 0.025, minZ - 0.07,
                maxX + 0.07, beamY + 0.025, maxZ + 0.07,
                0.35f, 1.0f, 0.94f, 0.90f * beamAlpha
        );
    }

    private static void emitQuad(
            VertexConsumer consumer,
            Matrix4f posMat,
            Matrix3f normMat,
            Vec3d cam,
            double x1, double y1, double z1,
            double x2, double y2, double z2,
            double x3, double y3, double z3,
            double x4, double y4, double z4,
            float u0, float v0, float u1, float v1,
            float nx, float ny, float nz,
            int r, int g, int b, int a
    ) {
        consumer.vertex(posMat, (float) (x1 - cam.x), (float) (y1 - cam.y), (float) (z1 - cam.z))
                .color(r, g, b, a).texture(u0, v0).overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(normMat, nx, ny, nz).next();
        consumer.vertex(posMat, (float) (x2 - cam.x), (float) (y2 - cam.y), (float) (z2 - cam.z))
                .color(r, g, b, a).texture(u0, v1).overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(normMat, nx, ny, nz).next();
        consumer.vertex(posMat, (float) (x3 - cam.x), (float) (y3 - cam.y), (float) (z3 - cam.z))
                .color(r, g, b, a).texture(u1, v1).overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(normMat, nx, ny, nz).next();
        consumer.vertex(posMat, (float) (x4 - cam.x), (float) (y4 - cam.y), (float) (z4 - cam.z))
                .color(r, g, b, a).texture(u1, v0).overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(normMat, nx, ny, nz).next();
    }
}
