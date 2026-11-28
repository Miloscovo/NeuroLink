package com.neurolink.client.hud;

import com.neurolink.logic.NeuralHudMath;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import org.joml.Matrix4f;

/**
 * Procedural vector-style AR geometry helpers for the NeuroLink Tactical Cyber-Visor HUD.
 * Draws 45-degree chamfered panels, crisp mitered borders, segmented bars, scaled micro-icons,
 * and dynamic visor brackets using native DrawContext/RenderLayer without external HUD textures.
 */
public final class ArDrawHelper {
    public static final int COLOR_BG_DEEP = 0xB8081117;
    public static final int COLOR_BG_HEADER = 0xCC10202A;
    public static final int COLOR_BG_SUB = 0xAA0A151C;
    public static final int COLOR_CYAN = 0xFF2CE6D8;
    public static final int COLOR_CYAN_DIM = 0xAA1B6D73;
    public static final int COLOR_CYAN_SOFT = 0xFF8BE8E5;
    public static final int COLOR_TEXT_MAIN = 0xFFE4FAFA;
    public static final int COLOR_TEXT_MUTED = 0xFF7FA3AE;
    public static final int COLOR_AMETHYST = 0xFF9C5CD1;
    public static final int COLOR_AMETHYST_BRIGHT = 0xFFC594F5;
    public static final int COLOR_AMBER = 0xFFF5B041;
    public static final int COLOR_RED_ALERT = 0xFFFF4D4D;
    public static final int COLOR_GREEN_OK = 0xFF5FE89D;
    public static final int COLOR_SEG_EMPTY = 0x9916242C;

    private static final float MITER_FACTOR = 0.41421356f; // sqrt(2) - 1

    private ArDrawHelper() {
    }

    public static int withAlpha(int argb, float alphaMultiplier) {
        int baseAlpha = (argb >>> 24) & 0xFF;
        int scaled = MathHelper.clamp(Math.round(baseAlpha * alphaMultiplier), 0, 255);
        return (scaled << 24) | (argb & 0x00FFFFFF);
    }

    public static int lerpColor(int argbA, int argbB, float t) {
        float clamped = MathHelper.clamp(t, 0.0f, 1.0f);
        int a = Math.round(MathHelper.lerp(clamped, (argbA >>> 24) & 0xFF, (argbB >>> 24) & 0xFF));
        int r = Math.round(MathHelper.lerp(clamped, (argbA >>> 16) & 0xFF, (argbB >>> 16) & 0xFF));
        int g = Math.round(MathHelper.lerp(clamped, (argbA >>> 8) & 0xFF, (argbB >>> 8) & 0xFF));
        int b = Math.round(MathHelper.lerp(clamped, argbA & 0xFF, argbB & 0xFF));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static void drawChamferedPanel(
            DrawContext context,
            float x,
            float y,
            float w,
            float h,
            float cutTL,
            float cutTR,
            float cutBR,
            float cutBL,
            int fillColor,
            int borderColor
    ) {
        if (w <= 2.0f || h <= 2.0f) {
            return;
        }
        float maxCut = Math.min(w, h) * 0.45f;
        float tl = MathHelper.clamp(cutTL, 0.0f, maxCut);
        float tr = MathHelper.clamp(cutTR, 0.0f, maxCut);
        float br = MathHelper.clamp(cutBR, 0.0f, maxCut);
        float bl = MathHelper.clamp(cutBL, 0.0f, maxCut);

        float[] ox = new float[8];
        float[] oy = new float[8];
        float[] ix = new float[8];
        float[] iy = new float[8];
        int count = 0;

        float t = 1.0f;
        float m = t * MITER_FACTOR;

        // Clockwise in screen space (+X right, +Y down)
        if (tl > 0.0f) {
            ox[count] = x;             oy[count] = y + tl;
            ix[count] = x + t;         iy[count] = y + tl + m;
            count++;
            ox[count] = x + tl;        oy[count] = y;
            ix[count] = x + tl + m;    iy[count] = y + t;
            count++;
        } else {
            ox[count] = x;             oy[count] = y;
            ix[count] = x + t;         iy[count] = y + t;
            count++;
        }

        if (tr > 0.0f) {
            ox[count] = x + w - tr;     oy[count] = y;
            ix[count] = x + w - tr - m; iy[count] = y + t;
            count++;
            ox[count] = x + w;          oy[count] = y + tr;
            ix[count] = x + w - t;      iy[count] = y + tr + m;
            count++;
        } else {
            ox[count] = x + w;          oy[count] = y;
            ix[count] = x + w - t;      iy[count] = y + t;
            count++;
        }

        if (br > 0.0f) {
            ox[count] = x + w;          oy[count] = y + h - br;
            ix[count] = x + w - t;      iy[count] = y + h - br - m;
            count++;
            ox[count] = x + w - br;     oy[count] = y + h;
            ix[count] = x + w - br - m; iy[count] = y + h - t;
            count++;
        } else {
            ox[count] = x + w;          oy[count] = y + h;
            ix[count] = x + w - t;      iy[count] = y + h - t;
            count++;
        }

        if (bl > 0.0f) {
            ox[count] = x + bl;         oy[count] = y + h;
            ix[count] = x + bl + m;     iy[count] = y + h - t;
            count++;
            ox[count] = x;              oy[count] = y + h - bl;
            ix[count] = x + t;          iy[count] = y + h - bl - m;
            count++;
        } else {
            ox[count] = x;              oy[count] = y + h;
            ix[count] = x + t;          iy[count] = y + h - t;
            count++;
        }

        Matrix4f matrix = context.getMatrices().peek().getPositionMatrix();
        VertexConsumer vc = context.getVertexConsumers().getBuffer(RenderLayer.getGui());

        // Fill inner polygon using centroid fan emitted as screen-space CCW quads
        int fa = (fillColor >>> 24) & 0xFF;
        if (fa > 0) {
            int fr = (fillColor >>> 16) & 0xFF;
            int fg = (fillColor >>> 8) & 0xFF;
            int fb = fillColor & 0xFF;
            float cx = x + w * 0.5f;
            float cy = y + h * 0.5f;
            for (int i = 0; i < count; i++) {
                int next = (i + 1) % count;
                vc.vertex(matrix, cx, cy, 0.0f).color(fr, fg, fb, fa).next();
                vc.vertex(matrix, ix[next], iy[next], 0.0f).color(fr, fg, fb, fa).next();
                vc.vertex(matrix, ix[i], iy[i], 0.0f).color(fr, fg, fb, fa).next();
                vc.vertex(matrix, ix[i], iy[i], 0.0f).color(fr, fg, fb, fa).next();
            }
        }

        // Draw mitered 1px outer ring without overlapping fill alpha
        int ba = (borderColor >>> 24) & 0xFF;
        if (ba > 0) {
            int brCol = (borderColor >>> 16) & 0xFF;
            int bgCol = (borderColor >>> 8) & 0xFF;
            int bbCol = borderColor & 0xFF;
            for (int i = 0; i < count; i++) {
                int next = (i + 1) % count;
                vc.vertex(matrix, ox[i], oy[i], 0.0f).color(brCol, bgCol, bbCol, ba).next();
                vc.vertex(matrix, ix[i], iy[i], 0.0f).color(brCol, bgCol, bbCol, ba).next();
                vc.vertex(matrix, ix[next], iy[next], 0.0f).color(brCol, bgCol, bbCol, ba).next();
                vc.vertex(matrix, ox[next], oy[next], 0.0f).color(brCol, bgCol, bbCol, ba).next();
            }
        }

        context.draw();
    }

    public static void drawThickLine(
            DrawContext context,
            float x1,
            float y1,
            float x2,
            float y2,
            float thickness,
            int color
    ) {
        int a = (color >>> 24) & 0xFF;
        if (a <= 0 || thickness <= 0.0f) {
            return;
        }
        float dx = x2 - x1;
        float dy = y2 - y1;
        float lenSq = dx * dx + dy * dy;
        if (lenSq < 1.0E-4f) {
            return;
        }
        float invLen = 1.0f / MathHelper.sqrt(lenSq);
        float nx = -dy * invLen * (thickness * 0.5f);
        float ny = dx * invLen * (thickness * 0.5f);

        int r = (color >>> 16) & 0xFF;
        int g = (color >>> 8) & 0xFF;
        int b = color & 0xFF;

        Matrix4f matrix = context.getMatrices().peek().getPositionMatrix();
        VertexConsumer vc = context.getVertexConsumers().getBuffer(RenderLayer.getGui());
        vc.vertex(matrix, x1 - nx, y1 - ny, 0.0f).color(r, g, b, a).next();
        vc.vertex(matrix, x1 + nx, y1 + ny, 0.0f).color(r, g, b, a).next();
        vc.vertex(matrix, x2 + nx, y2 + ny, 0.0f).color(r, g, b, a).next();
        vc.vertex(matrix, x2 - nx, y2 - ny, 0.0f).color(r, g, b, a).next();
        context.draw();
    }

    /**
     * Draws a solid procedural vector dot using a screen-space CCW quad fan on RenderLayer.getGui().
     */
    public static void drawStatusDot(
            DrawContext context,
            float cx,
            float cy,
            float radius,
            int color
    ) {
        int a = (color >>> 24) & 0xFF;
        if (a <= 0 || radius <= 0.0f) {
            return;
        }
        int r = (color >>> 16) & 0xFF;
        int g = (color >>> 8) & 0xFF;
        int b = color & 0xFF;

        final int segments = 12;
        Matrix4f matrix = context.getMatrices().peek().getPositionMatrix();
        VertexConsumer vc = context.getVertexConsumers().getBuffer(RenderLayer.getGui());

        for (int i = 0; i < segments; i++) {
            double a0 = (Math.PI * 2.0 * i) / segments;
            double a1 = (Math.PI * 2.0 * (i + 1)) / segments;
            float x0 = cx + (float) Math.cos(a0) * radius;
            float y0 = cy + (float) Math.sin(a0) * radius;
            float x1 = cx + (float) Math.cos(a1) * radius;
            float y1 = cy + (float) Math.sin(a1) * radius;

            vc.vertex(matrix, cx, cy, 0.0f).color(r, g, b, a).next();
            vc.vertex(matrix, x1, y1, 0.0f).color(r, g, b, a).next();
            vc.vertex(matrix, x0, y0, 0.0f).color(r, g, b, a).next();
            vc.vertex(matrix, x0, y0, 0.0f).color(r, g, b, a).next();
        }
        context.draw();
    }

    /**
     * Draws an animated 2-segment callout leader line (anchor dot + diagonal + elbow joint + horizontal arm).
     */
    public static void drawLeaderLine(
            DrawContext context,
            float x0,
            float y0,
            float x1,
            float y1,
            float x2,
            float y2,
            float progress,
            float thickness,
            int color
    ) {
        if (progress <= 0.01f || ((color >>> 24) & 0xFF) <= 0) {
            return;
        }
        NeuralHudMath.PolylineTip tip = NeuralHudMath.computeLeaderTip(x0, y0, x1, y1, x2, y2, progress);
        drawStatusDot(context, x0, y0, thickness * 1.25f, color);
        if (!tip.pastElbow()) {
            drawThickLine(context, x0, y0, tip.tipX(), tip.tipY(), thickness, color);
            return;
        }
        drawThickLine(context, x0, y0, x1, y1, thickness, color);
        drawStatusDot(context, x1, y1, thickness * 0.55f, color);
        drawThickLine(context, x1, y1, tip.tipX(), tip.tipY(), thickness, color);
        if (progress >= 0.98f) {
            drawStatusDot(context, x2, y2, thickness * 0.85f, color);
        }
    }

    public static void drawSegmentedBar(
            DrawContext context,
            int x,
            int y,
            int totalWidth,
            int height,
            int segments,
            int activeSegments,
            int activeColor,
            int emptyColor
    ) {
        drawSegmentedBar(context, x, y, totalWidth, height, segments, activeSegments, activeSegments, activeColor, activeColor, emptyColor);
    }

    public static void drawSegmentedBar(
            DrawContext context,
            int x,
            int y,
            int totalWidth,
            int height,
            int segments,
            int activeSegments,
            int ghostSegments,
            int activeColor,
            int ghostColor,
            int emptyColor
    ) {
        if (segments <= 0 || totalWidth <= 0 || height <= 0) {
            return;
        }
        int clampedActive = MathHelper.clamp(activeSegments, 0, segments);
        int clampedGhost = MathHelper.clamp(Math.max(clampedActive, ghostSegments), 0, segments);
        int gap = segments > 1 ? 1 : 0;
        int totalGap = gap * (segments - 1);
        float segWidth = (totalWidth - totalGap) / (float) segments;
        if (segWidth < 1.0f) {
            context.fill(x, y, x + totalWidth, y + height, emptyColor);
            if (clampedGhost > clampedActive) {
                int ghostW = Math.round(totalWidth * (clampedGhost / (float) segments));
                if (ghostW > 0) {
                    context.fill(x, y, x + ghostW, y + height, ghostColor);
                }
            }
            int fillW = Math.round(totalWidth * (clampedActive / (float) segments));
            if (fillW > 0) {
                context.fill(x, y, x + fillW, y + height, activeColor);
            }
            return;
        }

        for (int i = 0; i < segments; i++) {
            int sx = x + Math.round(i * (segWidth + gap));
            int ex = (i == segments - 1) ? (x + totalWidth) : (x + Math.round((i + 1) * segWidth + i * gap));
            if (ex <= sx) {
                ex = sx + 1;
            }
            int segColor = i < clampedActive
                    ? activeColor
                    : (i < clampedGhost ? ghostColor : emptyColor);
            context.fill(sx, y, ex, y + height, segColor);
        }
    }

    public static void drawContinuousBar(
            DrawContext context,
            int x,
            int y,
            int width,
            int height,
            float ratio,
            int activeColor,
            int emptyColor
    ) {
        context.fill(x, y, x + width, y + height, emptyColor);
        int fill = MathHelper.clamp(Math.round(width * ratio), 0, width);
        if (fill > 0) {
            context.fill(x, y, x + fill, y + height, activeColor);
        }
    }

    public static void drawScaledText(
            DrawContext context,
            TextRenderer tr,
            Text text,
            float x,
            float y,
            float scale,
            int color
    ) {
        MatrixStack matrices = context.getMatrices();
        matrices.push();
        matrices.translate(x, y, 0.0f);
        matrices.scale(scale, scale, 1.0f);
        context.drawText(tr, text, 0, 0, color, false);
        matrices.pop();
    }

    public static void drawScaledText(
            DrawContext context,
            TextRenderer tr,
            String text,
            float x,
            float y,
            float scale,
            int color
    ) {
        MatrixStack matrices = context.getMatrices();
        matrices.push();
        matrices.translate(x, y, 0.0f);
        matrices.scale(scale, scale, 1.0f);
        context.drawText(tr, text, 0, 0, color, false);
        matrices.pop();
    }

    public static void drawItemIconScaled(
            DrawContext context,
            ItemStack stack,
            float x,
            float y,
            float scale
    ) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        MatrixStack matrices = context.getMatrices();
        matrices.push();
        matrices.translate(x, y, 0.0f);
        matrices.scale(scale, scale, 1.0f);
        context.drawItem(stack, 0, 0);
        matrices.pop();
    }

    /**
     * Draws subtle, translucent AR visor corner brackets along the 4 screen corners.
     */
    public static void drawVisorCornerBrackets(
            DrawContext context,
            int screenWidth,
            int screenHeight,
            float bootProgress,
            int primaryColor,
            int secondaryColor
    ) {
        int inset = Math.round(MathHelper.lerp(bootProgress, 18.0f, 6.0f));
        int arm = 14;
        int tick = 4;
        int pCol = withAlpha(primaryColor, 0.45f * bootProgress);
        int sCol = withAlpha(secondaryColor, 0.40f * bootProgress);

        // Top-Left
        context.fill(inset, inset, inset + arm, inset + 1, pCol);
        context.fill(inset, inset, inset + 1, inset + arm, pCol);
        context.fill(inset + arm + 3, inset, inset + arm + 3 + tick, inset + 1, sCol);

        // Top-Right
        int rx = screenWidth - inset;
        context.fill(rx - arm, inset, rx, inset + 1, pCol);
        context.fill(rx - 1, inset, rx, inset + arm, pCol);
        context.fill(rx - arm - 3 - tick, inset, rx - arm - 3, inset + 1, sCol);

        // Bottom-Left
        int by = screenHeight - inset;
        context.fill(inset, by - 1, inset + arm, by, pCol);
        context.fill(inset, by - arm, inset + 1, by, pCol);
        context.fill(inset + arm + 3, by - 1, inset + arm + 3 + tick, by, sCol);

        // Bottom-Right
        context.fill(rx - arm, by - 1, rx, by, pCol);
        context.fill(rx - 1, by - arm, rx, by, pCol);
        context.fill(rx - arm - 3 - tick, by - 1, rx - arm - 3, by, sCol);
    }

    /**
     * Draws four symmetric tactical lock-on brackets centered on the crosshair.
     */
    public static void drawCrosshairBrackets(
            DrawContext context,
            int cx,
            int cy,
            int spread,
            int armLength,
            int color
    ) {
        int x0 = cx - spread;
        int x1 = cx + spread;
        int y0 = cy - spread;
        int y1 = cy + spread;

        // Top-left
        context.fill(x0, y0, x0 + armLength, y0 + 1, color);
        context.fill(x0, y0, x0 + 1, y0 + armLength, color);

        // Top-right
        context.fill(x1 - armLength + 1, y0, x1 + 1, y0 + 1, color);
        context.fill(x1, y0, x1 + 1, y0 + armLength, color);

        // Bottom-left
        context.fill(x0, y1, x0 + armLength, y1 + 1, color);
        context.fill(x0, y1 - armLength + 1, x0 + 1, y1 + 1, color);

        // Bottom-right
        context.fill(x1 - armLength + 1, y1, x1 + 1, y1 + 1, color);
        context.fill(x1, y1 - armLength + 1, x1 + 1, y1 + 1, color);
    }

    /**
     * Draws lightweight pulsing AR margin brackets and scanlines for high overload, signal loss, or body attack alerts.
     */
    public static void drawAlertEdgeOverlay(
            DrawContext context,
            int width,
            int height,
            boolean highOverload,
            boolean outOfRange,
            int bodyAttackTicks
    ) {
        long now = System.currentTimeMillis();
        if (highOverload) {
            float pulse = (float) (0.5 + 0.5 * Math.sin(now / 180.0));
            int railColor = withAlpha(COLOR_CYAN, 0.28f + 0.35f * pulse);
            int accentColor = withAlpha(COLOR_RED_ALERT, 0.22f + 0.25f * pulse);

            // Thin side scan rails + corner diagonal ticks
            int railH = Math.max(24, height / 3);
            int railY = (height - railH) / 2;
            context.fill(2, railY, 4, railY + railH, railColor);
            context.fill(width - 4, railY, width - 2, railY + railH, railColor);

            // Lightweight traveling scan tick along left/right margins
            float sweep = (now % 1400L) / 1400.0f;
            int sweepY = Math.round(14 + sweep * (height - 28));
            context.fill(2, sweepY, 10, sweepY + 1, accentColor);
            context.fill(width - 10, height - sweepY, width - 2, height - sweepY + 1, accentColor);

            drawThickLine(context, 4, 18, 18, 4, 1.5f, railColor);
            drawThickLine(context, width - 18, 4, width - 4, 18, 1.5f, railColor);
            drawThickLine(context, 4, height - 18, 18, height - 4, 1.5f, railColor);
            drawThickLine(context, width - 18, height - 4, width - 4, height - 18, 1.5f, railColor);
        }

        if (outOfRange) {
            boolean blink = (now / 260L) % 2L == 0L;
            int warnCol = withAlpha(COLOR_AMBER, blink ? 0.78f : 0.32f);
            context.fill(width / 2 - 44, 2, width / 2 + 44, 4, warnCol);
            drawThickLine(context, 6, 26, 26, 6, 1.5f, warnCol);
            drawThickLine(context, width - 26, 6, width - 6, 26, 1.5f, warnCol);
        }

        if (bodyAttackTicks > 0) {
            boolean flash = (bodyAttackTicks % 10) < 5;
            int alertCol = withAlpha(COLOR_RED_ALERT, flash ? 0.88f : 0.35f);
            int innerCol = withAlpha(COLOR_RED_ALERT, flash ? 0.30f : 0.12f);

            // Sharp crimson margin chevrons & rails (no center-obscuring solid frame)
            context.fill(0, 24, 3, height - 24, alertCol);
            context.fill(width - 3, 24, width, height - 24, alertCol);
            context.fill(3, 24, 5, height - 24, innerCol);
            context.fill(width - 5, 24, width - 3, height - 24, innerCol);

            drawThickLine(context, 2, 24, 24, 2, 2.0f, alertCol);
            drawThickLine(context, width - 24, 2, width - 2, 24, 2.0f, alertCol);
            drawThickLine(context, 2, height - 24, 24, height - 2, 2.0f, alertCol);
            drawThickLine(context, width - 24, height - 2, width - 2, height - 24, 2.0f, alertCol);
        }
    }
}
