package com.neurolink.client.screen.config;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.math.MathHelper;

/**
 * Crisp integer-pixel AR chamfer drawing utilities for NeuroLink configuration screens.
 * Intentionally ignores {@code client.hudOpacity} so settings remain fully legible at low HUD opacity.
 */
public final class ConfigUiDraw {
    public static final int COLOR_BG_OUTER = 0xD8081117;
    public static final int COLOR_BG_PANEL = 0xEA0C161D;
    public static final int COLOR_BG_HEADER = 0xCC10222C;
    public static final int COLOR_BG_ROW = 0x99101C24;
    public static final int COLOR_BG_ROW_HOVER = 0xCC152833;
    public static final int COLOR_BG_BANNER_WARN = 0x883B2406;
    public static final int COLOR_BG_BANNER_ERROR = 0x99421014;
    public static final int COLOR_BG_BANNER_OK = 0x77103025;

    public static final int COLOR_CYAN = 0xFF2CE6D8;
    public static final int COLOR_CYAN_DIM = 0xFF1B5B63;
    public static final int COLOR_CYAN_SOFT = 0xFF8BE8E5;
    public static final int COLOR_BORDER_IDLE = 0xFF1B3440;
    public static final int COLOR_TEXT_MAIN = 0xFFE6FAFF;
    public static final int COLOR_TEXT_MUTED = 0xFF8EA3AE;
    public static final int COLOR_AMBER = 0xFFF5B041;
    public static final int COLOR_RED = 0xFFFF5555;
    public static final int COLOR_GREEN = 0xFF5FE89D;
    public static final int COLOR_TRACK = 0xFF14242E;

    private ConfigUiDraw() {
    }

    public static void drawChamferedPanel(
            DrawContext context,
            int x,
            int y,
            int w,
            int h,
            int cut,
            int fillColor,
            int borderColor
    ) {
        drawChamferedPanel(context, x, y, w, h, cut, cut, cut, cut, fillColor, borderColor);
    }

    public static void drawChamferedPanel(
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

        for (int row = 0; row < h; row++) {
            int leftTrim = row < tl ? (tl - row) : (row >= h - bl ? bl - (h - 1 - row) : 0);
            int rightTrim = row < tr ? (tr - row) : (row >= h - br ? br - (h - 1 - row) : 0);
            int rowStart = x + leftTrim;
            int rowEnd = x + w - rightTrim;
            if (rowEnd <= rowStart) {
                continue;
            }
            if (row == 0 || row == h - 1) {
                context.fill(rowStart, y + row, rowEnd, y + row + 1, borderColor);
            } else {
                context.fill(rowStart, y + row, rowStart + 1, y + row + 1, borderColor);
                if (rowEnd - rowStart > 2) {
                    context.fill(rowStart + 1, y + row, rowEnd - 1, y + row + 1, fillColor);
                }
                if (rowEnd - rowStart >= 2) {
                    context.fill(rowEnd - 1, y + row, rowEnd, y + row + 1, borderColor);
                }
            }
        }
    }

    public static void drawCornerTicks(DrawContext context, int x, int y, int w, int h, int len, int color) {
        int l = Math.max(3, Math.min(len, Math.min(w, h) / 4));
        // Top-left & top-right accent bars
        context.fill(x + 6, y, x + 6 + l, y + 1, color);
        context.fill(x + w - 6 - l, y, x + w - 6, y + 1, color);
        // Bottom-left & bottom-right accent bars
        context.fill(x + 6, y + h - 1, x + 6 + l, y + h, color);
        context.fill(x + w - 6 - l, y + h - 1, x + w - 6, y + h, color);
    }

    public static void drawScrollbar(
            DrawContext context,
            int trackX,
            int trackY,
            int trackH,
            int totalItems,
            int visibleItems,
            int topIndex
    ) {
        if (totalItems <= visibleItems || trackH <= 4) {
            return;
        }
        context.fill(trackX, trackY, trackX + 3, trackY + trackH, COLOR_TRACK);
        int maxTop = Math.max(1, totalItems - visibleItems);
        int thumbH = Math.max(16, Math.round(trackH * (visibleItems / (float) totalItems)));
        int thumbTravel = Math.max(0, trackH - thumbH);
        int thumbY = trackY + Math.round(thumbTravel * (topIndex / (float) maxTop));
        context.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, COLOR_CYAN);
    }
}
