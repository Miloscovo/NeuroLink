package com.neurolink.client.hud;

import com.neurolink.client.ClientSpatialImprintHandler;
import com.neurolink.client.ClientVirtualSpaceState;
import com.neurolink.logic.KeybindLabelFormatter;
import com.neurolink.logic.SpatialImprintRules;
import com.neurolink.logic.SpatialImprintRules.SelectionBox;
import com.neurolink.logic.SpatialImprintRules.SelectionCheck;
import com.neurolink.logic.VirtualSpaceInteractionRules.BuildBounds;
import com.neurolink.logic.VirtualSpaceInteractionRules.ResizeFace;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

import java.util.Locale;

/**
 * Renders a compact AR telemetry pill cleanly beneath the crosshair during Spatial Imprint
 * corner selection, showing real-time target distance, ΔX×ΔY×ΔZ dimensions, tier bound
 * warnings, and contextual scroll/undo/confirm key prompts.
 */
public final class SpatialSelectionHudRenderer {
    private static final float TEXT_SCALE = 0.78f;

    private SpatialSelectionHudRenderer() {
    }

    public static boolean isPillVisible(MinecraftClient client) {
        if (client == null || client.player == null || client.world == null || client.options.debugEnabled) {
            return false;
        }
        if (ClientSpatialImprintHandler.isResizeModeActive(client)) {
            return true;
        }
        return ClientSpatialImprintHandler.isScannerEditActive(client)
                && ClientSpatialImprintHandler.getPreviewBox() != null;
    }

    public static void render(
            DrawContext context,
            MinecraftClient client,
            TextRenderer tr,
            int width,
            int height
    ) {
        if (!isPillVisible(client)) {
            return;
        }
        if (ClientSpatialImprintHandler.isResizeModeActive(client)) {
            renderResizePill(context, tr, width, height);
            return;
        }
        SelectionBox box = ClientSpatialImprintHandler.getPreviewBox();
        if (box == null) {
            return;
        }

        BlockPos p2Locked = ClientSpatialImprintHandler.getCornerP2();
        boolean inAir = p2Locked == null && ClientSpatialImprintHandler.isLiveAimedInAir();
        SelectionCheck check = ClientSpatialImprintHandler.getPreviewValidationCheck(client);
        boolean valid = check == SelectionCheck.VALID;
        double distMeters = ClientSpatialImprintHandler.getCurrentTargetDistanceMeters(client);
        int tier = ClientSpatialImprintHandler.getActiveInterfaceTier(client);

        String distStr = inAir
                ? Long.toString(Math.round(distMeters))
                : String.format(Locale.ROOT, "%.1f", distMeters);

        Text line1;
        if (p2Locked != null) {
            line1 = Text.translatable(
                    "hud.neurolink.imprint_crosshair_locked",
                    distStr, box.width(), box.height(), box.depth()
            );
        } else if (inAir) {
            line1 = Text.translatable(
                    "hud.neurolink.imprint_crosshair_air",
                    distStr, box.width(), box.height(), box.depth()
            );
        } else {
            line1 = Text.translatable(
                    "hud.neurolink.imprint_crosshair_block",
                    distStr, box.width(), box.height(), box.depth()
            );
        }

        String useKey = KeybindLabelFormatter.getUseKeyLabel();
        String sneakUseCombo = KeybindLabelFormatter.getSneakUseComboLabel();
        String undoCombo = KeybindLabelFormatter.getSneakAttackComboLabel();
        Text line2;
        int line2Color;
        if (check == SelectionCheck.EDGE_TOO_LONG) {
            line2 = Text.translatable(
                    "hud.neurolink.imprint_crosshair_err_edge",
                    box.maxEdge(),
                    SpatialImprintRules.maxEdgeForTier(tier)
            );
            line2Color = ArDrawHelper.COLOR_RED_ALERT;
        } else if (check == SelectionCheck.VOLUME_TOO_LARGE) {
            line2 = Text.translatable(
                    "hud.neurolink.imprint_crosshair_err_vol",
                    box.volume(),
                    SpatialImprintRules.maxVolumeForTier(tier)
            );
            line2Color = ArDrawHelper.COLOR_RED_ALERT;
        } else if (p2Locked != null) {
            line2 = Text.translatable("hud.neurolink.imprint_crosshair_hint_locked", sneakUseCombo, useKey, undoCombo);
            line2Color = ArDrawHelper.COLOR_CYAN_SOFT;
        } else if (inAir) {
            line2 = Text.translatable("hud.neurolink.imprint_crosshair_hint_air", useKey, undoCombo);
            line2Color = ArDrawHelper.COLOR_CYAN_SOFT;
        } else {
            line2 = Text.translatable("hud.neurolink.imprint_crosshair_hint_block", useKey, undoCombo);
            line2Color = ArDrawHelper.COLOR_CYAN_SOFT;
        }

        int line1Color;
        int borderColor;
        if (!valid) {
            line1Color = ArDrawHelper.COLOR_RED_ALERT;
            borderColor = ArDrawHelper.COLOR_RED_ALERT;
        } else if (p2Locked != null) {
            line1Color = ArDrawHelper.COLOR_AMETHYST_BRIGHT;
            borderColor = ArDrawHelper.COLOR_AMETHYST_BRIGHT;
        } else if (inAir) {
            line1Color = ArDrawHelper.COLOR_TEXT_MAIN;
            borderColor = ArDrawHelper.COLOR_AMETHYST;
        } else {
            line1Color = ArDrawHelper.COLOR_TEXT_MAIN;
            borderColor = ArDrawHelper.COLOR_CYAN;
        }

        int w1 = Math.round(tr.getWidth(line1) * TEXT_SCALE);
        int w2 = Math.round(tr.getWidth(line2) * TEXT_SCALE);
        int panelW = Math.max(98, Math.max(w1, w2) + 14);
        int panelH = 22;
        int cx = width / 2;
        int panelX = Math.max(4, Math.min(width - panelW - 4, cx - panelW / 2));
        int panelY = Math.min(height - panelH - 4, height / 2 + 16);

        ArDrawHelper.drawPixelChamferedPanel(
                context,
                panelX,
                panelY,
                panelW,
                panelH,
                3,
                0,
                3,
                0,
                ArDrawHelper.COLOR_BG_DEEP,
                borderColor
        );

        float text1X = panelX + (panelW - w1) * 0.5f;
        float text2X = panelX + (panelW - w2) * 0.5f;
        ArDrawHelper.drawScaledText(context, tr, line1, text1X, panelY + 3.0f, TEXT_SCALE, line1Color);
        ArDrawHelper.drawScaledText(context, tr, line2, text2X, panelY + 12.0f, TEXT_SCALE, line2Color);
    }

    private static void renderResizePill(DrawContext context, TextRenderer tr, int width, int height) {
        BuildBounds preview = ClientSpatialImprintHandler.getResizePreviewBounds();
        ResizeFace face = ClientSpatialImprintHandler.getResizeSelectedFace();
        if (preview == null || face == null) {
            return;
        }
        BuildBounds current = ClientVirtualSpaceState.getActiveBuildBounds();
        boolean changed = current != null && !current.equals(preview);
        Text faceText = Text.translatable("hud.neurolink.resize_face." + face.langKeySuffix());
        Text line1 = Text.translatable(
                "hud.neurolink.resize_crosshair_title",
                faceText, preview.width(), preview.height(), preview.depth()
        );
        Text line2 = Text.translatable(
                "hud.neurolink.resize_crosshair_hint",
                KeybindLabelFormatter.getUseKeyLabel(),
                KeybindLabelFormatter.getAttackKeyLabel()
        );

        int line1Color = changed ? ArDrawHelper.COLOR_AMETHYST_BRIGHT : ArDrawHelper.COLOR_TEXT_MAIN;
        int borderColor = changed ? ArDrawHelper.COLOR_AMETHYST_BRIGHT : ArDrawHelper.COLOR_CYAN;

        int w1 = Math.round(tr.getWidth(line1) * TEXT_SCALE);
        int w2 = Math.round(tr.getWidth(line2) * TEXT_SCALE);
        int panelW = Math.max(104, Math.max(w1, w2) + 14);
        int panelH = 22;
        int cx = width / 2;
        int panelX = Math.max(4, Math.min(width - panelW - 4, cx - panelW / 2));
        int panelY = Math.min(height - panelH - 4, height / 2 + 16);

        ArDrawHelper.drawPixelChamferedPanel(
                context, panelX, panelY, panelW, panelH,
                3, 0, 3, 0,
                ArDrawHelper.COLOR_BG_DEEP, borderColor
        );
        ArDrawHelper.drawScaledText(context, tr, line1, panelX + (panelW - w1) * 0.5f, panelY + 3.0f, TEXT_SCALE, line1Color);
        ArDrawHelper.drawScaledText(context, tr, line2, panelX + (panelW - w2) * 0.5f, panelY + 12.0f, TEXT_SCALE, ArDrawHelper.COLOR_CYAN_SOFT);
    }
}
