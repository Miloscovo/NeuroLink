package com.neurolink.client.hud;

import com.neurolink.client.ClientStealthState;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.ConsciousnessStealthRules;
import com.neurolink.logic.KeybindLabelFormatter;
import com.neurolink.logic.NeuralEnergyRules;
import com.neurolink.logic.NeuralHudMath;
import com.neurolink.logic.NeuralHudMath.SignalQuality;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Dual-zone Tactical AR Cockpit for Consciousness Stealth sandbox scouting, matching
 * {@link ProjectionCockpitRenderer}'s chamfered panels, segmented gauges, bearing compass,
 * signal link bars, and bottom command dock while respecting {@code hudOpacity}.
 */
public final class StealthCockpitRenderer {
    private static final float SCALE = 0.78f;

    private StealthCockpitRenderer() {
    }

    public static void render(
            GuiGraphics context,
            Minecraft client,
            Font tr,
            ItemStack equipped,
            int width,
            int height,
            boolean stealthing,
            boolean playingBack,
            float overload,
            float animProgress
    ) {
        if (client.player == null) {
            return;
        }
        if (playingBack) {
            renderPlaybackBanner(context, tr, width, height);
            return;
        }
        if (!stealthing) {
            return;
        }

        Vec3 originPos = ClientStealthState.getOriginPos();
        Vec3 playerPos = client.player.position();
        double distance = playerPos.distanceTo(originPos);
        double maxRange = Math.max(1.0, ClientStealthState.getMaxRange());
        float signalRatio = (float) ConsciousnessStealthRules.computeSignalRatio(distance, maxRange);
        String keyLabel = KeybindLabelFormatter.getConsciousnessStealthKeyLabel();

        renderTopTelemetryBar(context, client, tr, originPos, playerPos, distance, overload, signalRatio, width, animProgress);
        renderBottomCommandDock(context, tr, equipped, keyLabel, width, height, animProgress);
        renderOutOfRangeAlert(context, tr, distance > maxRange, width);
    }

    private static void renderPlaybackBanner(GuiGraphics context, Font tr, int width, int height) {
        // Ultra-subtle cyan scanlines during the 450ms reverse playback
        int step = 5;
        int shift = (int) ((System.currentTimeMillis() / 16L) % step);
        int scanColor = ArDrawHelper.hudColor(0x182CE6D8);
        for (int y = shift; y < height; y += step) {
            context.fill(0, y, width, y + 1, scanColor);
        }

        int panelW = Math.min(216, width - 28);
        int panelH = 26;
        int px = (width - panelW) / 2;
        int py = 10;
        ArDrawHelper.drawChamferedPanel(
                context, px, py, panelW, panelH,
                6, 6, 4, 4,
                ArDrawHelper.COLOR_BG_DEEP,
                ArDrawHelper.COLOR_AMETHYST_BRIGHT
        );
        context.fill(px + 6, py + 1, px + panelW - 6, py + 2, ArDrawHelper.hudColor(ArDrawHelper.COLOR_CYAN));

        Component label = Component.translatable("hud.neurolink.stealth_playback");
        float fit = ArDrawHelper.computeFittedScale(tr, label, panelW - 16.0f, SCALE);
        int tw = Math.round(tr.width(label) * fit);
        ArDrawHelper.drawScaledText(
                context, tr, label,
                px + (panelW - tw) * 0.5f, py + 5.5f + (SCALE - fit) * 4.0f,
                fit, ArDrawHelper.COLOR_AMETHYST_BRIGHT
        );

        float p = ClientStealthState.getPlaybackProgress();
        int segs = 12;
        int active = NeuralHudMath.computeActiveSegments(1.0f - p, segs);
        ArDrawHelper.drawSegmentedBar(
                context, px + 8, py + 17, panelW - 16, 4,
                segs, active, ArDrawHelper.COLOR_CYAN, ArDrawHelper.COLOR_SEG_EMPTY
        );
    }

    private static void renderTopTelemetryBar(
            GuiGraphics context,
            Minecraft client,
            Font tr,
            Vec3 originPos,
            Vec3 playerPos,
            double distance,
            float overload,
            float signalRatio,
            int width,
            float animProgress
    ) {
        int panelW = Math.min(248, width - 24);
        int panelH = 38;
        int px = (width - panelW) / 2;
        int py = 8;

        boolean animating = animProgress < 0.999f;
        if (animating) {
            int half = Math.max(12, Math.round((panelW * 0.5f) * animProgress));
            context.enableScissor(width / 2 - half, py - 1, width / 2 + half, py + panelH + 2);
        }

        try {
            int olColor = overload >= 75.0f
                    ? ArDrawHelper.COLOR_RED_ALERT
                    : (overload >= 50.0f ? ArDrawHelper.COLOR_AMBER : ArDrawHelper.COLOR_AMETHYST_BRIGHT);

            ArDrawHelper.drawChamferedPanel(
                    context, px, py, panelW, panelH,
                    6, 6, 4, 4,
                    ArDrawHelper.COLOR_BG_DEEP,
                    ArDrawHelper.COLOR_CYAN_DIM
            );
            context.fill(px + 6, py + 1, px + panelW - 6, py + 2, ArDrawHelper.hudColor(ArDrawHelper.COLOR_CYAN));

            // Row 1 Left: pure title vertically centered in the upper row (no duration limit)
            Component titleText = Component.translatable("hud.neurolink.stealth_title");
            ArDrawHelper.drawScaledTextFitted(context, tr, titleText, px + 8, py + 7.5f, panelW / 2 - 14.0f, SCALE, ArDrawHelper.COLOR_TEXT_MAIN);

            // Row 1 Right: Overload % + 10-segment bar
            Component olText = Component.translatable("hud.neurolink.overload", Math.round(overload));
            int olW = Math.round(tr.width(olText) * SCALE);
            ArDrawHelper.drawScaledText(context, tr, olText, px + panelW - olW - 8, py + 5.0f, SCALE, olColor);
            int olBarX = px + panelW / 2 + 6;
            int olBarW = panelW / 2 - 14;
            ArDrawHelper.drawSegmentedBar(
                    context, olBarX, py + 14, olBarW, 3,
                    10, NeuralHudMath.computeActiveSegments(overload / 100.0f, 10),
                    olColor, ArDrawHelper.COLOR_SEG_EMPTY
            );

            // Divider
            context.fill(px + 8, py + 20, px + panelW - 8, py + 21, ArDrawHelper.hudColor(0x332CE6D8));

            // Row 2 Left: Body bearing compass track + distance
            float yaw = client.player.getYRot();
            double bearingDeg = NeuralHudMath.computeRelativeBearingDegrees(playerPos, yaw, originPos);
            float compassOffset = NeuralHudMath.computeCompassOffset(bearingDeg);
            boolean behind = Math.abs(bearingDeg) > 90.0;
            int distMeters = (int) Math.round(distance);

            int trackX = px + 8;
            int trackY = py + 27;
            int trackW = 56;
            context.fill(trackX, trackY, trackX + trackW, trackY + 1, ArDrawHelper.hudColor(ArDrawHelper.COLOR_CYAN_DIM));
            int centerTick = trackX + trackW / 2;
            context.fill(centerTick, trackY - 2, centerTick + 1, trackY + 3, ArDrawHelper.hudColor(0x778BE8E5));
            int markerX = centerTick + Math.round(compassOffset * (trackW * 0.5f - 2.0f));
            int markerCol = behind ? ArDrawHelper.COLOR_AMBER : ArDrawHelper.COLOR_CYAN;
            context.fill(markerX - 1, trackY - 2, markerX + 2, trackY + 2, ArDrawHelper.hudColor(markerCol));

            Component distText = Component.translatable("hud.neurolink.cockpit.body_dist", distMeters);
            ArDrawHelper.drawScaledText(context, tr, distText, trackX + trackW + 5, py + 24.5f, SCALE, ArDrawHelper.COLOR_CYAN_SOFT);

            // Row 2 Right: Signal link % + 5-bar stepped signal indicator
            SignalQuality quality = NeuralHudMath.classifySignalQuality(signalRatio);
            int sigColor = switch (quality) {
                case NORMAL -> ArDrawHelper.COLOR_CYAN;
                case WARNING -> ArDrawHelper.COLOR_AMBER;
                case CRITICAL -> ArDrawHelper.COLOR_RED_ALERT;
            };
            int linkPct = NeuralHudMath.computeSignalStrengthPercent(signalRatio);
            Component sigText = Component.translatable("hud.neurolink.cockpit.signal", linkPct);
            int sigW = Math.round(tr.width(sigText) * SCALE);
            int barsTotalW = 24;
            int barsX = px + panelW - barsTotalW - 8;
            ArDrawHelper.drawScaledText(context, tr, sigText, barsX - sigW - 5, py + 24.5f, SCALE, sigColor);

            int activeSignalBars = NeuralHudMath.computeSignalBarCount(signalRatio);
            for (int b = 0; b < 5; b++) {
                int bx = barsX + b * 5;
                int bh = 2 + b * 2;
                int by = py + 32 - bh;
                context.fill(bx, by, bx + 3, py + 32, ArDrawHelper.hudColor(b < activeSignalBars ? sigColor : ArDrawHelper.COLOR_SEG_EMPTY));
            }
        } finally {
            if (animating) {
                context.disableScissor();
            }
        }
    }

    private static void renderBottomCommandDock(
            GuiGraphics context,
            Font tr,
            ItemStack equipped,
            String keyLabel,
            int width,
            int height,
            float animProgress
    ) {
        int dockW = Math.min(214, width - 20);
        int dockH = 26;
        int dx = (width - dockW) / 2;
        int dy = height - 34;

        boolean animating = animProgress < 0.999f;
        if (animating) {
            int half = Math.max(14, Math.round((dockW * 0.5f) * animProgress));
            context.enableScissor(width / 2 - half, dy - 1, width / 2 + half, dy + dockH + 2);
        }

        try {
            ArDrawHelper.drawChamferedPanel(
                    context, dx, dy, dockW, dockH,
                    5, 5, 5, 5,
                    ArDrawHelper.COLOR_BG_DEEP,
                    ArDrawHelper.COLOR_CYAN_DIM
            );
            context.fill(dx + 5, dy + dockH - 2, dx + dockW - 5, dy + dockH - 1, ArDrawHelper.hudColor(ArDrawHelper.COLOR_CYAN));

            // Left zone (~38%): Return key badge
            int leftW = Math.round(dockW * 0.38f);
            Component returnText = Component.translatable("hud.neurolink.stealth_return", keyLabel);
            float fit = ArDrawHelper.computeFittedScale(tr, returnText, leftW - 10.0f, SCALE);
            int rw = Math.round(tr.width(returnText) * fit);
            int rx = dx + Math.max(5, (leftW - rw) / 2);
            ArDrawHelper.drawScaledText(
                    context, tr, returnText, rx, dy + 9.0f + (SCALE - fit) * 4.0f,
                    fit, ArDrawHelper.COLOR_CYAN
            );

            // Divider
            int divX = dx + leftW;
            context.fill(divX, dy + 5, divX + 1, dy + dockH - 5, ArDrawHelper.hudColor(0x552CE6D8));

            // Right zone (~62%): Interface battery
            if (!equipped.isEmpty() && equipped.getItem() instanceof NeuralInterfaceItem iface) {
                int energy = NeuralInterfaceItem.getEnergy(equipped);
                int maxEnergy = iface.getMaxEnergy();
                int eCol = NeuralEnergyRules.computeEnergyColorArgb(energy, maxEnergy);
                Component eText = Component.translatable("hud.neurolink.energy", energy, maxEnergy);
                int rightX = divX + 8;
                int rightW = dx + dockW - rightX - 8;
                ArDrawHelper.drawScaledTextFitted(context, tr, eText, rightX, dy + 4.5f, rightW, SCALE, eCol);
                ArDrawHelper.drawSegmentedBar(
                        context, rightX, dy + 15, rightW, 4,
                        10, NeuralHudMath.computeActiveSegments(NeuralEnergyRules.computeEnergyRatio(energy, maxEnergy), 10),
                        eCol, ArDrawHelper.COLOR_SEG_EMPTY
                );
            }
        } finally {
            if (animating) {
                context.disableScissor();
            }
        }
    }

    private static void renderOutOfRangeAlert(GuiGraphics context, Font tr, boolean outOfRange, int width) {
        if (!outOfRange) {
            return;
        }
        boolean blink = (System.currentTimeMillis() / 260L) % 2L == 0L;
        Component sigWarn = Component.translatable("hud.neurolink.cockpit.signal_lost");
        int sw = Math.round(tr.width(sigWarn) * SCALE) + 16;
        int sx = (width - sw) / 2;
        int fill = blink ? 0xCC4A2C08 : 0xAA291805;
        ArDrawHelper.drawChamferedPanel(context, sx, 50, sw, 14, 4, 4, 4, 4, fill, ArDrawHelper.COLOR_AMBER);
        ArDrawHelper.drawScaledText(context, tr, sigWarn, sx + 8, 54.0f, SCALE, ArDrawHelper.COLOR_AMBER);
    }
}
