package com.neurolink.client.render;

import com.neurolink.NeuroLinkMod;
import com.neurolink.client.hud.ArDrawHelper;
import com.neurolink.logic.SpatialImprintAnimationMath;
import com.neurolink.logic.SpatialImprintAnimationMath.Phase;
import com.neurolink.logic.SpatialImprintRules;
import com.neurolink.logic.SpatialImprintRules.SelectionBox;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.World;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Renders the 3-stage Spatial Imprint VFX completely client-side:
 * 1) Outward cyber-grid conversion wave across exposed surrounding blocks,
 * 2) Dual-pass 3D holographic neural scan planes + target block highlights + particles + caster AR reticle cue,
 * 3) Inward grid retraction back to normal terrain without ever mutating client or server block data.
 */
public final class SpatialImprintVfxRenderer {
    private static final Identifier SCULK_GRID_TEXTURE = new Identifier(NeuroLinkMod.MOD_ID, "textures/block/sculk_grid_block.png");
    private static final Identifier SCULK_GRID_BORDER_TEXTURE = new Identifier(NeuroLinkMod.MOD_ID, "textures/block/sculk_grid_border.png");

    private static final double GRID_FACE_NUDGE = 0.0028;
    private static final double WAVE_GLOW_NUDGE = 0.0040;
    private static final double BOUNDARY_EPS = 0.002;
    private static final int MAX_WAVE_PARTICLES_PER_TICK = 4;
    private static final int MAX_SCAN_PARTICLES_PER_TICK = 8;

    private static final Map<UUID, ImprintVfxInstance> ACTIVE = new LinkedHashMap<>();

    private record GridFace(
            double x1, double y1, double z1,
            double x2, double y2, double z2,
            double x3, double y3, double z3,
            double x4, double y4, double z4,
            float u0, float v0, float u1, float v1,
            float nx, float ny, float nz,
            double cx, double cy, double cz,
            float distance
    ) {
    }

    private record TargetBlockEntry(
            int x, int y, int z,
            float normY,
            float normHoriz
    ) {
    }

    private static final class ImprintVfxInstance {
        final UUID casterUuid;
        final RegistryKey<World> dimension;
        final SelectionBox box;
        final long startMs;
        final List<GridFace> surroundingFaces;
        final List<TargetBlockEntry> targetBlocks;
        boolean scanCuePlayed = false;
        boolean lockCuePlayed = false;

        ImprintVfxInstance(
                UUID casterUuid,
                RegistryKey<World> dimension,
                SelectionBox box,
                long startMs,
                List<GridFace> surroundingFaces,
                List<TargetBlockEntry> targetBlocks
        ) {
            this.casterUuid = casterUuid;
            this.dimension = dimension;
            this.box = box;
            this.startMs = startMs;
            this.surroundingFaces = surroundingFaces;
            this.targetBlocks = targetBlocks;
        }
    }

    private SpatialImprintVfxRenderer() {
    }

    public static void reset() {
        ACTIVE.clear();
    }

    public static void trigger(MinecraftClient client, UUID casterUuid, BlockPos cornerA, BlockPos cornerB) {
        if (client == null || client.world == null || casterUuid == null || cornerA == null || cornerB == null) {
            return;
        }
        SelectionBox box = SelectionBox.fromCorners(cornerA, cornerB);
        List<GridFace> surroundingFaces = new ArrayList<>(2048);
        List<TargetBlockEntry> targetBlocks = new ArrayList<>(512);
        bakeRegionGeometry(client.world, box, surroundingFaces, targetBlocks);

        long now = System.currentTimeMillis();
        ACTIVE.put(casterUuid, new ImprintVfxInstance(
                casterUuid,
                client.world.getRegistryKey(),
                box,
                now,
                surroundingFaces,
                targetBlocks
        ));
    }

    public static void tick(MinecraftClient client) {
        if (client == null || client.world == null || ACTIVE.isEmpty()) {
            if (client == null || client.world == null) {
                ACTIVE.clear();
            }
            return;
        }

        RegistryKey<World> curDim = client.world.getRegistryKey();
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, ImprintVfxInstance>> it = ACTIVE.entrySet().iterator();
        while (it.hasNext()) {
            ImprintVfxInstance inst = it.next().getValue();
            long elapsed = now - inst.startMs;
            if (!inst.dimension.equals(curDim) || SpatialImprintAnimationMath.getPhase(elapsed) == Phase.FINISHED) {
                it.remove();
                continue;
            }
            tickAudioAndParticles(client, inst, elapsed);
        }
    }

    private static void tickAudioAndParticles(MinecraftClient client, ImprintVfxInstance inst, long elapsed) {
        ClientWorld world = client.world;
        if (world == null) {
            return;
        }
        Phase phase = SpatialImprintAnimationMath.getPhase(elapsed);
        double centerX = (inst.box.min().getX() + inst.box.max().getX() + 1) * 0.5;
        double centerY = (inst.box.min().getY() + inst.box.max().getY() + 1) * 0.5;
        double centerZ = (inst.box.min().getZ() + inst.box.max().getZ() + 1) * 0.5;

        if (phase == Phase.SCANNING && !inst.scanCuePlayed) {
            inst.scanCuePlayed = true;
            playLocalWorldSound(world, client, centerX, centerY, centerZ, SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE, 0.65f, 1.25f);
            playLocalWorldSound(world, client, centerX, centerY, centerZ, SoundEvents.BLOCK_BEACON_ACTIVATE, 0.32f, 1.45f);
        } else if (phase == Phase.RETRACTING && !inst.lockCuePlayed) {
            inst.lockCuePlayed = true;
            playLocalWorldSound(world, client, centerX, centerY, centerZ, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 0.60f, 1.75f);
            playLocalWorldSound(world, client, centerX, centerY, centerZ, SoundEvents.BLOCK_SCULK_SENSOR_CLICKING_STOP, 0.40f, 1.30f);
        }

        if ((phase == Phase.EXPANDING || phase == Phase.RETRACTING) && !inst.surroundingFaces.isEmpty()) {
            int spawned = 0;
            int totalFaces = inst.surroundingFaces.size();
            for (int attempt = 0; attempt < 24 && spawned < MAX_WAVE_PARTICLES_PER_TICK; attempt++) {
                GridFace face = inst.surroundingFaces.get(world.random.nextInt(totalFaces));
                if (SpatialImprintAnimationMath.computeWaveEdgeGlow(face.distance, elapsed) > 0.40f) {
                    world.addParticle(
                            ParticleTypes.SCULK_CHARGE_POP,
                            face.cx + face.nx * 0.08,
                            face.cy + face.ny * 0.08,
                            face.cz + face.nz * 0.08,
                            face.nx * 0.025,
                            Math.max(0.015, face.ny * 0.03),
                            face.nz * 0.025
                    );
                    spawned++;
                }
            }
        } else if (phase == Phase.SCANNING) {
            float planeY = SpatialImprintAnimationMath.computeScanPlaneYNormalized(elapsed);
            double scanY = inst.box.min().getY() + planeY * inst.box.height();
            double minX = inst.box.min().getX();
            double maxX = inst.box.max().getX() + 1.0;
            double minZ = inst.box.min().getZ();
            double maxZ = inst.box.max().getZ() + 1.0;

            for (int i = 0; i < MAX_SCAN_PARTICLES_PER_TICK; i++) {
                double px;
                double pz;
                if (i < 4) {
                    int edge = world.random.nextInt(4);
                    double lerp = world.random.nextDouble();
                    px = switch (edge) {
                        case 0, 1 -> MathHelper.lerp(lerp, minX, maxX);
                        case 2 -> minX;
                        default -> maxX;
                    };
                    pz = switch (edge) {
                        case 0 -> minZ;
                        case 1 -> maxZ;
                        default -> MathHelper.lerp(lerp, minZ, maxZ);
                    };
                } else {
                    px = MathHelper.lerp(world.random.nextDouble(), minX, maxX);
                    pz = MathHelper.lerp(world.random.nextDouble(), minZ, maxZ);
                }
                world.addParticle(
                        (i & 1) == 0 ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.GLOW,
                        px, scanY, pz,
                        0.0, 0.015, 0.0
                );
            }
        }
    }

    private static void playLocalWorldSound(
            ClientWorld world,
            MinecraftClient client,
            double x,
            double y,
            double z,
            net.minecraft.sound.SoundEvent sound,
            float volume,
            float pitch
    ) {
        if (client.player != null) {
            world.playSound(client.player, x, y, z, sound, SoundCategory.PLAYERS, volume, pitch);
        } else if (client.getSoundManager() != null) {
            client.getSoundManager().play(PositionedSoundInstance.master(sound, pitch, volume));
        }
    }

    public static void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || context.world() == null || ACTIVE.isEmpty()) {
            return;
        }
        MatrixStack matrices = context.matrixStack();
        VertexConsumerProvider consumers = context.consumers();
        if (matrices == null || consumers == null) {
            return;
        }

        RegistryKey<World> curDim = context.world().getRegistryKey();
        long now = System.currentTimeMillis();
        Vec3d cam = context.camera().getPos();

        for (ImprintVfxInstance inst : ACTIVE.values()) {
            long elapsed = now - inst.startMs;
            if (!inst.dimension.equals(curDim) || SpatialImprintAnimationMath.getPhase(elapsed) == Phase.FINISHED) {
                continue;
            }
            renderInstanceWorld(matrices, consumers, cam, inst, elapsed);
        }
    }

    private static void renderInstanceWorld(
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            Vec3d cam,
            ImprintVfxInstance inst,
            long elapsed
    ) {
        MatrixStack.Entry entry = matrices.peek();
        Matrix4f posMat = entry.getPositionMatrix();
        Matrix3f normMat = entry.getNormalMatrix();
        Phase phase = SpatialImprintAnimationMath.getPhase(elapsed);

        // Pass 1: Surrounding blocks gradually transform into Sculk Cyber Grid texture
        RenderLayer gridLayer = RenderLayer.getEntityTranslucent(SCULK_GRID_TEXTURE, false);
        VertexConsumer gridConsumer = consumers.getBuffer(gridLayer);
        boolean drewGrid = false;
        float scanWaveTint = phase == Phase.SCANNING
                ? 0.88f + 0.12f * MathHelper.sin(SpatialImprintAnimationMath.computePhaseProgress(elapsed) * MathHelper.TAU * 2.0f)
                : 1.0f;
        int gridRgb = MathHelper.clamp(Math.round(255 * scanWaveTint), 200, 255);

        for (GridFace face : inst.surroundingFaces) {
            if (!isFacingCamera(face, cam)) {
                continue;
            }
            float intensity = SpatialImprintAnimationMath.computeSurroundingGridIntensity(face.distance, elapsed);
            if (intensity <= 0.01f) {
                continue;
            }
            int alpha = MathHelper.clamp(Math.round(intensity * 238.0f), 0, 255);
            emitTexturedQuad(
                    gridConsumer, posMat, normMat, cam,
                    face.x1, face.y1, face.z1,
                    face.x2, face.y2, face.z2,
                    face.x3, face.y3, face.z3,
                    face.x4, face.y4, face.z4,
                    face.u0, face.v0, face.u1, face.v1,
                    face.nx, face.ny, face.nz,
                    gridRgb, 255, 255, alpha
            );
            drewGrid = true;
        }
        if (drewGrid && consumers instanceof VertexConsumerProvider.Immediate immediate) {
            immediate.draw(gridLayer);
        }

        // Pass 2: Leading/receding cyber energy frontier + textured laser scan sheet inside box
        RenderLayer borderLayer = RenderLayer.getEntityTranslucentEmissive(SCULK_GRID_BORDER_TEXTURE, false);
        VertexConsumer borderConsumer = consumers.getBuffer(borderLayer);
        boolean drewBorder = false;
        double deltaNudge = WAVE_GLOW_NUDGE - GRID_FACE_NUDGE;

        for (GridFace face : inst.surroundingFaces) {
            if (!isFacingCamera(face, cam)) {
                continue;
            }
            float glow = SpatialImprintAnimationMath.computeWaveEdgeGlow(face.distance, elapsed);
            if (glow <= 0.04f) {
                continue;
            }
            double ox = face.nx * deltaNudge;
            double oy = face.ny * deltaNudge;
            double oz = face.nz * deltaNudge;
            int r = phase == Phase.RETRACTING ? 185 : 70;
            int g = phase == Phase.RETRACTING ? 135 : 245;
            int b = 255;
            int alpha = MathHelper.clamp(Math.round(glow * 210.0f), 0, 255);
            emitTexturedQuad(
                    borderConsumer, posMat, normMat, cam,
                    face.x1 + ox, face.y1 + oy, face.z1 + oz,
                    face.x2 + ox, face.y2 + oy, face.z2 + oz,
                    face.x3 + ox, face.y3 + oy, face.z3 + oz,
                    face.x4 + ox, face.y4 + oy, face.z4 + oz,
                    face.u0, face.v0, face.u1, face.v1,
                    face.nx, face.ny, face.nz,
                    r, g, b, alpha
            );
            drewBorder = true;
        }

        if (phase == Phase.SCANNING) {
            float beamAlpha = SpatialImprintAnimationMath.computeScanBeamAlpha(elapsed);
            if (beamAlpha > 0.02f) {
                emitHolographicScanTexturePlane(borderConsumer, posMat, normMat, cam, inst.box, elapsed, beamAlpha);
                drewBorder = true;
            }
        }
        if (drewBorder && consumers instanceof VertexConsumerProvider.Immediate immediate) {
            immediate.draw(borderLayer);
        }

        // Pass 3: Volumetric laser slab, cross-sweep wall, selection frame, and non-air target block pulses
        if (phase == Phase.SCANNING) {
            renderScanGeometryPass(matrices, consumers, cam, inst, elapsed);
        }
    }

    private static void emitHolographicScanTexturePlane(
            VertexConsumer consumer,
            Matrix4f posMat,
            Matrix3f normMat,
            Vec3d cam,
            SelectionBox box,
            long elapsed,
            float beamAlpha
    ) {
        float scanNormY = SpatialImprintAnimationMath.computeScanPlaneYNormalized(elapsed);
        float scanP = SpatialImprintAnimationMath.computePhaseProgress(elapsed);
        double minX = box.min().getX() - 0.04;
        double maxX = box.max().getX() + 1.04;
        double minZ = box.min().getZ() - 0.04;
        double maxZ = box.max().getZ() + 1.04;
        double y = box.min().getY() + scanNormY * box.height();

        float uScroll = (scanP * 1.5f) % 1.0f;
        float uEnd = uScroll + Math.max(1.0f, box.width() * 0.5f);
        float vEnd = Math.max(1.0f, box.depth() * 0.5f);
        int alpha = MathHelper.clamp(Math.round(beamAlpha * 165.0f), 0, 255);
        int r = scanP > 0.65f ? 195 : 64;
        int g = scanP > 0.65f ? 150 : 245;

        // Top-facing and bottom-facing quads so the laser matrix sheet is crisp from any camera height
        emitTexturedQuad(
                consumer, posMat, normMat, cam,
                minX, y, minZ,
                minX, y, maxZ,
                maxX, y, maxZ,
                maxX, y, minZ,
                uScroll, 0.0f, uEnd, vEnd,
                0.0f, 1.0f, 0.0f,
                r, g, 255, alpha
        );
        emitTexturedQuad(
                consumer, posMat, normMat, cam,
                minX, y, maxZ,
                minX, y, minZ,
                maxX, y, minZ,
                maxX, y, maxZ,
                uScroll, vEnd, uEnd, 0.0f,
                0.0f, -1.0f, 0.0f,
                r, g, 255, alpha
        );
    }

    private static void renderScanGeometryPass(
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            Vec3d cam,
            ImprintVfxInstance inst,
            long elapsed
    ) {
        SelectionBox box = inst.box;
        float beamAlpha = SpatialImprintAnimationMath.computeScanBeamAlpha(elapsed);
        if (beamAlpha <= 0.01f) {
            return;
        }
        float scanP = SpatialImprintAnimationMath.computePhaseProgress(elapsed);
        float planeNormY = SpatialImprintAnimationMath.computeScanPlaneYNormalized(elapsed);
        float crossNorm = SpatialImprintAnimationMath.computeCrossSweepNormalized(elapsed);

        double boxMinX = box.min().getX() - cam.x;
        double boxMinY = box.min().getY() - cam.y;
        double boxMinZ = box.min().getZ() - cam.z;
        double boxMaxX = box.max().getX() + 1.0 - cam.x;
        double boxMaxY = box.max().getY() + 1.0 - cam.y;
        double boxMaxZ = box.max().getZ() + 1.0 - cam.z;

        double scanY = boxMinY + planeNormY * box.height();
        boolean lockPass = scanP > 0.65f;
        float br = lockPass ? 0.77f : 0.17f;
        float bg = lockPass ? 0.58f : 0.96f;
        float bb = lockPass ? 0.96f : 0.90f;

        VertexConsumer fillConsumer = consumers.getBuffer(RenderLayer.getDebugFilledBox());

        // 1) Volumetric laser scan slab + trailing glow curtain
        WorldRenderer.renderFilledBox(
                matrices, fillConsumer,
                boxMinX - 0.05, scanY - 0.035, boxMinZ - 0.05,
                boxMaxX + 0.05, scanY + 0.035, boxMaxZ + 0.05,
                br, bg, bb, 0.24f * beamAlpha
        );
        double trailMinY = lockPass ? scanY : Math.max(boxMinY, scanY - 0.42);
        double trailMaxY = lockPass ? Math.min(boxMaxY, scanY + 0.42) : scanY;
        if (trailMaxY - trailMinY > 0.02) {
            WorldRenderer.renderFilledBox(
                    matrices, fillConsumer,
                    boxMinX, trailMinY, boxMinZ,
                    boxMaxX, trailMaxY, boxMaxZ,
                    br, bg, bb, 0.08f * beamAlpha
            );
        }

        // 2) Secondary horizontal cross-sweep scanner wall (ensures flat 1-high imprints still sweep cleanly)
        boolean sweepAlongX = box.width() >= box.depth();
        double crossCoord = sweepAlongX
                ? boxMinX + crossNorm * box.width()
                : boxMinZ + crossNorm * box.depth();
        if (sweepAlongX) {
            WorldRenderer.renderFilledBox(
                    matrices, fillConsumer,
                    crossCoord - 0.025, boxMinY - 0.02, boxMinZ - 0.02,
                    crossCoord + 0.025, boxMaxY + 0.02, boxMaxZ + 0.02,
                    0.75f, 0.58f, 0.98f, 0.13f * beamAlpha
            );
        } else {
            WorldRenderer.renderFilledBox(
                    matrices, fillConsumer,
                    boxMinX - 0.02, boxMinY - 0.02, crossCoord - 0.025,
                    boxMaxX + 0.02, boxMaxY + 0.02, crossCoord + 0.025,
                    0.75f, 0.58f, 0.98f, 0.13f * beamAlpha
            );
        }

        // 3) Target non-air block highlight pulses inside the imprint region
        for (TargetBlockEntry block : inst.targetBlocks) {
            float pulse = SpatialImprintAnimationMath.computeTargetBlockPulse(block.normY, block.normHoriz, elapsed);
            if (pulse <= 0.08f) {
                continue;
            }
            double bx0 = block.x - cam.x - 0.003;
            double by0 = block.y - cam.y - 0.003;
            double bz0 = block.z - cam.z - 0.003;
            WorldRenderer.renderFilledBox(
                    matrices, fillConsumer,
                    bx0, by0, bz0, bx0 + 1.006, by0 + 1.006, bz0 + 1.006,
                    br, bg, bb, 0.17f * pulse
            );
        }

        // 4) Crisp wireframe frames for the selection box, scan rings, cross scanner, and target block outlines
        VertexConsumer lineConsumer = consumers.getBuffer(RenderLayer.getLines());
        WorldRenderer.drawBox(
                matrices, lineConsumer,
                boxMinX - 0.006, boxMinY - 0.006, boxMinZ - 0.006,
                boxMaxX + 0.006, boxMaxY + 0.006, boxMaxZ + 0.006,
                br, bg, bb, 0.72f * beamAlpha
        );
        WorldRenderer.drawBox(
                matrices, lineConsumer,
                boxMinX - 0.06, scanY - 0.02, boxMinZ - 0.06,
                boxMaxX + 0.06, scanY + 0.02, boxMaxZ + 0.06,
                0.45f, 1.0f, 0.96f, 0.95f * beamAlpha
        );
        if (sweepAlongX) {
            WorldRenderer.drawBox(
                    matrices, lineConsumer,
                    crossCoord - 0.01, boxMinY - 0.02, boxMinZ - 0.02,
                    crossCoord + 0.01, boxMaxY + 0.02, boxMaxZ + 0.02,
                    0.80f, 0.62f, 1.0f, 0.72f * beamAlpha
            );
        } else {
            WorldRenderer.drawBox(
                    matrices, lineConsumer,
                    boxMinX - 0.02, boxMinY - 0.02, crossCoord - 0.01,
                    boxMaxX + 0.02, boxMaxY + 0.02, crossCoord + 0.01,
                    0.80f, 0.62f, 1.0f, 0.72f * beamAlpha
            );
        }

        for (TargetBlockEntry block : inst.targetBlocks) {
            float pulse = SpatialImprintAnimationMath.computeTargetBlockPulse(block.normY, block.normHoriz, elapsed);
            if (pulse <= 0.12f) {
                continue;
            }
            double bx0 = block.x - cam.x - 0.004;
            double by0 = block.y - cam.y - 0.004;
            double bz0 = block.z - cam.z - 0.004;
            WorldRenderer.drawBox(
                    matrices, lineConsumer,
                    bx0, by0, bz0, bx0 + 1.008, by0 + 1.008, bz0 + 1.008,
                    0.50f, 1.0f, 0.96f, 0.72f * pulse
            );
        }
    }

    /**
     * Lightweight AR visor scan prompt shown only on the caster's HUD while the Spatial Imprint animation plays.
     */
    public static void renderCasterHud(
            DrawContext context,
            MinecraftClient client,
            TextRenderer tr,
            int width,
            int height
    ) {
        if (client == null || client.player == null || client.world == null || client.options.debugEnabled) {
            return;
        }
        ImprintVfxInstance casterInst = ACTIVE.get(client.player.getUuid());
        if (casterInst == null || !casterInst.dimension.equals(client.world.getRegistryKey())) {
            return;
        }

        long elapsed = System.currentTimeMillis() - casterInst.startMs;
        Phase phase = SpatialImprintAnimationMath.getPhase(elapsed);
        float env = SpatialImprintAnimationMath.computeHudSweepEnvelope(elapsed);
        if (phase == Phase.FINISHED || env <= 0.01f) {
            return;
        }

        float opacity = env * ArDrawHelper.getHudOpacity();
        int cx = width / 2;
        int cy = height / 2;

        // Subtle sweeping visor telemetry hairline
        if (phase == Phase.SCANNING) {
            float scanP = SpatialImprintAnimationMath.computePhaseProgress(elapsed);
            float lineRatio = scanP <= 0.65f ? (scanP / 0.65f) : (1.0f - (scanP - 0.65f) / 0.35f);
            int scanScreenY = Math.round(MathHelper.lerp(lineRatio, height * 0.18f, height * 0.82f));
            int beamColor = ArDrawHelper.withAlpha(scanP > 0.65f ? ArDrawHelper.COLOR_AMETHYST_BRIGHT : ArDrawHelper.COLOR_CYAN, opacity * 0.24f);
            context.fill(0, scanScreenY, width, scanScreenY + 1, beamColor);
        }

        // Reticle scan micro-brackets at radius 18px around crosshair
        int bracketRadius = 18;
        int bracketColor = ArDrawHelper.withAlpha(
                phase == Phase.RETRACTING ? ArDrawHelper.COLOR_GREEN_OK : ArDrawHelper.COLOR_CYAN,
                opacity * 0.85f
        );
        drawReticleCornerBrackets(context, cx, cy, bracketRadius, 5, bracketColor);

        // Compact status badge centered cleanly above crosshair so lower-right action cards never collide
        Text label = switch (phase) {
            case EXPANDING -> Text.translatable(
                    "hud.neurolink.imprint_grid_sync",
                    Math.round(SpatialImprintAnimationMath.computePhaseProgress(elapsed) * 100.0f)
            );
            case SCANNING -> Text.translatable(
                    "hud.neurolink.imprint_scanning",
                    casterInst.box.width(),
                    casterInst.box.height(),
                    casterInst.box.depth(),
                    Math.round(SpatialImprintAnimationMath.computePhaseProgress(elapsed) * 100.0f)
            );
            case RETRACTING -> Text.translatable("hud.neurolink.imprint_locked");
            case FINISHED -> Text.empty();
        };

        int textWidth = tr.getWidth(label);
        int panelW = Math.max(96, textWidth + 14);
        int panelH = phase == Phase.SCANNING ? 18 : 13;
        int panelX = cx - panelW / 2;
        int panelY = cy - 42;
        int fillCol = ArDrawHelper.withAlpha(ArDrawHelper.COLOR_BG_DEEP, opacity * 0.88f);
        int borderCol = ArDrawHelper.withAlpha(
                phase == Phase.RETRACTING
                        ? ArDrawHelper.COLOR_GREEN_OK
                        : (phase == Phase.SCANNING ? ArDrawHelper.COLOR_AMETHYST_BRIGHT : ArDrawHelper.COLOR_CYAN),
                opacity * 0.90f
        );
        ArDrawHelper.drawChamferedPanel(context, panelX, panelY, panelW, panelH, 3.0f, 3.0f, 3.0f, 3.0f, fillCol, borderCol);

        int textColor = ArDrawHelper.withAlpha(
                phase == Phase.RETRACTING ? ArDrawHelper.COLOR_GREEN_OK : ArDrawHelper.COLOR_TEXT_MAIN,
                opacity
        );
        context.drawText(tr, label, cx - textWidth / 2, panelY + 3, textColor, false);

        if (phase == Phase.SCANNING) {
            float p = SpatialImprintAnimationMath.computePhaseProgress(elapsed);
            int barW = panelW - 12;
            int barX = cx - barW / 2;
            int barY = panelY + 13;
            context.fill(barX, barY, barX + barW, barY + 2, ArDrawHelper.withAlpha(ArDrawHelper.COLOR_SEG_EMPTY, opacity));
            int filled = Math.max(1, Math.round(barW * p));
            int barFill = ArDrawHelper.withAlpha(
                    p > 0.65f ? ArDrawHelper.COLOR_AMETHYST_BRIGHT : ArDrawHelper.COLOR_CYAN,
                    opacity
            );
            context.fill(barX, barY, barX + filled, barY + 2, barFill);
        }
    }

    private static void drawReticleCornerBrackets(DrawContext context, int cx, int cy, int r, int arm, int color) {
        // Top-left
        context.fill(cx - r, cy - r, cx - r + arm, cy - r + 1, color);
        context.fill(cx - r, cy - r, cx - r + 1, cy - r + arm, color);
        // Top-right
        context.fill(cx + r - arm + 1, cy - r, cx + r + 1, cy - r + 1, color);
        context.fill(cx + r, cy - r, cx + r + 1, cy - r + arm, color);
        // Bottom-left
        context.fill(cx - r, cy + r, cx - r + arm, cy + r + 1, color);
        context.fill(cx - r, cy + r - arm + 1, cx - r + 1, cy + r + 1, color);
        // Bottom-right
        context.fill(cx + r - arm + 1, cy + r, cx + r + 1, cy + r + 1, color);
        context.fill(cx + r, cy + r - arm + 1, cx + r + 1, cy + r + 1, color);
    }

    private static boolean isFacingCamera(GridFace face, Vec3d cam) {
        double dx = face.cx - cam.x;
        double dy = face.cy - cam.y;
        double dz = face.cz - cam.z;
        return (dx * face.nx + dy * face.ny + dz * face.nz) < 0.08;
    }

    private static void emitTexturedQuad(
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

    private static void bakeRegionGeometry(
            ClientWorld world,
            SelectionBox box,
            List<GridFace> surroundingFaces,
            List<TargetBlockEntry> targetBlocks
    ) {
        int radius = (int) Math.ceil(SpatialImprintAnimationMath.SURROUNDING_GRID_RADIUS);
        int boxMinX = box.min().getX();
        int boxMinY = box.min().getY();
        int boxMinZ = box.min().getZ();
        int boxMaxX = box.max().getX();
        int boxMaxY = box.max().getY();
        int boxMaxZ = box.max().getZ();

        int minX = boxMinX - radius;
        int minY = Math.max(world.getBottomY(), boxMinY - radius);
        int minZ = boxMinZ - radius;
        int maxX = boxMaxX + radius;
        int maxY = Math.min(world.getTopY() - 1, boxMaxY + radius);
        int maxZ = boxMaxZ + radius;

        int boxWidth = box.width();
        int boxHeight = box.height();
        int boxDepth = box.depth();
        boolean horizIsX = boxWidth >= boxDepth;

        BlockPos.Mutable pos = new BlockPos.Mutable();
        BlockPos.Mutable npos = new BlockPos.Mutable();

        for (int y = minY; y <= maxY; y++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int x = minX; x <= maxX; x++) {
                    float dist = SpatialImprintAnimationMath.distanceOutsideSelectionBox(
                            x, y, z, boxMinX, boxMinY, boxMinZ, boxMaxX, boxMaxY, boxMaxZ
                    );
                    if (dist > SpatialImprintAnimationMath.SURROUNDING_GRID_RADIUS) {
                        continue;
                    }
                    if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                        continue;
                    }
                    pos.set(x, y, z);
                    BlockState state = world.getBlockState(pos);
                    if (state.isAir()) {
                        continue;
                    }

                    if (dist == 0.0f) {
                        if (SpatialImprintRules.isExcludedBlockId(Registries.BLOCK.getId(state.getBlock()))) {
                            continue;
                        }
                        if (!hasAnyExposedNeighbor(world, pos, npos)) {
                            continue;
                        }
                        float normY = boxHeight <= 1 ? 0.5f : (float) (y - boxMinY) / (float) (boxHeight - 1);
                        float normHoriz;
                        if (horizIsX) {
                            normHoriz = boxWidth <= 1 ? 0.5f : (float) (x - boxMinX) / (float) (boxWidth - 1);
                        } else {
                            normHoriz = boxDepth <= 1 ? 0.5f : (float) (z - boxMinZ) / (float) (boxDepth - 1);
                        }
                        targetBlocks.add(new TargetBlockEntry(x, y, z, normY, normHoriz));
                        continue;
                    }

                    // Surrounding region block: skip fluids and flat/cross non-solid decorations
                    if (!state.getFluidState().isEmpty()) {
                        continue;
                    }
                    VoxelShape collision = state.getCollisionShape(world, pos);
                    boolean fullCube = Block.isShapeFullCube(state.getOutlineShape(world, pos));
                    if (collision.isEmpty() && !state.isOpaqueFullCube(world, pos)) {
                        continue;
                    }
                    VoxelShape outline = state.getOutlineShape(world, pos);
                    if (outline.isEmpty()) {
                        continue;
                    }
                    Box bb = outline.getBoundingBox();
                    if ((bb.maxX - bb.minX) < 0.05 || (bb.maxY - bb.minY) < 0.05 || (bb.maxZ - bb.minZ) < 0.05) {
                        continue;
                    }

                    for (Direction dir : Direction.values()) {
                        if (touchesFaceBoundary(bb, dir, fullCube)) {
                            npos.set(x + dir.getOffsetX(), y + dir.getOffsetY(), z + dir.getOffsetZ());
                            if (world.isChunkLoaded(npos.getX() >> 4, npos.getZ() >> 4)
                                    && world.getBlockState(npos).isOpaqueFullCube(world, npos)) {
                                continue;
                            }
                        }
                        surroundingFaces.add(createGridFace(x, y, z, bb, dir, dist));
                    }
                }
            }
        }
    }

    private static boolean hasAnyExposedNeighbor(ClientWorld world, BlockPos pos, BlockPos.Mutable npos) {
        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();
        for (Direction dir : Direction.values()) {
            npos.set(x + dir.getOffsetX(), y + dir.getOffsetY(), z + dir.getOffsetZ());
            if (!world.isChunkLoaded(npos.getX() >> 4, npos.getZ() >> 4)
                    || !world.getBlockState(npos).isOpaqueFullCube(world, npos)) {
                return true;
            }
        }
        return false;
    }

    private static boolean touchesFaceBoundary(Box bb, Direction dir, boolean fullCube) {
        if (fullCube) {
            return true;
        }
        return switch (dir) {
            case DOWN -> bb.minY <= BOUNDARY_EPS;
            case UP -> bb.maxY >= 1.0 - BOUNDARY_EPS;
            case NORTH -> bb.minZ <= BOUNDARY_EPS;
            case SOUTH -> bb.maxZ >= 1.0 - BOUNDARY_EPS;
            case WEST -> bb.minX <= BOUNDARY_EPS;
            case EAST -> bb.maxX >= 1.0 - BOUNDARY_EPS;
        };
    }

    private static GridFace createGridFace(int bx, int by, int bz, Box bb, Direction dir, float dist) {
        double x0 = bx + bb.minX;
        double y0 = by + bb.minY;
        double z0 = bz + bb.minZ;
        double x1 = bx + bb.maxX;
        double y1 = by + bb.maxY;
        double z1 = bz + bb.maxZ;

        return switch (dir) {
            case UP -> {
                double y = y1 + GRID_FACE_NUDGE;
                yield new GridFace(
                        x0, y, z0, x0, y, z1, x1, y, z1, x1, y, z0,
                        (float) bb.minX, (float) bb.minZ, (float) bb.maxX, (float) bb.maxZ,
                        0.0f, 1.0f, 0.0f,
                        (x0 + x1) * 0.5, y, (z0 + z1) * 0.5, dist
                );
            }
            case DOWN -> {
                double y = y0 - GRID_FACE_NUDGE;
                yield new GridFace(
                        x0, y, z1, x0, y, z0, x1, y, z0, x1, y, z1,
                        (float) bb.minX, (float) bb.minZ, (float) bb.maxX, (float) bb.maxZ,
                        0.0f, -1.0f, 0.0f,
                        (x0 + x1) * 0.5, y, (z0 + z1) * 0.5, dist
                );
            }
            case NORTH -> {
                double z = z0 - GRID_FACE_NUDGE;
                yield new GridFace(
                        x1, y1, z, x1, y0, z, x0, y0, z, x0, y1, z,
                        (float) (1.0 - bb.maxX), (float) (1.0 - bb.maxY), (float) (1.0 - bb.minX), (float) (1.0 - bb.minY),
                        0.0f, 0.0f, -1.0f,
                        (x0 + x1) * 0.5, (y0 + y1) * 0.5, z, dist
                );
            }
            case SOUTH -> {
                double z = z1 + GRID_FACE_NUDGE;
                yield new GridFace(
                        x0, y1, z, x0, y0, z, x1, y0, z, x1, y1, z,
                        (float) bb.minX, (float) (1.0 - bb.maxY), (float) bb.maxX, (float) (1.0 - bb.minY),
                        0.0f, 0.0f, 1.0f,
                        (x0 + x1) * 0.5, (y0 + y1) * 0.5, z, dist
                );
            }
            case WEST -> {
                double x = x0 - GRID_FACE_NUDGE;
                yield new GridFace(
                        x, y1, z0, x, y0, z0, x, y0, z1, x, y1, z1,
                        (float) bb.minZ, (float) (1.0 - bb.maxY), (float) bb.maxZ, (float) (1.0 - bb.minY),
                        -1.0f, 0.0f, 0.0f,
                        x, (y0 + y1) * 0.5, (z0 + z1) * 0.5, dist
                );
            }
            case EAST -> {
                double x = x1 + GRID_FACE_NUDGE;
                yield new GridFace(
                        x, y1, z1, x, y0, z1, x, y0, z0, x, y1, z0,
                        (float) (1.0 - bb.maxZ), (float) (1.0 - bb.maxY), (float) (1.0 - bb.minZ), (float) (1.0 - bb.minY),
                        1.0f, 0.0f, 0.0f,
                        x, (y0 + y1) * 0.5, (z0 + z1) * 0.5, dist
                );
            }
        };
    }
}
