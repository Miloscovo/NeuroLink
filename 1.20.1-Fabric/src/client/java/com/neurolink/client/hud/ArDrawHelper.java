package com.neurolink.client.hud;

import com.neurolink.config.NeuroLinkConfigManager;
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
    public static final int COLOR_PIXEL_SHADOW = 0xCC071218;
    public static final int COLOR_PIXEL_DIAMOND = 0xFF7AF5FF;

    private static final float MITER_FACTOR = 0.41421356f; // sqrt(2) - 1

    private ArDrawHelper() {
    }

    public static float getHudOpacity() {
        return NeuroLinkConfigManager.getActive().client().hudOpacityFloat();
    }

    public static int hudColor(int argb) {
        return withAlpha(argb, getHudOpacity());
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
        int scaledFill = hudColor(fillColor);
        int scaledBorder = hudColor(borderColor);
        int fa = (scaledFill >>> 24) & 0xFF;
        if (fa > 0) {
            int fr = (scaledFill >>> 16) & 0xFF;
            int fg = (scaledFill >>> 8) & 0xFF;
            int fb = scaledFill & 0xFF;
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
        int ba = (scaledBorder >>> 24) & 0xFF;
        if (ba > 0) {
            int brCol = (scaledBorder >>> 16) & 0xFF;
            int bgCol = (scaledBorder >>> 8) & 0xFF;
            int bbCol = scaledBorder & 0xFF;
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
        int scaled = hudColor(color);
        int a = (scaled >>> 24) & 0xFF;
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

        int r = (scaled >>> 16) & 0xFF;
        int g = (scaled >>> 8) & 0xFF;
        int b = scaled & 0xFF;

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
        int scaled = hudColor(color);
        int a = (scaled >>> 24) & 0xFF;
        if (a <= 0 || radius <= 0.0f) {
            return;
        }
        int r = (scaled >>> 16) & 0xFF;
        int g = (scaled >>> 8) & 0xFF;
        int b = scaled & 0xFF;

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
        int sActive = hudColor(activeColor);
        int sGhost = hudColor(ghostColor);
        int sEmpty = hudColor(emptyColor);
        int clampedActive = MathHelper.clamp(activeSegments, 0, segments);
        int clampedGhost = MathHelper.clamp(Math.max(clampedActive, ghostSegments), 0, segments);
        int gap = segments > 1 ? 1 : 0;
        int totalGap = gap * (segments - 1);
        float segWidth = (totalWidth - totalGap) / (float) segments;
        if (segWidth < 1.0f) {
            context.fill(x, y, x + totalWidth, y + height, sEmpty);
            if (clampedGhost > clampedActive) {
                int ghostW = Math.round(totalWidth * (clampedGhost / (float) segments));
                if (ghostW > 0) {
                    context.fill(x, y, x + ghostW, y + height, sGhost);
                }
            }
            int fillW = Math.round(totalWidth * (clampedActive / (float) segments));
            if (fillW > 0) {
                context.fill(x, y, x + fillW, y + height, sActive);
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
                    ? sActive
                    : (i < clampedGhost ? sGhost : sEmpty);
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
        context.fill(x, y, x + width, y + height, hudColor(emptyColor));
        int fill = MathHelper.clamp(Math.round(width * ratio), 0, width);
        if (fill > 0) {
            context.fill(x, y, x + fill, y + height, hudColor(activeColor));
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
        int scaledColor = hudColor(color);
        if (((scaledColor >>> 24) & 0xFF) < 4) {
            return;
        }
        MatrixStack matrices = context.getMatrices();
        matrices.push();
        matrices.translate(x, y, 0.0f);
        matrices.scale(scale, scale, 1.0f);
        context.drawText(tr, text, 0, 0, scaledColor, false);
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
        int scaledColor = hudColor(color);
        if (((scaledColor >>> 24) & 0xFF) < 4) {
            return;
        }
        MatrixStack matrices = context.getMatrices();
        matrices.push();
        matrices.translate(x, y, 0.0f);
        matrices.scale(scale, scale, 1.0f);
        context.drawText(tr, text, 0, 0, scaledColor, false);
        matrices.pop();
    }

    public static float computeFittedScale(TextRenderer tr, Text text, float maxWidth, float baseScale) {
        if (tr == null || text == null || maxWidth <= 1.0f) {
            return baseScale;
        }
        int rawW = tr.getWidth(text);
        if (rawW <= 0) {
            return baseScale;
        }
        return Math.min(baseScale, Math.max(0.45f, maxWidth / (float) rawW));
    }

    public static void drawScaledTextFitted(
            DrawContext context,
            TextRenderer tr,
            Text text,
            float x,
            float y,
            float maxWidth,
            float baseScale,
            int color
    ) {
        float scale = computeFittedScale(tr, text, maxWidth, baseScale);
        float yAdjust = (baseScale - scale) * 4.0f;
        drawScaledText(context, tr, text, x, y + yAdjust, scale, color);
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
     * Draws a crisp integer-pixel 45-degree stepped chamfered panel matching Minecraft's pixel UI grid.
     */
    public static void drawPixelChamferedPanel(
            DrawContext context,
            int x,
            int y,
            int w,
            int h,
            int cutTL,
            int cutTR,
            int cutBR,
            int cutBL,
            int fillColor,
            int borderColor
    ) {
        if (w <= 2 || h <= 2) {
            return;
        }
        int maxCut = Math.min(w, h) / 2;
        int tl = MathHelper.clamp(cutTL, 0, maxCut);
        int tr = MathHelper.clamp(cutTR, 0, maxCut);
        int br = MathHelper.clamp(cutBR, 0, maxCut);
        int bl = MathHelper.clamp(cutBL, 0, maxCut);
        int sFill = hudColor(fillColor);
        int sBorder = hudColor(borderColor);

        for (int row = 0; row < h; row++) {
            int leftTrim = row < tl ? (tl - row) : (row >= h - bl ? bl - (h - 1 - row) : 0);
            int rightTrim = row < tr ? (tr - row) : (row >= h - br ? br - (h - 1 - row) : 0);
            int rowStart = x + leftTrim;
            int rowEnd = x + w - rightTrim;
            if (rowEnd <= rowStart) {
                continue;
            }
            if (row == 0 || row == h - 1) {
                context.fill(rowStart, y + row, rowEnd, y + row + 1, sBorder);
            } else {
                context.fill(rowStart, y + row, rowStart + 1, y + row + 1, sBorder);
                if (rowEnd - rowStart > 2) {
                    context.fill(rowStart + 1, y + row, rowEnd - 1, y + row + 1, sFill);
                }
                if (rowEnd - rowStart >= 2) {
                    context.fill(rowEnd - 1, y + row, rowEnd, y + row + 1, sBorder);
                }
            }
        }
    }

    /**
     * Draws Minecraft-aligned 1px integer pixel double-layer 45-degree circuit brackets at all four screen corners:
     * vertical 1px lead-in rail with dark shadow backing, 1px stepped 45-degree elbow, segmented thick/thin pixel
     * energy beam, trailing pixel staircase drop-off, and an inner parallel pixel chamfer hairline echo.
     */
    public static void drawVisorCornerBrackets(
            DrawContext context,
            int screenWidth,
            int screenHeight,
            float bootProgress,
            float scale,
            int primaryColor,
            int coreColor,
            int secondaryColor,
            boolean drawTopLeftInner,
            boolean projecting,
            boolean alert
    ) {
        if (screenWidth <= 0 || screenHeight <= 0 || bootProgress <= 0.01f) {
            return;
        }
        float pulse = NeuralHudMath.computeVisorPulseMultiplier(System.currentTimeMillis(), projecting, alert);
        float revealElbow = NeuralHudMath.computeCornerSweepReveal(bootProgress, 0.0f);
        float revealMid = NeuralHudMath.computeCornerSweepReveal(bootProgress, 0.38f);
        float revealTail = NeuralHudMath.computeCornerSweepReveal(bootProgress, 0.72f);

        int shadowCol = withAlpha(COLOR_PIXEL_SHADOW, revealElbow);
        int shadowTailCol = withAlpha(COLOR_PIXEL_SHADOW, revealTail);
        int beamCol = withAlpha(primaryColor, (0.84f + 0.16f * pulse) * revealMid);
        int coreCol = withAlpha(coreColor, (0.72f + 0.28f * pulse) * revealMid);
        int railCol = withAlpha(primaryColor, 0.85f * revealElbow);
        int railDimCol = withAlpha(primaryColor, 0.45f * revealElbow);
        int tailCol = withAlpha(primaryColor, 0.72f * revealTail);
        int innerCol = withAlpha(secondaryColor, 0.78f * revealElbow * pulse);
        int innerDimCol = withAlpha(secondaryColor, 0.38f * revealElbow * pulse);

        for (int corner = 0; corner < 4; corner++) {
            int sx = (corner == 0 || corner == 2) ? 1 : -1;
            int sy = (corner == 0 || corner == 1) ? 1 : -1;
            int ax = sx > 0 ? 0 : screenWidth;
            int ay = sy > 0 ? 0 : screenHeight;
            boolean drawInner = corner != 0 || drawTopLeftInner;

            drawPixelCircuitCorner(
                    context, ax, ay, sx, sy, scale, drawInner,
                    shadowCol, shadowTailCol, beamCol, coreCol,
                    railCol, railDimCol, tailCol, innerCol, innerDimCol
            );
        }
    }

    private static void drawPixelCircuitCorner(
            DrawContext context,
            int ax,
            int ay,
            int sx,
            int sy,
            float scale,
            boolean drawInner,
            int shadowCol,
            int shadowTailCol,
            int beamCol,
            int coreCol,
            int railCol,
            int railDimCol,
            int tailCol,
            int innerCol,
            int innerDimCol
    ) {
        int sVert = Math.max(18, Math.round(33.0f * scale));
        int sElbowStart = Math.max(10, Math.round(15.0f * scale));
        int uRail = Math.max(4, Math.round(6.0f * scale));
        int vBar = Math.max(5, Math.round(7.0f * scale));
        int elbowSteps = Math.max(5, sElbowStart - vBar);

        // 1. Vertical 1px pixel lead-in rail with subtle top fade and dark shadow backing
        for (int v = sVert; v >= sElbowStart + 1; v--) {
            boolean tip = v > sVert - 5;
            if (!tip || (v & 1) == 0) {
                fillPixelRect(context, ax, ay, sx, sy, uRail - 1, v, 1, 1, tip ? withAlpha(shadowCol, 0.45f) : shadowCol);
                fillPixelRect(context, ax, ay, sx, sy, uRail, v, 1, 1, tip ? railDimCol : railCol);
            }
        }

        // 2. Crisp 1px pixel-staircase 45-degree chamfer corner with 2px thick cyan+diamond core
        for (int k = 0; k <= elbowSteps; k++) {
            int u = uRail + k;
            int v = (vBar + elbowSteps) - k;
            // 1px dark outer backing pixels
            fillPixelRect(context, ax, ay, sx, sy, u - 1, v, 1, 1, shadowCol);
            fillPixelRect(context, ax, ay, sx, sy, u, v - 1, 1, 1, shadowCol);
            // Outer prismarine/cyan pixel + inner diamond bright highlight pixel
            fillPixelRect(context, ax, ay, sx, sy, u, v, 1, 1, beamCol);
            fillPixelRect(context, ax, ay, sx, sy, u + 1, v, 1, 1, coreCol);
            fillPixelRect(context, ax, ay, sx, sy, u, v + 1, 1, 1, k < elbowSteps ? beamCol : coreCol);
        }
        fillPixelRect(context, ax, ay, sx, sy, uRail + elbowSteps, vBar + 2, 1, 1, shadowCol);

        int uSeg1Start = uRail + elbowSteps + 1;
        int uSeg1End = Math.max(uSeg1Start + 8, Math.round(33.0f * scale));
        int uBridgeEnd = Math.max(uSeg1End + 6, Math.round(45.0f * scale));
        int uSeg2End = Math.max(uBridgeEnd + 10, Math.round(71.0f * scale));

        // 3. Horizontal Segment 1: 2px thick pixel bar with dark outline pixels
        fillPixelRect(context, ax, ay, sx, sy, uSeg1Start, vBar - 1, uSeg1End - uSeg1Start, 1, shadowCol);
        fillPixelRect(context, ax, ay, sx, sy, uSeg1Start, vBar, uSeg1End - uSeg1Start, 1, beamCol);
        fillPixelRect(context, ax, ay, sx, sy, uSeg1Start, vBar + 1, uSeg1End - uSeg1Start, 1, coreCol);
        fillPixelRect(context, ax, ay, sx, sy, uSeg1Start, vBar + 2, uSeg1End - uSeg1Start, 1, shadowCol);

        // 4. Stepped-down 1px thin pixel bridge
        fillPixelRect(context, ax, ay, sx, sy, uSeg1End, vBar - 1, uBridgeEnd - uSeg1End, 1, shadowCol);
        fillPixelRect(context, ax, ay, sx, sy, uSeg1End, vBar, uBridgeEnd - uSeg1End, 1, railCol);
        fillPixelRect(context, ax, ay, sx, sy, uSeg1End, vBar + 1, uBridgeEnd - uSeg1End, 1, shadowCol);

        // 5. Horizontal Segment 2: 2px thick pixel bar with 1px stepped chamfer end caps
        int seg2Len = uSeg2End - uBridgeEnd;
        fillPixelRect(context, ax, ay, sx, sy, uBridgeEnd, vBar - 1, seg2Len, 1, shadowTailCol);
        fillPixelRect(context, ax, ay, sx, sy, uBridgeEnd + 1, vBar, Math.max(1, seg2Len - 2), 1, withAlpha(beamCol, 0.95f));
        fillPixelRect(context, ax, ay, sx, sy, uBridgeEnd, vBar + 1, seg2Len, 1, withAlpha(coreCol, 0.95f));
        fillPixelRect(context, ax, ay, sx, sy, uBridgeEnd, vBar + 2, seg2Len, 1, shadowTailCol);

        // 6. Trailing 1px stub & stepped 45-degree edge drop-off pixels
        int uDropStart = uSeg2End + 1;
        fillPixelRect(context, ax, ay, sx, sy, uDropStart, vBar, 3, 1, tailCol);
        int dropSteps = Math.max(3, vBar - 2);
        for (int k = 0; k < dropSteps; k++) {
            int u = uDropStart + 3 + k;
            int v = vBar - 1 - k;
            float fade = 1.0f - (k / (float) dropSteps);
            fillPixelRect(context, ax, ay, sx, sy, u, v, 1, 1, withAlpha(tailCol, fade));
        }

        // 7. Inner parallel 1px pixel chamfer echo (~5px inside outer bend)
        if (drawInner) {
            int uInner = Math.max(uRail + 5, Math.round(12.0f * scale));
            int vInner = Math.max(vBar + 4, Math.round(12.0f * scale));
            int innerChamfer = Math.max(3, Math.round(5.0f * scale));
            int vTop = vInner + innerChamfer;
            int vertEnd = vTop + Math.max(5, Math.round(8.0f * scale));

            for (int v = vertEnd; v >= vTop + 1; v--) {
                boolean tip = v > vertEnd - 3;
                if (!tip || (v & 1) == 0) {
                    fillPixelRect(context, ax, ay, sx, sy, uInner, v, 1, 1, tip ? innerDimCol : innerCol);
                }
            }
            for (int k = 0; k <= innerChamfer; k++) {
                fillPixelRect(context, ax, ay, sx, sy, uInner + k, vTop - k, 1, 1, innerCol);
            }
            int horizStart = uInner + innerChamfer + 1;
            int horizSolidEnd = horizStart + Math.max(12, Math.round(22.0f * scale));
            fillPixelRect(context, ax, ay, sx, sy, horizStart, vInner, horizSolidEnd - horizStart, 1, innerCol);
            for (int d = 1; d <= 5; d += 2) {
                fillPixelRect(context, ax, ay, sx, sy, horizSolidEnd + d, vInner, 1, 1, innerDimCol);
            }
        }
    }

    private static void fillPixelRect(
            DrawContext context,
            int ax,
            int ay,
            int sx,
            int sy,
            int u,
            int v,
            int w,
            int h,
            int color
    ) {
        int scaled = hudColor(color);
        if (w <= 0 || h <= 0 || ((scaled >>> 24) & 0xFF) == 0) {
            return;
        }
        int x0 = sx > 0 ? ax + u : ax - (u + w);
        int x1 = sx > 0 ? ax + u + w : ax - u;
        int y0 = sy > 0 ? ay + v : ay - (v + h);
        int y1 = sy > 0 ? ay + v + h : ay - v;
        context.fill(x0, y0, x1, y1, scaled);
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
        int scaled = hudColor(color);
        int x0 = cx - spread;
        int x1 = cx + spread;
        int y0 = cy - spread;
        int y1 = cy + spread;

        // Top-left
        context.fill(x0, y0, x0 + armLength, y0 + 1, scaled);
        context.fill(x0, y0, x0 + 1, y0 + armLength, scaled);

        // Top-right
        context.fill(x1 - armLength + 1, y0, x1 + 1, y0 + 1, scaled);
        context.fill(x1, y0, x1 + 1, y0 + armLength, scaled);

        // Bottom-left
        context.fill(x0, y1, x0 + armLength, y1 + 1, scaled);
        context.fill(x0, y1 - armLength + 1, x0 + 1, y1 + 1, scaled);

        // Bottom-right
        context.fill(x1 - armLength + 1, y1, x1 + 1, y1 + 1, scaled);
        context.fill(x1, y1 - armLength + 1, x1 + 1, y1 + 1, scaled);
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
            context.fill(2, railY, 4, railY + railH, hudColor(railColor));
            context.fill(width - 4, railY, width - 2, railY + railH, hudColor(railColor));

            // Lightweight traveling scan tick along left/right margins
            float sweep = (now % 1400L) / 1400.0f;
            int sweepY = Math.round(14 + sweep * (height - 28));
            context.fill(2, sweepY, 10, sweepY + 1, hudColor(accentColor));
            context.fill(width - 10, height - sweepY, width - 2, height - sweepY + 1, hudColor(accentColor));

            drawThickLine(context, 4, 18, 18, 4, 1.5f, railColor);
            drawThickLine(context, width - 18, 4, width - 4, 18, 1.5f, railColor);
            drawThickLine(context, 4, height - 18, 18, height - 4, 1.5f, railColor);
            drawThickLine(context, width - 18, height - 4, width - 4, height - 18, 1.5f, railColor);
        }

        if (outOfRange) {
            boolean blink = (now / 260L) % 2L == 0L;
            int warnCol = withAlpha(COLOR_AMBER, blink ? 0.78f : 0.32f);
            context.fill(width / 2 - 44, 2, width / 2 + 44, 4, hudColor(warnCol));
            drawThickLine(context, 6, 26, 26, 6, 1.5f, warnCol);
            drawThickLine(context, width - 26, 6, width - 6, 26, 1.5f, warnCol);
        }

        if (bodyAttackTicks > 0) {
            boolean flash = (bodyAttackTicks % 10) < 5;
            int alertCol = withAlpha(COLOR_RED_ALERT, flash ? 0.88f : 0.35f);
            int innerCol = withAlpha(COLOR_RED_ALERT, flash ? 0.30f : 0.12f);

            // Sharp crimson margin chevrons & rails (no center-obscuring solid frame)
            context.fill(0, 24, 3, height - 24, hudColor(alertCol));
            context.fill(width - 3, 24, width, height - 24, hudColor(alertCol));
            context.fill(3, 24, 5, height - 24, hudColor(innerCol));
            context.fill(width - 5, 24, width - 3, height - 24, hudColor(innerCol));

            drawThickLine(context, 2, 24, 24, 2, 2.0f, alertCol);
            drawThickLine(context, width - 24, 2, width - 2, 24, 2.0f, alertCol);
            drawThickLine(context, 2, height - 24, 24, height - 2, 2.0f, alertCol);
            drawThickLine(context, width - 24, height - 2, width - 2, height - 24, 2.0f, alertCol);
        }
    }
}
