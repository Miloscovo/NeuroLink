package com.neurolink.client.hud;

import com.neurolink.client.ClientAiBuildState;
import com.neurolink.logic.aibuild.AiBuilderManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/**
 * Lightweight AR progress bar displayed near the top-center of the screen during
 * AI Builder API parsing and frame-by-frame holographic block printing inside Neural Network Space.
 */
public final class AiBuildHudRenderer {
    private static final float TEXT_SCALE = 0.8f;

    private AiBuildHudRenderer() {
    }

    public static void render(DrawContext context, MinecraftClient client, TextRenderer tr, int width, int height) {
        if (client == null || client.options.debugEnabled || !ClientAiBuildState.isBusy()) {
            return;
        }
        byte phase = ClientAiBuildState.getPhase();
        Text label = phase == AiBuilderManager.PHASE_RESTORING
                ? Text.translatable("gui.neurolink.restoring").append(" "+ClientAiBuildState.getProgressPercent()+"%")
                : phase == AiBuilderManager.PHASE_PAUSED ? Text.translatable("gui.neurolink.paused")
                : phase == AiBuilderManager.PHASE_REQUESTING
                ? Text.translatable("hud.neurolink.aibuild_parsing")
                : Text.translatable("hud.neurolink.aibuild_printing", ClientAiBuildState.getProgressPercent());

        int textW = Math.round(tr.getWidth(label) * TEXT_SCALE);
        int panelW = Math.max(126, textW + 22);
        int panelH = 21;
        int panelX = (width - panelW) / 2;
        int panelY = 12;

        ArDrawHelper.drawPixelChamferedPanel(
                context, panelX, panelY, panelW, panelH,
                3, 0, 3, 0,
                ArDrawHelper.COLOR_BG_DEEP,
                ArDrawHelper.COLOR_CYAN
        );

        ArDrawHelper.drawScaledText(
                context, tr, label,
                panelX + (panelW - textW) * 0.5f,
                panelY + 3.0f,
                TEXT_SCALE,
                ArDrawHelper.COLOR_TEXT_MAIN
        );

        int barX = panelX + 7;
        int barY = panelY + 13;
        int barW = panelW - 14;
        int barH = 4;
        context.fill(barX, barY, barX + barW, barY + barH, 0xA0071A24);
        if (phase == AiBuilderManager.PHASE_REQUESTING) {
            int segW = Math.max(18, barW / 3);
            long t = (System.currentTimeMillis() / 18L) % Math.max(1, barW + segW);
            int sx = (int) Math.max(barX, Math.min(barX + barW, barX + t - segW));
            int ex = (int) Math.max(sx, Math.min(barX + barW, barX + t));
            context.fill(sx, barY, ex, barY + barH, ArDrawHelper.COLOR_CYAN);
        } else {
            int fillW = (int) Math.round((barW * ClientAiBuildState.getProgressPercent()) / 100.0);
            if (fillW > 0) {
                context.fill(barX, barY, barX + fillW, barY + barH, ArDrawHelper.COLOR_CYAN);
            }
        }
    }
}
