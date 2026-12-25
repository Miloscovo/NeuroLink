package com.neurolink.client.hud;

import com.neurolink.client.ClientOperationHandler;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.entity.TelekineticToolEntity;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.KeybindLabelFormatter;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.NeuralEnergyRules;
import com.neurolink.logic.TelekineticOperationConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/**
 * Renders the top-left Tactical AR telemetry module and active Telekinetic Tool sub-panel.
 * Displays the equipped interface name with a green connection status indicator, energy telemetry,
 * optional Telekinetic Tool status, and folds automatically when the vanilla F3 debug screen is open.
 */
public final class LeftTelemetryPanelRenderer {
    private static final float TEXT_SCALE = 0.78f;
    private static final float SUB_TEXT_SCALE = 0.72f;
    private static final int PANEL_X = 12;
    private static final int PANEL_Y = 12;
    private static final float DOT_RADIUS = 1.9f;

    private LeftTelemetryPanelRenderer() {
    }

    public static void render(
            GuiGraphics context,
            Minecraft client,
            Font tr,
            PlayerNeuralComponent comp,
            ItemStack equipped,
            NeuralInterfaceItem iface,
            float bootProgress
    ) {
        if (client.options.renderDebug || client.player == null) {
            return;
        }

        int energy = NeuralInterfaceItem.getEnergy(equipped);
        int maxEnergy = iface.getMaxEnergy();
        int energyColor = resolveEnergyColor(energy, maxEnergy);
        int pct = maxEnergy > 0 ? Math.round(100.0f * energy / (float) maxEnergy) : 0;
        String pctStr = pct + "%";

        Component connectedText = Component.translatable("hud.neurolink.connected");
        Component energyText = Component.translatable("hud.neurolink.energy", energy, maxEnergy);

        int nameW = Math.round(tr.width(equipped.getHoverName()) * TEXT_SCALE);
        int connW = Math.round(tr.width(connectedText) * SUB_TEXT_SCALE);
        int headerW = 7 + nameW + 6 + 4 + 3 + connW + 6;
        int energyW = 6 + Math.round(tr.width(energyText) * SUB_TEXT_SCALE)
                + 8 + Math.round(tr.width(pctStr) * SUB_TEXT_SCALE) + 6;

        int maxRowW = Math.max(headerW, energyW);

        boolean hasRemoteWorkChip = NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_WORK);
        boolean hasActiveTool = comp.hasActiveTool() && !comp.getActiveToolStack().isEmpty();
        ItemStack mainHand = client.player.getMainHandItem();
        boolean hasStandbyTool = !hasActiveTool
                && hasRemoteWorkChip
                && TelekineticOperationConstants.isSupportedTool(mainHand);
        String sneakAbilityCombo = (hasActiveTool || hasStandbyTool)
                ? KeybindLabelFormatter.getSneakAbilityComboLabel()
                : null;
        ItemStack toolStack = hasActiveTool ? comp.getActiveToolStack() : (hasStandbyTool ? mainHand : ItemStack.EMPTY);
        float toolOverload = hasActiveTool ? ClientOperationHandler.getOperationOverload() : 0.0f;
        Component toolRecallText = null;
        Component toolMetaText = null;
        Component standbyStatusText = null;
        Component standbyDeployText = null;
        int toolDist = 0;

        if (hasActiveTool) {
            String durStr = toolStack.isDamageableItem()
                    ? String.valueOf(Math.max(0, toolStack.getMaxDamage() - toolStack.getDamageValue()))
                    : "∞";
            TelekineticToolEntity liveTool = ClientOperationHandler.findClientToolEntity(client, comp);
            toolDist = liveTool != null ? (int) Math.round(client.player.getEyePosition().distanceTo(liveTool.position())) : 0;
            toolRecallText = Component.translatable("hud.neurolink.operation_recall_hint", sneakAbilityCombo);
            toolMetaText = Component.translatable("hud.neurolink.operation_meta", durStr, toolDist, Math.round(toolOverload));

            int toolRow1W = 17 + Math.round(tr.width(toolStack.getHoverName()) * SUB_TEXT_SCALE)
                    + 8 + Math.round(tr.width(toolRecallText) * SUB_TEXT_SCALE) + 6;
            int toolRow2W = 6 + Math.round(tr.width(toolMetaText) * SUB_TEXT_SCALE) + 6;
            maxRowW = Math.max(maxRowW, Math.max(toolRow1W, toolRow2W));
        } else if (hasStandbyTool) {
            standbyStatusText = Component.translatable("hud.neurolink.operation_undeployed");
            standbyDeployText = Component.translatable("hud.neurolink.operation_standby_hint", sneakAbilityCombo);
            int standbyRowW = 17 + Math.round(tr.width(standbyStatusText) * SUB_TEXT_SCALE)
                    + 8 + Math.round(tr.width(standbyDeployText) * SUB_TEXT_SCALE) + 6;
            maxRowW = Math.max(maxRowW, standbyRowW);
        }

        int panelW = Mth.clamp(maxRowW, 126, (hasActiveTool || hasStandbyTool) ? 212 : 184);
        int panelH = 34;
        int toolPanelH = hasActiveTool ? 32 : (hasStandbyTool ? 16 : 0);
        int subModulesH = toolPanelH > 0 ? (4 + toolPanelH) : 0;
        int totalStackH = panelH + subModulesH;

        boolean animating = bootProgress < 0.999f;
        int scissorBottom = PANEL_Y + Math.max(6, Math.round(totalStackH * bootProgress));
        if (animating) {
            context.enableScissor(PANEL_X - 2, PANEL_Y - 2, PANEL_X + panelW + 4, scissorBottom + 2);
        }

        try {
            int frameBorder = iface.getTier() >= 3
                    ? ArDrawHelper.COLOR_AMBER
                    : (iface.supportsProjection() ? ArDrawHelper.COLOR_AMETHYST : ArDrawHelper.COLOR_CYAN_DIM);
            int headerAccent = iface.getTier() >= 3
                    ? ArDrawHelper.COLOR_AMBER
                    : (iface.supportsProjection() ? ArDrawHelper.COLOR_AMETHYST_BRIGHT : ArDrawHelper.COLOR_CYAN);

            // Main pixel-stepped chamfered frame matching Minecraft's HUD grid
            ArDrawHelper.drawPixelChamferedPanel(
                    context, PANEL_X, PANEL_Y, panelW, panelH,
                    5, 0, 5, 0,
                    ArDrawHelper.COLOR_BG_DEEP,
                    frameBorder
            );
            // Header strip & left tier indicator rail
            context.fill(PANEL_X + 5, PANEL_Y + 1, PANEL_X + panelW - 1, PANEL_Y + 14, ArDrawHelper.hudColor(ArDrawHelper.COLOR_BG_HEADER));
            context.fill(PANEL_X + 1, PANEL_Y + 5, PANEL_X + 3, PANEL_Y + panelH - 1, ArDrawHelper.hudColor(headerAccent));
            context.fill(PANEL_X + 3, PANEL_Y + 14, PANEL_X + panelW - 1, PANEL_Y + 15, ArDrawHelper.hudColor(ArDrawHelper.withAlpha(headerAccent, 0.45f)));

            // Row 1: Interface name + green status dot + "Connected"
            int nameX = PANEL_X + 7;
            ArDrawHelper.drawScaledText(context, tr, equipped.getHoverName(), nameX, PANEL_Y + 4.5f, TEXT_SCALE, ArDrawHelper.COLOR_TEXT_MAIN);
            float dotCenterX = nameX + nameW + 6.0f + 2.0f;
            float dotCenterY = PANEL_Y + 7.5f;
            ArDrawHelper.drawStatusDot(context, dotCenterX, dotCenterY, DOT_RADIUS, ArDrawHelper.COLOR_GREEN_OK);
            ArDrawHelper.drawScaledText(context, tr, connectedText, dotCenterX + 5.0f, PANEL_Y + 5.0f, SUB_TEXT_SCALE, ArDrawHelper.COLOR_GREEN_OK);

            // Row 2: Energy bar + readout
            int row2Y = PANEL_Y + 18;
            ArDrawHelper.drawScaledText(context, tr, energyText, PANEL_X + 6, row2Y, SUB_TEXT_SCALE, energyColor);
            int pctW = Math.round(tr.width(pctStr) * SUB_TEXT_SCALE);
            ArDrawHelper.drawScaledText(context, tr, pctStr, PANEL_X + panelW - pctW - 6, row2Y, SUB_TEXT_SCALE, energyColor);

            int energyBarY = row2Y + 8;
            int barW = panelW - 12;
            int activeEnergySegs = Math.round(10 * NeuralEnergyRules.computeEnergyRatio(energy, maxEnergy));
            if (energy > 0 && activeEnergySegs == 0) {
                activeEnergySegs = 1;
            }
            ArDrawHelper.drawSegmentedBar(
                    context, PANEL_X + 6, energyBarY, barW, 3,
                    10, activeEnergySegs, energyColor, ArDrawHelper.COLOR_SEG_EMPTY
            );

            // Active or undeployed standby Telekinetic Operation sub-module directly below main panel
            if (hasActiveTool) {
                renderActiveToolModule(
                        context, tr, toolStack, toolOverload, toolRecallText, toolMetaText,
                        PANEL_X, PANEL_Y + panelH + 4, panelW, toolPanelH
                );
            } else if (hasStandbyTool) {
                int standbyAccent = iface.supportsProjection()
                        ? ArDrawHelper.COLOR_AMETHYST_BRIGHT
                        : ArDrawHelper.COLOR_CYAN;
                renderToolModuleShell(
                        context, tr, toolStack,
                        standbyStatusText, ArDrawHelper.COLOR_CYAN_SOFT,
                        standbyDeployText, standbyAccent,
                        PANEL_X, PANEL_Y + panelH + 4, panelW, toolPanelH
                );
            }

            if (animating) {
                context.fill(PANEL_X, scissorBottom - 1, PANEL_X + panelW, scissorBottom, ArDrawHelper.hudColor(ArDrawHelper.COLOR_CYAN));
            }
        } finally {
            if (animating) {
                context.disableScissor();
            }
        }
    }

    private static void renderToolModuleShell(
            GuiGraphics context,
            Font tr,
            ItemStack toolStack,
            Component leftLabel,
            int leftColor,
            Component rightLabel,
            int accent,
            int x,
            int y,
            int w,
            int h
    ) {
        ArDrawHelper.drawPixelChamferedPanel(
                context, x, y, w, h,
                4, 0, 4, 0,
                ArDrawHelper.COLOR_BG_SUB,
                accent
        );
        context.fill(x + 1, y + 4, x + 3, y + h - 1, ArDrawHelper.hudColor(accent));

        ArDrawHelper.drawItemIconScaled(context, toolStack, x + 6, y + 3, 0.56f);

        int textLeft = x + 17;
        int rightPad = 5;
        int gap = 6;
        int avail = Math.max(24, w - 17 - rightPad);
        int rawLeft = tr.width(leftLabel);
        int rawRight = tr.width(rightLabel);
        float leftScale = SUB_TEXT_SCALE;
        float rightScale = SUB_TEXT_SCALE;
        if (rawLeft * leftScale + gap + rawRight * rightScale > avail) {
            float maxRightW = Math.max(avail * 0.52f, avail - rawLeft * leftScale - gap);
            rightScale = ArDrawHelper.computeFittedScale(tr, rightLabel, maxRightW, SUB_TEXT_SCALE);
            float maxLeftW = Math.max(16.0f, avail - gap - rawRight * rightScale);
            leftScale = ArDrawHelper.computeFittedScale(tr, leftLabel, maxLeftW, SUB_TEXT_SCALE);
        }
        int rw = Math.round(rawRight * rightScale);
        ArDrawHelper.drawScaledText(context, tr, leftLabel, textLeft, y + 4.0f + (SUB_TEXT_SCALE - leftScale) * 4.0f, leftScale, leftColor);
        ArDrawHelper.drawScaledText(context, tr, rightLabel, x + w - rw - rightPad, y + 4.0f + (SUB_TEXT_SCALE - rightScale) * 4.0f, rightScale, accent);
    }

    private static void renderActiveToolModule(
            GuiGraphics context,
            Font tr,
            ItemStack toolStack,
            float overload,
            Component recallText,
            Component meta,
            int x,
            int y,
            int w,
            int h
    ) {
        boolean danger = overload >= 75.0f;
        int accent = danger ? ArDrawHelper.COLOR_RED_ALERT : ArDrawHelper.COLOR_AMBER;

        renderToolModuleShell(
                context, tr, toolStack,
                toolStack.getHoverName(), ArDrawHelper.COLOR_TEXT_MAIN,
                recallText, accent,
                x, y, w, h
        );

        ArDrawHelper.drawScaledText(context, tr, meta, x + 6, y + 15.0f, SUB_TEXT_SCALE, danger ? ArDrawHelper.COLOR_RED_ALERT : ArDrawHelper.COLOR_CYAN_SOFT);

        int olSegs = Math.round(10 * Mth.clamp(overload / 100.0f, 0.0f, 1.0f));
        ArDrawHelper.drawSegmentedBar(
                context, x + 6, y + 24, w - 12, 3,
                10, olSegs, accent, ArDrawHelper.COLOR_SEG_EMPTY
        );
    }

    private static int resolveEnergyColor(int energy, int maxEnergy) {
        float ratio = NeuralEnergyRules.computeEnergyRatio(energy, maxEnergy);
        if (ratio < NeuralEnergyRules.CRITICAL_ENERGY_RATIO && (System.currentTimeMillis() / 250L) % 2L == 0L) {
            return 0xFFFF8C8C;
        }
        return NeuralEnergyRules.computeEnergyColorArgb(energy, maxEnergy);
    }
}
