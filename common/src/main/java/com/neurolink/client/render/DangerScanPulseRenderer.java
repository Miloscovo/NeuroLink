package com.neurolink.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.neurolink.client.ClientDangerScanState;
import com.neurolink.client.ClientDangerScanState.ActiveWave;
import com.neurolink.client.ClientDangerScanState.TargetRevealEntry;
import com.neurolink.logic.DangerScanRules;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Renders the Danger Warning Chip's local terrain-hugging cyber pulse scan line in neural cyan
 * ({@code #33E6FF}) with vertical step risers, a translucent trailing ground glow band, and a
 * subtle block-top cyber grid. Swept hostile targets keep crimson ping rings ({@code #FF3B30})
 * for crisp cold/warm threat contrast. Uses only standard {@link RenderType#lines()} and
 * {@link RenderType#debugQuads()} for vanilla and shader-pack compatibility.
 */
public final class DangerScanPulseRenderer {
    private static final float BAND_LIFT = 0.025f;
    private static final float GRID_LIFT = 0.032f;
    private static final float CONTOUR_LIFT = (float) DangerScanRules.TERRAIN_SURFACE_LIFT;
    private static final float CORE_EXTRA_LIFT = 0.018f;
    private static final float TILE_INSET = 0.03f;
    private static final double STEP_RISER_MIN_DY = 0.06;

    private static final float PRIMARY_R = ((DangerScanRules.WAVE_COLOR_PRIMARY >> 16) & 0xFF) / 255.0f;
    private static final float PRIMARY_G = ((DangerScanRules.WAVE_COLOR_PRIMARY >> 8) & 0xFF) / 255.0f;
    private static final float PRIMARY_B = (DangerScanRules.WAVE_COLOR_PRIMARY & 0xFF) / 255.0f;

    private static final float SECONDARY_R = ((DangerScanRules.WAVE_COLOR_SECONDARY >> 16) & 0xFF) / 255.0f;
    private static final float SECONDARY_G = ((DangerScanRules.WAVE_COLOR_SECONDARY >> 8) & 0xFF) / 255.0f;
    private static final float SECONDARY_B = (DangerScanRules.WAVE_COLOR_SECONDARY & 0xFF) / 255.0f;

    private static final float CORE_R = ((DangerScanRules.WAVE_CORE_HIGHLIGHT >> 16) & 0xFF) / 255.0f;
    private static final float CORE_G = ((DangerScanRules.WAVE_CORE_HIGHLIGHT >> 8) & 0xFF) / 255.0f;
    private static final float CORE_B = (DangerScanRules.WAVE_CORE_HIGHLIGHT & 0xFF) / 255.0f;

    private static final float PING_PRIMARY_R = ((DangerScanRules.PING_COLOR_PRIMARY >> 16) & 0xFF) / 255.0f;
    private static final float PING_PRIMARY_G = ((DangerScanRules.PING_COLOR_PRIMARY >> 8) & 0xFF) / 255.0f;
    private static final float PING_PRIMARY_B = (DangerScanRules.PING_COLOR_PRIMARY & 0xFF) / 255.0f;

    private static final float PING_SECONDARY_R = ((DangerScanRules.PING_COLOR_SECONDARY >> 16) & 0xFF) / 255.0f;
    private static final float PING_SECONDARY_G = ((DangerScanRules.PING_COLOR_SECONDARY >> 8) & 0xFF) / 255.0f;
    private static final float PING_SECONDARY_B = (DangerScanRules.PING_COLOR_SECONDARY & 0xFF) / 255.0f;

    private static long cachedWaveStartMs = Long.MIN_VALUE;
    private static final Map<Long, Double> SURFACE_HEIGHT_CACHE = new HashMap<>(512);

    private DangerScanPulseRenderer() {
    }

    public static void render(
            ClientLevel level,
            PoseStack poseStack,
            MultiBufferSource consumers,
            Camera camera,
            float partialTick
    ) {
        if (level == null || poseStack == null || consumers == null || camera == null) {
            return;
        }
        long now = System.currentTimeMillis();
        ActiveWave wave = ClientDangerScanState.getActiveWave();
        var entries = ClientDangerScanState.getTargetEntries();
        if (wave == null) {
            if (!SURFACE_HEIGHT_CACHE.isEmpty()) {
                SURFACE_HEIGHT_CACHE.clear();
                cachedWaveStartMs = Long.MIN_VALUE;
            }
            if (entries.isEmpty()) {
                return;
            }
        } else if (wave.startMs() != cachedWaveStartMs) {
            SURFACE_HEIGHT_CACHE.clear();
            cachedWaveStartMs = wave.startMs();
        }

        Vec3 cam = camera.getPosition();

        if (wave != null) {
            long elapsed = now - wave.startMs();
            double progress = (double) elapsed / (double) wave.waveDurationMs();
            double radius = DangerScanRules.computeWaveRadius(elapsed, wave.waveDurationMs(), wave.maxRadius());
            float alpha = (float) DangerScanRules.computeWaveAlpha(progress);
            if (radius > 0.1 && alpha > 0.01f) {
                renderTerrainCyberWave(level, poseStack, consumers, cam, wave.origin(), radius, alpha);
            }
        }

        if (!entries.isEmpty()) {
            renderTargetPingRings(level, poseStack, consumers, cam, camera, entries, now, partialTick);
        }
    }

    private static void renderTerrainCyberWave(
            ClientLevel level,
            PoseStack poseStack,
            MultiBufferSource consumers,
            Vec3 cam,
            Vec3 origin,
            double radius,
            float alpha
    ) {
        Matrix4f posMat = poseStack.last().pose();
        Matrix3f normMat = poseStack.last().normal();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos aboveCursor = new BlockPos.MutableBlockPos();

        double innerR = Math.max(0.0, radius - DangerScanRules.TERRAIN_BAND_WIDTH);
        int minBx = Mth.floor(origin.x - radius);
        int maxBx = Mth.floor(origin.x + radius);
        int minBz = Mth.floor(origin.z - radius);
        int maxBz = Mth.floor(origin.z + radius);

        // 1. Trailing terrain-hugging glow band & subtle block-top cyber grid
        VertexConsumer quads = consumers.getBuffer(RenderType.debugQuads());
        VertexConsumer lines = consumers.getBuffer(RenderType.lines());

        for (int bx = minBx; bx <= maxBx; bx++) {
            double cx = bx + 0.5;
            double dx = cx - origin.x;
            for (int bz = minBz; bz <= maxBz; bz++) {
                double cz = bz + 0.5;
                double dz = cz - origin.z;
                double distSq = dx * dx + dz * dz;
                if (distSq > radius * radius || distSq < innerR * innerR) {
                    continue;
                }
                double dist = Math.sqrt(distSq);
                float bandFactor = (float) DangerScanRules.computeTrailingBandFactor(
                        dist, radius, DangerScanRules.TERRAIN_BAND_WIDTH
                );
                float tileAlpha = bandFactor * alpha;
                if (tileAlpha <= 0.02f) {
                    continue;
                }
                double surfaceY = getCachedSurfaceY(level, bx, bz, origin.y, cursor, aboveCursor);
                if (!Double.isFinite(surfaceY)) {
                    continue;
                }

                float x0 = (float) (bx - cam.x);
                float z0 = (float) (bz - cam.z);
                float qy = (float) (surfaceY - cam.y) + BAND_LIFT;

                float rCol = Mth.lerp(bandFactor, SECONDARY_R, PRIMARY_R);
                float gCol = Mth.lerp(bandFactor, SECONDARY_G, PRIMARY_G);
                float bCol = Mth.lerp(bandFactor, SECONDARY_B, PRIMARY_B);

                drawTileQuadDoubleSided(posMat, quads, x0, qy, z0, x0 + 1.0f, z0 + 1.0f, rCol, gCol, bCol, tileAlpha * 0.22f);

                float gridAlpha = tileAlpha * 0.34f;
                if (gridAlpha > 0.015f) {
                    float gy = (float) (surfaceY - cam.y) + GRID_LIFT;
                    drawInsetTileOutline(
                            posMat, normMat, lines,
                            x0 + TILE_INSET, gy, z0 + TILE_INSET,
                            x0 + 1.0f - TILE_INSET, z0 + 1.0f - TILE_INSET,
                            rCol, gCol, bCol, gridAlpha
                    );
                }
            }
        }

        // 2. Leading terrain-hugging contour laser line with vertical step risers & icy-white core lip
        int segments = DangerScanRules.computeRingSegmentCount(radius);
        double[] sampleX = new double[segments];
        double[] sampleZ = new double[segments];
        double[] sampleY = new double[segments];
        double stepAngle = (Math.PI * 2.0) / segments;
        for (int i = 0; i < segments; i++) {
            double angle = i * stepAngle;
            double wx = origin.x + Math.cos(angle) * radius;
            double wz = origin.z + Math.sin(angle) * radius;
            sampleX[i] = wx;
            sampleZ[i] = wz;
            sampleY[i] = getCachedSurfaceY(level, Mth.floor(wx), Mth.floor(wz), origin.y, cursor, aboveCursor);
        }

        float mainAlpha = alpha * 0.96f;
        float coreAlpha = alpha * 0.72f;
        for (int i = 0; i < segments; i++) {
            int next = (i + 1) % segments;
            double y0 = sampleY[i];
            double y1 = sampleY[next];
            if (!DangerScanRules.shouldConnectTerrainStep(y0, y1, DangerScanRules.TERRAIN_STEP_MAX_DY)) {
                continue;
            }
            float x0 = (float) (sampleX[i] - cam.x);
            float z0 = (float) (sampleZ[i] - cam.z);
            float x1 = (float) (sampleX[next] - cam.x);
            float z1 = (float) (sampleZ[next] - cam.z);
            float fy0 = (float) (y0 - cam.y) + CONTOUR_LIFT;
            float fy1 = (float) (y1 - cam.y) + CONTOUR_LIFT;

            if (Math.abs(y1 - y0) > STEP_RISER_MIN_DY) {
                float mx = (x0 + x1) * 0.5f;
                float mz = (z0 + z1) * 0.5f;
                // Primary contour laser climbs steps cleanly via vertical riser
                drawLine3D(posMat, normMat, lines, x0, fy0, z0, mx, fy0, mz, PRIMARY_R, PRIMARY_G, PRIMARY_B, mainAlpha);
                drawLine3D(posMat, normMat, lines, mx, fy0, mz, mx, fy1, mz, PRIMARY_R, PRIMARY_G, PRIMARY_B, mainAlpha * 0.9f);
                drawLine3D(posMat, normMat, lines, mx, fy1, mz, x1, fy1, z1, PRIMARY_R, PRIMARY_G, PRIMARY_B, mainAlpha);

                drawLine3D(posMat, normMat, lines, x0, fy0 + CORE_EXTRA_LIFT, z0, mx, fy0 + CORE_EXTRA_LIFT, mz, CORE_R, CORE_G, CORE_B, coreAlpha);
                drawLine3D(posMat, normMat, lines, mx, fy1 + CORE_EXTRA_LIFT, mz, x1, fy1 + CORE_EXTRA_LIFT, z1, CORE_R, CORE_G, CORE_B, coreAlpha);
            } else {
                drawLine3D(posMat, normMat, lines, x0, fy0, z0, x1, fy1, z1, PRIMARY_R, PRIMARY_G, PRIMARY_B, mainAlpha);
                drawLine3D(posMat, normMat, lines, x0, fy0 + CORE_EXTRA_LIFT, z0, x1, fy1 + CORE_EXTRA_LIFT, z1, CORE_R, CORE_G, CORE_B, coreAlpha);
            }
        }
    }

    private static double getCachedSurfaceY(
            ClientLevel level,
            int bx,
            int bz,
            double originY,
            BlockPos.MutableBlockPos cursor,
            BlockPos.MutableBlockPos aboveCursor
    ) {
        long key = BlockPos.asLong(bx, 0, bz);
        Double cached = SURFACE_HEIGHT_CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        double sampled = sampleSurfaceY(level, bx, bz, originY, cursor, aboveCursor);
        SURFACE_HEIGHT_CACHE.put(key, sampled);
        return sampled;
    }

    private static double sampleSurfaceY(
            ClientLevel level,
            int bx,
            int bz,
            double originY,
            BlockPos.MutableBlockPos cursor,
            BlockPos.MutableBlockPos aboveCursor
    ) {
        if (!level.hasChunk(bx >> 4, bz >> 4)) {
            return Double.NaN;
        }
        int baseY = Mth.floor(originY);
        int minY = Math.max(level.getMinBuildHeight(), baseY - DangerScanRules.TERRAIN_SEARCH_HALF_HEIGHT);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, baseY + DangerScanRules.TERRAIN_SEARCH_HALF_HEIGHT);
        if (minY > maxY) {
            return Double.NaN;
        }

        // If the column is solid at foot height (e.g. climbing stairs/hills), scan upward for
        // the first open surface; otherwise scan downward so caves/interiors hug their own floor.
        if (isSupportBlock(level, bx, baseY, bz, cursor)) {
            for (int y = baseY; y <= maxY; y++) {
                double top = getValidSurfaceTop(level, bx, y, bz, cursor, aboveCursor);
                if (Double.isFinite(top)) {
                    return top;
                }
            }
            return Double.NaN;
        }
        for (int y = baseY; y >= minY; y--) {
            double top = getValidSurfaceTop(level, bx, y, bz, cursor, aboveCursor);
            if (Double.isFinite(top)) {
                return top;
            }
        }
        return Double.NaN;
    }

    private static boolean isSupportBlock(
            ClientLevel level,
            int bx,
            int y,
            int bz,
            BlockPos.MutableBlockPos cursor
    ) {
        cursor.set(bx, y, bz);
        BlockState state = level.getBlockState(cursor);
        if (!state.getFluidState().isEmpty()) {
            return true;
        }
        return !state.getCollisionShape(level, cursor).isEmpty();
    }

    private static double getValidSurfaceTop(
            ClientLevel level,
            int bx,
            int y,
            int bz,
            BlockPos.MutableBlockPos cursor,
            BlockPos.MutableBlockPos aboveCursor
    ) {
        cursor.set(bx, y, bz);
        BlockState state = level.getBlockState(cursor);
        FluidState fluid = state.getFluidState();
        double top;
        if (!fluid.isEmpty()) {
            top = y + fluid.getHeight(level, cursor);
        } else {
            VoxelShape shape = state.getCollisionShape(level, cursor);
            if (shape.isEmpty()) {
                return Double.NaN;
            }
            top = y + shape.max(Direction.Axis.Y);
        }
        aboveCursor.set(bx, y + 1, bz);
        if (aboveCursor.getY() < level.getMaxBuildHeight()) {
            BlockState above = level.getBlockState(aboveCursor);
            if (above.isCollisionShapeFullBlock(level, aboveCursor)) {
                return Double.NaN;
            }
            // Prefer the top surface of connected liquid columns
            if (!fluid.isEmpty() && !above.getFluidState().isEmpty()) {
                return Double.NaN;
            }
        }
        return top;
    }

    private static void renderTargetPingRings(
            ClientLevel level,
            PoseStack poseStack,
            MultiBufferSource consumers,
            Vec3 cam,
            Camera camera,
            java.util.Collection<TargetRevealEntry> entries,
            long now,
            float partialTick
    ) {
        VertexConsumer lines = null;
        for (TargetRevealEntry entry : entries) {
            long pingElapsed = now - entry.revealAtMs();
            if (pingElapsed < 0L || pingElapsed >= DangerScanRules.PING_RING_DURATION_MS) {
                continue;
            }
            Entity entity = level.getEntity(entry.entityId());
            if (entity == null || !entity.isAlive()) {
                continue;
            }
            if (lines == null) {
                lines = consumers.getBuffer(RenderType.lines());
            }
            float t = pingElapsed / (float) DangerScanRules.PING_RING_DURATION_MS;
            float ease = 1.0f - (1.0f - t) * (1.0f - t);
            float startR = Math.max(0.45f, entity.getBbWidth() * 0.55f);
            float endR = Math.max(1.25f, entity.getBbWidth() * 1.45f);
            float ringRadius = Mth.lerp(ease, startR, endR);
            float pingAlpha = (1.0f - t) * 0.92f;

            double ex = Mth.lerp(partialTick, entity.xo, entity.getX());
            double ey = Mth.lerp(partialTick, entity.yo, entity.getY()) + entity.getBbHeight() * 0.5;
            double ez = Mth.lerp(partialTick, entity.zo, entity.getZ());

            poseStack.pushPose();
            poseStack.translate(ex - cam.x, ey - cam.y, ez - cam.z);
            poseStack.mulPose(camera.rotation());
            Matrix4f pMat = poseStack.last().pose();
            Matrix3f nMat = poseStack.last().normal();
            drawBillboardDiamond(pMat, nMat, lines, ringRadius, PING_PRIMARY_R, PING_PRIMARY_G, PING_PRIMARY_B, pingAlpha);
            drawBillboardRing(pMat, nMat, lines, ringRadius * 0.72f, 16, PING_SECONDARY_R, PING_SECONDARY_G, PING_SECONDARY_B, pingAlpha * 0.75f);
            poseStack.popPose();
        }
    }

    private static void drawTileQuadDoubleSided(
            Matrix4f posMat,
            VertexConsumer quads,
            float minX,
            float y,
            float minZ,
            float maxX,
            float maxZ,
            float r,
            float g,
            float b,
            float a
    ) {
        if (a <= 0.005f) {
            return;
        }
        // Top face
        quads.vertex(posMat, minX, y, minZ).color(r, g, b, a).endVertex();
        quads.vertex(posMat, minX, y, maxZ).color(r, g, b, a).endVertex();
        quads.vertex(posMat, maxX, y, maxZ).color(r, g, b, a).endVertex();
        quads.vertex(posMat, maxX, y, minZ).color(r, g, b, a).endVertex();

        // Bottom face
        quads.vertex(posMat, maxX, y, minZ).color(r, g, b, a).endVertex();
        quads.vertex(posMat, maxX, y, maxZ).color(r, g, b, a).endVertex();
        quads.vertex(posMat, minX, y, maxZ).color(r, g, b, a).endVertex();
        quads.vertex(posMat, minX, y, minZ).color(r, g, b, a).endVertex();
    }

    private static void drawInsetTileOutline(
            Matrix4f posMat,
            Matrix3f normMat,
            VertexConsumer lines,
            float minX,
            float y,
            float minZ,
            float maxX,
            float maxZ,
            float r,
            float g,
            float b,
            float a
    ) {
        drawLine3D(posMat, normMat, lines, minX, y, minZ, maxX, y, minZ, r, g, b, a);
        drawLine3D(posMat, normMat, lines, maxX, y, minZ, maxX, y, maxZ, r, g, b, a);
        drawLine3D(posMat, normMat, lines, maxX, y, maxZ, minX, y, maxZ, r, g, b, a);
        drawLine3D(posMat, normMat, lines, minX, y, maxZ, minX, y, minZ, r, g, b, a);
    }

    private static void drawLine3D(
            Matrix4f posMat,
            Matrix3f normMat,
            VertexConsumer lines,
            float x1,
            float y1,
            float z1,
            float x2,
            float y2,
            float z2,
            float r,
            float g,
            float b,
            float a
    ) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float dz = z2 - z1;
        float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        float nx = len > 1.0E-5f ? dx / len : 1.0f;
        float ny = len > 1.0E-5f ? dy / len : 0.0f;
        float nz = len > 1.0E-5f ? dz / len : 0.0f;
        lines.vertex(posMat, x1, y1, z1).color(r, g, b, a).normal(normMat, nx, ny, nz).endVertex();
        lines.vertex(posMat, x2, y2, z2).color(r, g, b, a).normal(normMat, nx, ny, nz).endVertex();
    }

    private static void drawBillboardDiamond(
            Matrix4f posMat,
            Matrix3f normMat,
            VertexConsumer lines,
            float radius,
            float r,
            float g,
            float b,
            float a
    ) {
        drawLine3D(posMat, normMat, lines, 0.0f, radius, 0.0f, radius, 0.0f, 0.0f, r, g, b, a);
        drawLine3D(posMat, normMat, lines, radius, 0.0f, 0.0f, 0.0f, -radius, 0.0f, r, g, b, a);
        drawLine3D(posMat, normMat, lines, 0.0f, -radius, 0.0f, -radius, 0.0f, 0.0f, r, g, b, a);
        drawLine3D(posMat, normMat, lines, -radius, 0.0f, 0.0f, 0.0f, radius, 0.0f, r, g, b, a);
    }

    private static void drawBillboardRing(
            Matrix4f posMat,
            Matrix3f normMat,
            VertexConsumer lines,
            float radius,
            int segments,
            float r,
            float g,
            float b,
            float a
    ) {
        float step = (float) (Math.PI * 2.0 / segments);
        float px = radius;
        float py = 0.0f;
        for (int i = 1; i <= segments; i++) {
            float angle = i * step;
            float nx = Mth.cos(angle) * radius;
            float ny = Mth.sin(angle) * radius;
            drawLine3D(posMat, normMat, lines, px, py, 0.0f, nx, ny, 0.0f, r, g, b, a);
            px = nx;
            py = ny;
        }
    }
}
