package com.neurolink.client.hud;

import com.neurolink.client.ClientProjectionState;
import com.neurolink.logic.ProjectionTransitionMath;
import com.neurolink.logic.ProjectionTransitionMath.TransitionKind;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.util.math.MathHelper;
import org.joml.Matrix4f;

/**
 * Renders full-screen first-person cyber-reboot veils, electronic shutter sweeps,
 * calibration pulse rings, and overload backlash glitch tearing during projection transitions.
 */
public final class ProjectionTransitionRenderer {
    private ProjectionTransitionRenderer() {
    }

    public static void render(DrawContext context, int width, int height) {
        TransitionKind kind = ClientProjectionState.getActiveTransitionKind();
        if (kind == TransitionKind.NONE) {
            return;
        }
        render(context, width, height, kind, ClientProjectionState.getTransitionProgress());
    }

    public static void render(
            DrawContext context,
            int width,
            int height,
            TransitionKind kind,
            float progress
    ) {
        if (kind == null || kind == TransitionKind.NONE || width <= 0 || height <= 0) {
            return;
        }
        float veilAlpha = ProjectionTransitionMath.computeRebootVeilAlpha(kind, progress);
        float openRatio = ProjectionTransitionMath.computeApertureOpenProgress(kind, progress);
        float pulseAlpha = ProjectionTransitionMath.computePulseOverlayAlpha(kind, progress);

        if (kind == TransitionKind.DISCONNECT_BACKLASH) {
            renderBacklashTransition(context, width, height, progress, veilAlpha, openRatio, pulseAlpha);
        } else {
            renderNominalTransition(context, width, height, kind, progress, veilAlpha, openRatio, pulseAlpha);
        }
    }

    private static void renderNominalTransition(
            DrawContext context,
            int width,
            int height,
            TransitionKind kind,
            float progress,
            float veilAlpha,
            float openRatio,
            float pulseAlpha
    ) {
        boolean connecting = kind == TransitionKind.CONNECT;
        int cy = height / 2;

        // 1. Brief cyber-reboot veil & parting optical shutter curtains
        if (veilAlpha > 0.01f) {
            int fullVeil = ArDrawHelper.withAlpha(0xFF050C12, veilAlpha * 0.72f);
            context.fill(0, 0, width, height, fullVeil);

            int halfGap = Math.round((height * 0.56f) * openRatio);
            int topBottom = Math.max(0, cy - halfGap);
            int bottomTop = Math.min(height, cy + halfGap);
            int curtainCol = ArDrawHelper.withAlpha(0xFF04090F, veilAlpha);
            if (topBottom > 0) {
                context.fill(0, 0, width, topBottom, curtainCol);
                int topEdge = ArDrawHelper.withAlpha(connecting ? ArDrawHelper.COLOR_CYAN : ArDrawHelper.COLOR_AMETHYST_BRIGHT, veilAlpha);
                context.fill(0, Math.max(0, topBottom - 2), width, topBottom, topEdge);
            }
            if (bottomTop < height) {
                context.fill(0, bottomTop, width, height, curtainCol);
                int botEdge = ArDrawHelper.withAlpha(connecting ? ArDrawHelper.COLOR_AMETHYST_BRIGHT : ArDrawHelper.COLOR_CYAN, veilAlpha);
                context.fill(0, bottomTop, width, Math.min(height, bottomTop + 2), botEdge);
            }

            // Crisp sparse electronic static bars inside the ~0.15s flash window
            long bucket = Math.round(progress * 18.0f);
            for (int i = 0; i < 6; i++) {
                long h = hash(bucket, i);
                int barY = Math.floorMod((int) (h >>> 16), Math.max(1, height - 4));
                int barH = 1 + (Math.floorMod((int) (h >>> 8), 3));
                int barCol = ArDrawHelper.withAlpha(
                        (i & 1) == 0 ? ArDrawHelper.COLOR_CYAN : ArDrawHelper.COLOR_AMETHYST_BRIGHT,
                        veilAlpha * 0.28f
                );
                context.fill(0, barY, width, Math.min(height, barY + barH), barCol);
            }
        }

        // 2. Holographic scanline sweep, concentric reticle ring, and edge dispersion accents
        if (pulseAlpha > 0.01f) {
            float maxR = Math.min(width, height) * 0.34f;
            float ringRadius = connecting
                    ? MathHelper.lerp(progress, 10.0f, maxR)
                    : MathHelper.lerp(progress, maxR * 0.85f, 4.0f);
            float innerRadius = Math.max(2.0f, ringRadius * 0.62f);

            int outerCol = ArDrawHelper.withAlpha(
                    connecting ? ArDrawHelper.COLOR_CYAN : ArDrawHelper.COLOR_CYAN_SOFT,
                    0.75f * pulseAlpha
            );
            int innerCol = ArDrawHelper.withAlpha(ArDrawHelper.COLOR_AMETHYST_BRIGHT, 0.55f * pulseAlpha);

            drawRing(context, width * 0.5f, height * 0.5f, ringRadius, 1.8f, 24, outerCol);
            drawRing(context, width * 0.5f, height * 0.5f, innerRadius, 1.1f, 20, innerCol);

            // Sweeping horizontal telemetry wave
            int sweepY = connecting
                    ? Math.round(MathHelper.lerp(progress, 4.0f, height - 6.0f))
                    : Math.round(MathHelper.lerp(progress, height - 6.0f, 4.0f));
            int sweepCol = ArDrawHelper.withAlpha(ArDrawHelper.COLOR_CYAN, 0.65f * pulseAlpha);
            int trailCol = ArDrawHelper.withAlpha(ArDrawHelper.COLOR_AMETHYST, 0.24f * pulseAlpha);
            context.fill(0, sweepY, width, sweepY + 1, sweepCol);
            context.fill(0, Math.max(0, sweepY - 3), width, Math.min(height, sweepY + 4), trailCol);

            // Edge chromatic margin framing accents
            int sideCol = ArDrawHelper.withAlpha(
                    connecting ? ArDrawHelper.COLOR_CYAN : ArDrawHelper.COLOR_AMETHYST_BRIGHT,
                    0.45f * pulseAlpha
            );
            int arm = Math.max(18, Math.round(42 * pulseAlpha));
            ArDrawHelper.drawThickLine(context, 8, 8 + arm, 8 + arm, 8, 1.5f, sideCol);
            ArDrawHelper.drawThickLine(context, width - 8 - arm, 8, width - 8, 8 + arm, 1.5f, sideCol);
            ArDrawHelper.drawThickLine(context, 8, height - 8 - arm, 8 + arm, height - 8, 1.5f, sideCol);
            ArDrawHelper.drawThickLine(context, width - 8 - arm, height - 8, width - 8, height - 8 - arm, 1.5f, sideCol);
        }
    }

    private static void renderBacklashTransition(
            DrawContext context,
            int width,
            int height,
            float progress,
            float veilAlpha,
            float openRatio,
            float pulseAlpha
    ) {
        // 1. Crimson-violet glitch blackout veil & fractured shutter bars
        if (veilAlpha > 0.01f) {
            int baseVeil = ArDrawHelper.withAlpha(0xFF160408, veilAlpha);
            context.fill(0, 0, width, height, baseVeil);

            int cy = height / 2;
            int splitGap = Math.round((height * 0.54f) * openRatio);
            int topBottom = Math.max(0, cy - splitGap);
            int bottomTop = Math.min(height, cy + splitGap);
            int tearEdge = ArDrawHelper.withAlpha(ArDrawHelper.COLOR_RED_ALERT, veilAlpha);
            if (topBottom > 0) {
                context.fill(0, Math.max(0, topBottom - 2), width, topBottom, tearEdge);
            }
            if (bottomTop < height) {
                context.fill(0, bottomTop, width, Math.min(height, bottomTop + 2), tearEdge);
            }
        }

        // 2. High-energy chromatic tear bars & red signal fracture rings
        long bucket = Math.round(progress * 26.0f);
        float tearIntensity = Math.max(veilAlpha, pulseAlpha * 0.85f);
        if (tearIntensity > 0.02f) {
            for (int i = 0; i < 12; i++) {
                long h = hash(bucket, i + 31);
                int barY = Math.floorMod((int) (h >>> 12), Math.max(1, height - 6));
                int barH = 2 + Math.floorMod((int) (h >>> 4), 7);
                int segX = Math.floorMod((int) (h >>> 20), Math.max(1, width / 2));
                int segW = Math.max(36, width / 3 + Math.floorMod((int) h, Math.max(1, width / 2)));
                int col = switch (i % 3) {
                    case 0 -> ArDrawHelper.withAlpha(ArDrawHelper.COLOR_RED_ALERT, 0.55f * tearIntensity);
                    case 1 -> ArDrawHelper.withAlpha(ArDrawHelper.COLOR_AMETHYST_BRIGHT, 0.42f * tearIntensity);
                    default -> ArDrawHelper.withAlpha(ArDrawHelper.COLOR_CYAN, 0.30f * tearIntensity);
                };
                context.fill(segX, barY, Math.min(width, segX + segW), Math.min(height, barY + barH), col);
            }
        }

        if (pulseAlpha > 0.01f) {
            float cx = width * 0.5f;
            float cy = height * 0.5f;
            float jitterX = ((hash(bucket, 7) & 7L) - 3.5f) * pulseAlpha * 2.2f;
            float jitterY = (((hash(bucket, 9) >> 4) & 7L) - 3.5f) * pulseAlpha * 2.2f;
            float radius = MathHelper.lerp(progress, 14.0f, Math.min(width, height) * 0.40f);

            int redCol = ArDrawHelper.withAlpha(ArDrawHelper.COLOR_RED_ALERT, 0.85f * pulseAlpha);
            int magentaCol = ArDrawHelper.withAlpha(ArDrawHelper.COLOR_AMETHYST_BRIGHT, 0.55f * pulseAlpha);
            drawRing(context, cx + jitterX, cy + jitterY, radius, 2.2f, 20, redCol);
            drawRing(context, cx - jitterX * 1.4f, cy - jitterY, Math.max(4.0f, radius * 0.72f), 1.4f, 16, magentaCol);

            // Asymmetric diagonal fracture chevrons at screen borders
            int reach = Math.round(48 * pulseAlpha);
            ArDrawHelper.drawThickLine(context, 4, 24 + reach, 24 + reach, 4, 2.2f, redCol);
            ArDrawHelper.drawThickLine(context, width - 24 - reach, 4, width - 4, 24 + reach, 2.2f, redCol);
            ArDrawHelper.drawThickLine(context, 4, height - 24 - reach, 24 + reach, height - 4, 2.2f, redCol);
            ArDrawHelper.drawThickLine(context, width - 24 - reach, height - 4, width - 4, height - 24 - reach, 2.2f, redCol);
        }
    }

    private static void drawRing(
            DrawContext context,
            float cx,
            float cy,
            float radius,
            float thickness,
            int segments,
            int color
    ) {
        int a = (color >>> 24) & 0xFF;
        if (a <= 0 || radius <= 1.0f || thickness <= 0.0f || segments < 6) {
            return;
        }
        int r = (color >>> 16) & 0xFF;
        int g = (color >>> 8) & 0xFF;
        int b = color & 0xFF;

        float halfT = thickness * 0.5f;
        float innerR = Math.max(0.5f, radius - halfT);
        float outerR = radius + halfT;

        Matrix4f matrix = context.getMatrices().peek().getPositionMatrix();
        VertexConsumer vc = context.getVertexConsumers().getBuffer(RenderLayer.getGui());
        for (int i = 0; i < segments; i++) {
            double a0 = (Math.PI * 2.0 * i) / segments;
            double a1 = (Math.PI * 2.0 * (i + 1)) / segments;
            float cos0 = (float) Math.cos(a0);
            float sin0 = (float) Math.sin(a0);
            float cos1 = (float) Math.cos(a1);
            float sin1 = (float) Math.sin(a1);

            vc.vertex(matrix, cx + cos0 * outerR, cy + sin0 * outerR, 0.0f).color(r, g, b, a).next();
            vc.vertex(matrix, cx + cos0 * innerR, cy + sin0 * innerR, 0.0f).color(r, g, b, a).next();
            vc.vertex(matrix, cx + cos1 * innerR, cy + sin1 * innerR, 0.0f).color(r, g, b, a).next();
            vc.vertex(matrix, cx + cos1 * outerR, cy + sin1 * outerR, 0.0f).color(r, g, b, a).next();
        }
        context.draw();
    }

    private static long hash(long a, long b) {
        long x = a * 0x9E3779B97F4A7C15L ^ b * 0xBF58476D1CE4E5B9L;
        x = (x ^ (x >>> 30)) * 0xBF58476D1CE4E5B9L;
        return x ^ (x >>> 27);
    }
}
