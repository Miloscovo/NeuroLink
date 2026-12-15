package com.neurolink.client.render;

import com.neurolink.NeuroLinkMod;
import com.neurolink.client.hud.ArDrawHelper;
import com.neurolink.logic.SpatialImprintAnimationMath;
import com.neurolink.logic.SpatialImprintAnimationMath.Phase;
import com.neurolink.logic.SpatialImprintRules;
import com.neurolink.logic.SpatialImprintRules.SelectionBox;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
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
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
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
 * Renders the Spatial Imprint confirmation animation completely client-side:
 * immediate dual-pass 3D holographic laser scan across the imprint box, target block highlight pulses
 * + particles, brief lock-in emerald fadeout, and caster AR reticle cue—without modifying surrounding blocks.
 */
public final class SpatialImprintVfxRenderer {
    private static final Identifier SCULK_GRID_BORDER_TEXTURE = new Identifier(NeuroLinkMod.MOD_ID, "textures/block/sculk_grid_border.png");

    private static final int MAX_SCAN_PARTICLES_PER_TICK = 8;

    private static final Map<UUID, ImprintVfxInstance> ACTIVE = new LinkedHashMap<>();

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
        final List<TargetBlockEntry> targetBlocks;
        boolean lockCuePlayed = false;

        ImprintVfxInstance(
                UUID casterUuid,
                RegistryKey<World> dimension,
                SelectionBox box,
                long startMs,
                List<TargetBlockEntry> targetBlocks
        ) {
            this.casterUuid = casterUuid;
            this.dimension = dimension;
            this.box = box;
            this.startMs = startMs;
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
        List<TargetBlockEntry> targetBlocks = new ArrayList<>(512);
        bakeTargetBlocks(client.world, box, targetBlocks);

        long now = System.currentTimeMillis();
        ACTIVE.put(casterUuid, new ImprintVfxInstance(
                casterUuid,
                client.world.getRegistryKey(),
                box,
                now,
                targetBlocks
        ));

        double centerX = (box.min().getX() + box.max().getX() + 1) * 0.5;
        double centerY = (box.min().getY() + box.max().getY() + 1) * 0.5;
        double centerZ = (box.min().getZ() + box.max().getZ() + 1) * 0.5;
        playLocalWorldSound(client.world, client, centerX, centerY, centerZ, SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE, 0.65f, 1.25f);
        playLocalWorldSound(client.world, client, centerX, centerY, centerZ, SoundEvents.BLOCK_BEACON_ACTIVATE, 0.32f, 1.45f);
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
        if (phase == Phase.LOCK_FADE && !inst.lockCuePlayed) {
            inst.lockCuePlayed = true;
            double centerX = (inst.box.min().getX() + inst.box.max().getX() + 1) * 0.5;
            double centerY = (inst.box.min().getY() + inst.box.max().getY() + 1) * 0.5;
            double centerZ = (inst.box.min().getZ() + inst.box.max().getZ() + 1) * 0.5;
            playLocalWorldSound(world, client, centerX, centerY, centerZ, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 0.60f, 1.75f);
            playLocalWorldSound(world, client, centerX, centerY, centerZ, SoundEvents.BLOCK_SCULK_SENSOR_CLICKING_STOP, 0.40f, 1.30f);
            return;
        }

        if (phase == Phase.SCANNING) {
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
            SoundEvent sound,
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
        Phase phase = SpatialImprintAnimationMath.getPhase(elapsed);
        if (phase == Phase.SCANNING) {
            MatrixStack.Entry entry = matrices.peek();
            Matrix4f posMat = entry.getPositionMatrix();
            Matrix3f normMat = entry.getNormalMatrix();

            float beamAlpha = SpatialImprintAnimationMath.computeScanBeamAlpha(elapsed);
            if (beamAlpha > 0.02f) {
                RenderLayer borderLayer = RenderLayer.getEntityTranslucentEmissive(SCULK_GRID_BORDER_TEXTURE, false);
                VertexConsumer borderConsumer = consumers.getBuffer(borderLayer);
                emitHolographicScanTexturePlane(borderConsumer, posMat, normMat, cam, inst.box, elapsed, beamAlpha);
                if (consumers instanceof VertexConsumerProvider.Immediate immediate) {
                    immediate.draw(borderLayer);
                }
            }
            renderScanGeometryPass(matrices, consumers, cam, inst, elapsed);
        } else if (phase == Phase.LOCK_FADE) {
            renderLockFadePass(matrices, consumers, cam, inst, elapsed);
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
        int alpha = MathHelper.clamp(Math.round(beamAlpha * 192.0f), 0, 255);
        int r = scanP > 0.65f ? 195 : 64;
        int g = scanP > 0.65f ? 150 : 245;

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
                boxMinX - 0.06, scanY - 0.04, boxMinZ - 0.06,
                boxMaxX + 0.06, scanY + 0.04, boxMaxZ + 0.06,
                br, bg, bb, 0.28f * beamAlpha
        );
        double trailMinY = lockPass ? scanY : Math.max(boxMinY, scanY - 0.45);
        double trailMaxY = lockPass ? Math.min(boxMaxY, scanY + 0.45) : scanY;
        if (trailMaxY - trailMinY > 0.02) {
            WorldRenderer.renderFilledBox(
                    matrices, fillConsumer,
                    boxMinX, trailMinY, boxMinZ,
                    boxMaxX, trailMaxY, boxMaxZ,
                    br, bg, bb, 0.10f * beamAlpha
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
                    crossCoord - 0.03, boxMinY - 0.02, boxMinZ - 0.02,
                    crossCoord + 0.03, boxMaxY + 0.02, boxMaxZ + 0.02,
                    0.75f, 0.58f, 0.98f, 0.16f * beamAlpha
            );
        } else {
            WorldRenderer.renderFilledBox(
                    matrices, fillConsumer,
                    boxMinX - 0.02, boxMinY - 0.02, crossCoord - 0.03,
                    boxMaxX + 0.02, boxMaxY + 0.02, crossCoord + 0.03,
                    0.75f, 0.58f, 0.98f, 0.16f * beamAlpha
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
                    br, bg, bb, 0.20f * pulse
            );
        }

        // 4) Dual-layered selection contrast frame, scan rings, cross scanner, and target block outlines
        VertexConsumer lineConsumer = consumers.getBuffer(RenderLayer.getLines());
        WorldRenderer.drawBox(
                matrices, lineConsumer,
                boxMinX - 0.006, boxMinY - 0.006, boxMinZ - 0.006,
                boxMaxX + 0.006, boxMaxY + 0.006, boxMaxZ + 0.006,
                br, bg, bb, 0.85f * beamAlpha
        );
        WorldRenderer.drawBox(
                matrices, lineConsumer,
                boxMinX - 0.024, boxMinY - 0.024, boxMinZ - 0.024,
                boxMaxX + 0.024, boxMaxY + 0.024, boxMaxZ + 0.024,
                0.08f, 0.28f, 0.34f, 0.45f * beamAlpha
        );
        WorldRenderer.drawBox(
                matrices, lineConsumer,
                boxMinX - 0.07, scanY - 0.02, boxMinZ - 0.07,
                boxMaxX + 0.07, scanY + 0.02, boxMaxZ + 0.07,
                0.45f, 1.0f, 0.96f, 1.0f * beamAlpha
        );
        if (sweepAlongX) {
            WorldRenderer.drawBox(
                    matrices, lineConsumer,
                    crossCoord - 0.01, boxMinY - 0.02, boxMinZ - 0.02,
                    crossCoord + 0.01, boxMaxY + 0.02, boxMaxZ + 0.02,
                    0.80f, 0.62f, 1.0f, 0.80f * beamAlpha
            );
        } else {
            WorldRenderer.drawBox(
                    matrices, lineConsumer,
                    boxMinX - 0.02, boxMinY - 0.02, crossCoord - 0.01,
                    boxMaxX + 0.02, boxMaxY + 0.02, crossCoord + 0.01,
                    0.80f, 0.62f, 1.0f, 0.80f * beamAlpha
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
                    0.50f, 1.0f, 0.96f, 0.80f * pulse
            );
        }
    }

    private static void renderLockFadePass(
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            Vec3d cam,
            ImprintVfxInstance inst,
            long elapsed
    ) {
        float lockAlpha = SpatialImprintAnimationMath.computeLockHoldAlpha(elapsed);
        if (lockAlpha <= 0.01f) {
            return;
        }
        SelectionBox box = inst.box;
        double boxMinX = box.min().getX() - cam.x;
        double boxMinY = box.min().getY() - cam.y;
        double boxMinZ = box.min().getZ() - cam.z;
        double boxMaxX = box.max().getX() + 1.0 - cam.x;
        double boxMaxY = box.max().getY() + 1.0 - cam.y;
        double boxMaxZ = box.max().getZ() + 1.0 - cam.z;

        // Crisp emerald-cyan lock-in shimmer across the captured region
        float lr = 0.37f;
        float lg = 0.91f;
        float lb = 0.62f;

        VertexConsumer fillConsumer = consumers.getBuffer(RenderLayer.getDebugFilledBox());
        WorldRenderer.renderFilledBox(
                matrices, fillConsumer,
                boxMinX - 0.005, boxMinY - 0.005, boxMinZ - 0.005,
                boxMaxX + 0.005, boxMaxY + 0.005, boxMaxZ + 0.005,
                lr, lg, lb, 0.08f * lockAlpha
        );

        VertexConsumer lineConsumer = consumers.getBuffer(RenderLayer.getLines());
        WorldRenderer.drawBox(
                matrices, lineConsumer,
                boxMinX - 0.008, boxMinY - 0.008, boxMinZ - 0.008,
                boxMaxX + 0.008, boxMaxY + 0.008, boxMaxZ + 0.008,
                lr, lg, lb, 0.88f * lockAlpha
        );

        for (TargetBlockEntry block : inst.targetBlocks) {
            float pulse = SpatialImprintAnimationMath.computeTargetBlockPulse(block.normY, block.normHoriz, elapsed);
            if (pulse <= 0.05f) {
                continue;
            }
            double bx0 = block.x - cam.x - 0.004;
            double by0 = block.y - cam.y - 0.004;
            double bz0 = block.z - cam.z - 0.004;
            WorldRenderer.drawBox(
                    matrices, lineConsumer,
                    bx0, by0, bz0, bx0 + 1.008, by0 + 1.008, bz0 + 1.008,
                    lr, lg, lb, 0.42f * pulse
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

        // Subtle sweeping visor telemetry hairline during active scan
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
                phase == Phase.LOCK_FADE ? ArDrawHelper.COLOR_GREEN_OK : ArDrawHelper.COLOR_CYAN,
                opacity * 0.85f
        );
        drawReticleCornerBrackets(context, cx, cy, bracketRadius, 5, bracketColor);

        // Compact status badge centered cleanly above crosshair so lower-right action cards never collide
        Text label = switch (phase) {
            case SCANNING -> Text.translatable(
                    "hud.neurolink.imprint_scanning",
                    casterInst.box.width(),
                    casterInst.box.height(),
                    casterInst.box.depth(),
                    Math.round(SpatialImprintAnimationMath.computePhaseProgress(elapsed) * 100.0f)
            );
            case LOCK_FADE -> Text.translatable("hud.neurolink.imprint_locked");
            case FINISHED -> Text.empty();
        };

        int textWidth = tr.getWidth(label);
        int panelW = Math.max(96, textWidth + 14);
        int panelH = phase == Phase.SCANNING ? 18 : 13;
        int panelX = cx - panelW / 2;
        int panelY = cy - 42;
        int fillCol = ArDrawHelper.withAlpha(ArDrawHelper.COLOR_BG_DEEP, opacity * 0.88f);
        int borderCol = ArDrawHelper.withAlpha(
                phase == Phase.LOCK_FADE ? ArDrawHelper.COLOR_GREEN_OK : ArDrawHelper.COLOR_AMETHYST_BRIGHT,
                opacity * 0.90f
        );
        ArDrawHelper.drawChamferedPanel(context, panelX, panelY, panelW, panelH, 3.0f, 3.0f, 3.0f, 3.0f, fillCol, borderCol);

        int textColor = ArDrawHelper.withAlpha(
                phase == Phase.LOCK_FADE ? ArDrawHelper.COLOR_GREEN_OK : ArDrawHelper.COLOR_TEXT_MAIN,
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

    private static void bakeTargetBlocks(
            ClientWorld world,
            SelectionBox box,
            List<TargetBlockEntry> targetBlocks
    ) {
        int boxMinX = box.min().getX();
        int boxMinY = box.min().getY();
        int boxMinZ = box.min().getZ();
        int boxMaxX = box.max().getX();
        int boxMaxY = box.max().getY();
        int boxMaxZ = box.max().getZ();

        int minY = Math.max(world.getBottomY(), boxMinY);
        int maxY = Math.min(world.getTopY() - 1, boxMaxY);

        int boxWidth = box.width();
        int boxHeight = box.height();
        int boxDepth = box.depth();
        boolean horizIsX = boxWidth >= boxDepth;

        BlockPos.Mutable pos = new BlockPos.Mutable();
        BlockPos.Mutable npos = new BlockPos.Mutable();

        for (int y = minY; y <= maxY; y++) {
            for (int z = boxMinZ; z <= boxMaxZ; z++) {
                for (int x = boxMinX; x <= boxMaxX; x++) {
                    if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                        continue;
                    }
                    pos.set(x, y, z);
                    BlockState state = world.getBlockState(pos);
                    if (state.isAir() || SpatialImprintRules.isExcludedBlockId(Registries.BLOCK.getId(state.getBlock()))) {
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
}
