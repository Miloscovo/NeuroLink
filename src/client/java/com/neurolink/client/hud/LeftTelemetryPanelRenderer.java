package com.neurolink.client.hud;

import com.neurolink.client.ClientOperationHandler;
import com.neurolink.client.ClientSpatialImprintHandler;
import com.neurolink.client.ClientVirtualSpaceState;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.entity.TelekineticToolEntity;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.KeybindLabelFormatter;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.NeuralEnergyRules;
import com.neurolink.logic.SpatialImprintRules.SelectionBox;
import com.neurolink.logic.TelekineticOperationConstants;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

/**
 * Renders the top-left Tactical AR telemetry module and active Telekinetic Tool sub-panel.
 * Displays the equipped interface name with a green connection status indicator, energy telemetry,
 * optional T2 vessel/cooldown status, and folds automatically when the vanilla F3 debug screen is open.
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
            DrawContext context,
            MinecraftClient client,
            TextRenderer tr,
            PlayerNeuralComponent comp,
            ItemStack equipped,
            NeuralInterfaceItem iface,
            float bootProgress
    ) {
        if (client.options.debugEnabled || client.player == null) {
            return;
        }

        int energy = NeuralInterfaceItem.getEnergy(equipped);
        int maxEnergy = iface.getMaxEnergy();
        int energyColor = resolveEnergyColor(energy, maxEnergy);
        int pct = maxEnergy > 0 ? Math.round(100.0f * energy / (float) maxEnergy) : 0;
        String pctStr = pct + "%";

        Text connectedText = Text.translatable("hud.neurolink.connected");
        Text energyText = Text.translatable("hud.neurolink.energy", energy, maxEnergy);

        int cooldown = comp.getProjectionCooldownTicks();
        Text cooldownText = cooldown > 0
                ? Text.translatable("message.neurolink.proj_on_cooldown", Math.max(1, (cooldown + 19) / 20))
                : null;

        int nameW = Math.round(tr.getWidth(equipped.getName()) * TEXT_SCALE);
        int connW = Math.round(tr.getWidth(connectedText) * SUB_TEXT_SCALE);
        int headerW = 7 + nameW + 6 + 4 + 3 + connW + 6;
        int energyW = 6 + Math.round(tr.getWidth(energyText) * SUB_TEXT_SCALE)
                + 8 + Math.round(tr.getWidth(pctStr) * SUB_TEXT_SCALE) + 6;

        int maxRowW = Math.max(headerW, energyW);
        if (cooldownText != null) {
            maxRowW = Math.max(maxRowW, 14 + Math.round(tr.getWidth(cooldownText) * SUB_TEXT_SCALE));
        }

        boolean hasRemoteWorkChip = NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_WORK);
        boolean hasActiveTool = comp.hasActiveTool() && !comp.getActiveToolStack().isEmpty();
        ItemStack mainHand = client.player.getMainHandStack();
        boolean hasStandbyTool = !hasActiveTool
                && hasRemoteWorkChip
                && TelekineticOperationConstants.isSupportedTool(mainHand);
        String sneakAbilityCombo = (hasActiveTool || hasStandbyTool)
                ? KeybindLabelFormatter.getSneakAbilityComboLabel()
                : null;
        ItemStack toolStack = hasActiveTool ? comp.getActiveToolStack() : (hasStandbyTool ? mainHand : ItemStack.EMPTY);
        float toolOverload = hasActiveTool ? ClientOperationHandler.getOperationOverload() : 0.0f;
        Text toolRecallText = null;
        Text toolMetaText = null;
        Text standbyStatusText = null;
        Text standbyDeployText = null;
        int toolDist = 0;

        if (hasActiveTool) {
            String durStr = toolStack.isDamageable()
                    ? String.valueOf(Math.max(0, toolStack.getMaxDamage() - toolStack.getDamage()))
                    : "∞";
            TelekineticToolEntity liveTool = ClientOperationHandler.findClientToolEntity(client, comp);
            toolDist = liveTool != null ? (int) Math.round(client.player.getEyePos().distanceTo(liveTool.getPos())) : 0;
            toolRecallText = Text.translatable("hud.neurolink.operation_recall_hint", sneakAbilityCombo);
            toolMetaText = Text.translatable("hud.neurolink.operation_meta", durStr, toolDist, Math.round(toolOverload));

            int toolRow1W = 17 + Math.round(tr.getWidth(toolStack.getName()) * SUB_TEXT_SCALE)
                    + 8 + Math.round(tr.getWidth(toolRecallText) * SUB_TEXT_SCALE) + 6;
            int toolRow2W = 6 + Math.round(tr.getWidth(toolMetaText) * SUB_TEXT_SCALE) + 6;
            maxRowW = Math.max(maxRowW, Math.max(toolRow1W, toolRow2W));
        } else if (hasStandbyTool) {
            standbyStatusText = Text.translatable("hud.neurolink.operation_undeployed");
            standbyDeployText = Text.translatable("hud.neurolink.operation_standby_hint", sneakAbilityCombo);
            int standbyRowW = 17 + Math.round(tr.getWidth(standbyStatusText) * SUB_TEXT_SCALE)
                    + 8 + Math.round(tr.getWidth(standbyDeployText) * SUB_TEXT_SCALE) + 6;
            maxRowW = Math.max(maxRowW, standbyRowW);
        }

        boolean inVirtualSpace = ClientVirtualSpaceState.isInVirtualSpace(client);
        Text virtualBannerText = null;
        int virtualAccent = ArDrawHelper.COLOR_CYAN;
        if (inVirtualSpace) {
            virtualBannerText = Text.translatable(
                    "hud.neurolink.virtual_space_status",
                    KeybindLabelFormatter.getNeuralDiveKeyLabel(),
                    KeybindLabelFormatter.getSneakDiveComboLabel()
            );
            maxRowW = Math.max(maxRowW, 12 + Math.round(tr.getWidth(virtualBannerText) * SUB_TEXT_SCALE));
        } else if (ClientSpatialImprintHandler.hasActiveSelection()) {
            SelectionBox box = ClientSpatialImprintHandler.getPreviewBox();
            boolean validSel = ClientSpatialImprintHandler.isPreviewBoxValid(client);
            boolean holdingScanner = ClientSpatialImprintHandler.isHoldingScannerInMainHand(client);
            virtualAccent = !validSel
                    ? ArDrawHelper.COLOR_RED_ALERT
                    : (holdingScanner ? ArDrawHelper.COLOR_CYAN : ArDrawHelper.COLOR_CYAN_DIM);
            if (box != null) {
                if (!holdingScanner) {
                    virtualBannerText = Text.translatable(
                            "hud.neurolink.imprint_selection_paused",
                            box.width(), box.height(), box.depth()
                    );
                } else {
                    boolean p2Locked = ClientSpatialImprintHandler.getCornerP2() != null;
                    virtualBannerText = p2Locked
                            ? Text.translatable(
                                    "hud.neurolink.imprint_selection_locked",
                                    box.width(), box.height(), box.depth(),
                                    KeybindLabelFormatter.getSneakUseComboLabel()
                            )
                            : Text.translatable(
                                    "hud.neurolink.imprint_selection_live",
                                    box.width(), box.height(), box.depth(),
                                    KeybindLabelFormatter.getUseKeyLabel()
                            );
                }
                maxRowW = Math.max(maxRowW, 12 + Math.round(tr.getWidth(virtualBannerText) * SUB_TEXT_SCALE));
            }
        }

        int panelW = MathHelper.clamp(maxRowW, 126, (hasActiveTool || hasStandbyTool || virtualBannerText != null) ? 212 : 184);
        int footerLines = cooldownText != null ? 1 : 0;
        int footerH = footerLines > 0 ? (2 + footerLines * 10) : 0;
        int panelH = 34 + footerH;
        int toolPanelH = (!inVirtualSpace && hasActiveTool) ? 32 : ((!inVirtualSpace && hasStandbyTool) ? 16 : 0);
        int subModulesH = toolPanelH > 0 ? (4 + toolPanelH) : 0;
        int virtualPanelH = virtualBannerText != null ? 15 : 0;
        int totalStackH = panelH + subModulesH + (virtualPanelH > 0 ? (4 + virtualPanelH) : 0);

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
            ArDrawHelper.drawScaledText(context, tr, equipped.getName(), nameX, PANEL_Y + 4.5f, TEXT_SCALE, ArDrawHelper.COLOR_TEXT_MAIN);
            float dotCenterX = nameX + nameW + 6.0f + 2.0f;
            float dotCenterY = PANEL_Y + 7.5f;
            ArDrawHelper.drawStatusDot(context, dotCenterX, dotCenterY, DOT_RADIUS, ArDrawHelper.COLOR_GREEN_OK);
            ArDrawHelper.drawScaledText(context, tr, connectedText, dotCenterX + 5.0f, PANEL_Y + 5.0f, SUB_TEXT_SCALE, ArDrawHelper.COLOR_GREEN_OK);

            // Row 2: Energy bar + readout
            int row2Y = PANEL_Y + 18;
            ArDrawHelper.drawScaledText(context, tr, energyText, PANEL_X + 6, row2Y, SUB_TEXT_SCALE, energyColor);
            int pctW = Math.round(tr.getWidth(pctStr) * SUB_TEXT_SCALE);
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

            // Optional Cooldown footer
            if (footerLines > 0) {
                int divY = PANEL_Y + 32;
                context.fill(PANEL_X + 6, divY, PANEL_X + panelW - 6, divY + 1, ArDrawHelper.hudColor(0x449C5CD1));
                int fy = divY + 3;
                if (cooldownText != null) {
                    ArDrawHelper.drawScaledText(context, tr, cooldownText, PANEL_X + 6, fy, SUB_TEXT_SCALE, ArDrawHelper.COLOR_RED_ALERT);
                }
            }

            // Active or undeployed standby Telekinetic Operation sub-module directly below main panel
            if (!inVirtualSpace && hasActiveTool) {
                renderActiveToolModule(
                        context, tr, toolStack, toolOverload, toolRecallText, toolMetaText,
                        PANEL_X, PANEL_Y + panelH + 4, panelW, toolPanelH
                );
            } else if (!inVirtualSpace && hasStandbyTool) {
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

            if (virtualBannerText != null) {
                int vy = PANEL_Y + panelH + subModulesH + 4;
                renderCompactBannerModule(context, tr, virtualBannerText, virtualAccent, PANEL_X, vy, panelW, virtualPanelH);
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
            DrawContext context,
            TextRenderer tr,
            ItemStack toolStack,
            Text leftLabel,
            int leftColor,
            Text rightLabel,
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
        int rawLeft = tr.getWidth(leftLabel);
        int rawRight = tr.getWidth(rightLabel);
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
            DrawContext context,
            TextRenderer tr,
            ItemStack toolStack,
            float overload,
            Text recallText,
            Text meta,
            int x,
            int y,
            int w,
            int h
    ) {
        boolean danger = overload >= 75.0f;
        int accent = danger ? ArDrawHelper.COLOR_RED_ALERT : ArDrawHelper.COLOR_AMBER;

        renderToolModuleShell(
                context, tr, toolStack,
                toolStack.getName(), ArDrawHelper.COLOR_TEXT_MAIN,
                recallText, accent,
                x, y, w, h
        );

        ArDrawHelper.drawScaledText(context, tr, meta, x + 6, y + 15.0f, SUB_TEXT_SCALE, danger ? ArDrawHelper.COLOR_RED_ALERT : ArDrawHelper.COLOR_CYAN_SOFT);

        int olSegs = Math.round(10 * MathHelper.clamp(overload / 100.0f, 0.0f, 1.0f));
        ArDrawHelper.drawSegmentedBar(
                context, x + 6, y + 24, w - 12, 3,
                10, olSegs, accent, ArDrawHelper.COLOR_SEG_EMPTY
        );
    }

    private static void renderCompactBannerModule(
            DrawContext context,
            TextRenderer tr,
            Text label,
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
        float avail = Math.max(24.0f, w - 12.0f);
        float scale = ArDrawHelper.computeFittedScale(tr, label, avail, SUB_TEXT_SCALE);
        ArDrawHelper.drawScaledText(context, tr, label, x + 6.0f, y + 4.0f + (SUB_TEXT_SCALE - scale) * 4.0f, scale, accent);
    }

    private static int resolveEnergyColor(int energy, int maxEnergy) {
        float ratio = NeuralEnergyRules.computeEnergyRatio(energy, maxEnergy);
        if (ratio < NeuralEnergyRules.CRITICAL_ENERGY_RATIO && (System.currentTimeMillis() / 250L) % 2L == 0L) {
            return 0xFFFF8C8C;
        }
        return NeuralEnergyRules.computeEnergyColorArgb(energy, maxEnergy);
    }
}
