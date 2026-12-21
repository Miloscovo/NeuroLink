package com.neurolink.client.hud;

import com.neurolink.client.ClientProjectileTrackingHandler;
import com.neurolink.client.ClientProjectileTrackingHandler.ReticleScreenAnchor;
import com.neurolink.logic.NeuralHudMath;
import com.neurolink.logic.ProjectileTrackingHudMath;
import com.neurolink.logic.ProjectileTrackingHudMath.CardPlacement;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.LivingEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

/**
 * Renders a Vital-Scan-inspired 2D pixel HUD readout anchored next to the 3D Projectile Tracking
 * target lock reticle, featuring HP bar with damage ghost decay, armor + distance, and edge auto-flip.
 */
public final class ProjectileTrackingHudRenderer {
    private static final float TEXT_SCALE = 0.78f;
    private static final int COLOR_CORAL = 0xFFFF6B3D;
    private static final int COLOR_PINNED_GOLD = 0xFFFFD166;
    private static final int COLOR_HP_GHOST = 0xCCFFA4A4;
    private static final int COLOR_SUB_TEXT = 0xFF9AC2E8;

    private record TargetSnapshot(int entityId, Text name, float hp, float maxHp, int armor, double distanceMeters) {
    }

    private static long lastFrameMs = 0L;
    private static float channelProgress = 0.0f;
    private static TargetSnapshot snapshot = null;
    private static ReticleScreenAnchor lastAnchor = null;
    private static float displayedHpRatio = 1.0f;
    private static float ghostHpRatio = 1.0f;
    private static long damageFlashEndMs = 0L;

    private ProjectileTrackingHudRenderer() {
    }

    public static void reset() {
        lastFrameMs = 0L;
        channelProgress = 0.0f;
        snapshot = null;
        lastAnchor = null;
        displayedHpRatio = 1.0f;
        ghostHpRatio = 1.0f;
        damageFlashEndMs = 0L;
    }

    public static void render(DrawContext context, MinecraftClient client, TextRenderer tr, int width, int height) {
        if (client.player == null || client.world == null || !ClientProjectileTrackingHandler.isHoldingTrackableWeapon()) {
            reset();
            return;
        }

        long now = System.currentTimeMillis();
        float dtMs = lastFrameMs == 0L ? 16.0f : MathHelper.clamp((float) (now - lastFrameMs), 0.0f, 100.0f);
        lastFrameMs = now;
        float dtSec = dtMs / 1000.0f;

        LivingEntity locked = ClientProjectileTrackingHandler.getLockedTarget();
        ReticleScreenAnchor anchor = ClientProjectileTrackingHandler.getReticleScreenAnchor();
        boolean validAnchor = locked != null && anchor != null && anchor.entityId() == locked.getId();

        if (validAnchor) {
            float hp = locked.getHealth();
            float maxHp = Math.max(1.0f, locked.getMaxHealth());
            float hpRatio = MathHelper.clamp(hp / maxHp, 0.0f, 1.0f);

            if (snapshot == null || snapshot.entityId() != locked.getId()) {
                displayedHpRatio = hpRatio;
                ghostHpRatio = hpRatio;
                damageFlashEndMs = 0L;
            } else {
                if (hpRatio < displayedHpRatio - 0.004f) {
                    damageFlashEndMs = now + NeuralHudMath.VITAL_DAMAGE_FLASH_MS;
                }
                displayedHpRatio = MathHelper.lerp(MathHelper.clamp(dtSec * 14.0f, 0.0f, 1.0f), displayedHpRatio, hpRatio);
                if (hpRatio > ghostHpRatio) {
                    ghostHpRatio = displayedHpRatio;
                } else if (ghostHpRatio > displayedHpRatio) {
                    ghostHpRatio = Math.max(displayedHpRatio, ghostHpRatio - dtSec * 0.55f);
                }
            }
            snapshot = new TargetSnapshot(
                    locked.getId(),
                    locked.getDisplayName(),
                    hp,
                    maxHp,
                    locked.getArmor(),
                    anchor.distanceMeters()
            );
            lastAnchor = anchor;
        }

        channelProgress = NeuralHudMath.stepChannelProgress(
                channelProgress,
                validAnchor,
                dtMs,
                NeuralHudMath.CROSSHAIR_LOCK_DURATION_MS,
                NeuralHudMath.CROSSHAIR_RELEASE_DURATION_MS
        );
        if (!validAnchor && channelProgress <= 0.001f) {
            snapshot = null;
            lastAnchor = null;
        }
        ReticleScreenAnchor activeAnchor = validAnchor ? anchor : lastAnchor;
        if (snapshot == null || activeAnchor == null || channelProgress <= 0.01f) {
            return;
        }

        float leaderProg = NeuralHudMath.computeLeaderRevealProgress(channelProgress);
        float cardProg = NeuralHudMath.computeCardRevealProgress(channelProgress);
        float cardAlpha = NeuralHudMath.computeCardAlpha(cardProg);

        boolean powered = ClientProjectileTrackingHandler.hasEnoughPower();
        boolean pinned = ClientProjectileTrackingHandler.isPinned();
        float pulse = ClientProjectileTrackingHandler.getLockPulseStrength();
        float dmgFlash = damageFlashEndMs > now ? (damageFlashEndMs - now) / (float) NeuralHudMath.VITAL_DAMAGE_FLASH_MS : 0.0f;

        Text name = snapshot.name();
        Text distText = Text.translatable("hud.neurolink.tracking_dist",
                Math.max(1, (int) Math.round(snapshot.distanceMeters())));
        Text hpText = Text.translatable("hud.neurolink.vital_scan_hp",
                String.format("%.1f", snapshot.hp()), String.format("%.1f", snapshot.maxHp()));
        Text armorText = Text.translatable("hud.neurolink.vital_scan_armor", snapshot.armor());

        int nameW = Math.round(tr.getWidth(name) * TEXT_SCALE);
        int distW = Math.round(tr.getWidth(distText) * TEXT_SCALE);
        int row1W = nameW + 6 + (pinned ? 7 : 0) + distW;
        int hpW = Math.round(tr.getWidth(hpText) * TEXT_SCALE);
        int armorW = Math.round(tr.getWidth(armorText) * TEXT_SCALE);
        int bw = Math.max(82, Math.max(row1W, Math.max(hpW, armorW)) + 14);
        int bh = 36;

        CardPlacement place = ProjectileTrackingHudMath.computeCardPlacement(
                activeAnchor.screenX(), activeAnchor.screenY(), activeAnchor.radiusPx(), bw, bh, width, height
        );

        int baseThemeColor = !powered
                ? ArDrawHelper.COLOR_AMBER
                : (pinned ? ArDrawHelper.lerpColor(COLOR_CORAL, COLOR_PINNED_GOLD, 0.55f) : COLOR_CORAL);
        int pulsedAccent = ArDrawHelper.lerpColor(baseThemeColor, ArDrawHelper.COLOR_TEXT_MAIN, pulse * 0.55f);
        if (dmgFlash > 0.01f) {
            pulsedAccent = ArDrawHelper.lerpColor(pulsedAccent, ArDrawHelper.COLOR_RED_ALERT, dmgFlash);
        }

        float endX = place.flippedRight() ? place.cardX() : place.cardX() + bw;
        int leaderCol = ArDrawHelper.withAlpha(pulsedAccent, MathHelper.clamp(leaderProg * 1.15f, 0.0f, 1.0f));
        ArDrawHelper.drawLeaderLine(
                context,
                place.startX(), place.startY(),
                place.elbowX(), place.elbowY(),
                endX, place.endY(),
                leaderProg, 1.1f, leaderCol
        );

        if (cardProg <= 0.04f) {
            return;
        }

        float hpRatio = MathHelper.clamp(snapshot.hp() / Math.max(1.0f, snapshot.maxHp()), 0.0f, 1.0f);
        int hpColor = hpRatio <= 0.25f
                ? ArDrawHelper.COLOR_RED_ALERT
                : (hpRatio <= 0.55f ? ArDrawHelper.COLOR_AMBER : ArDrawHelper.COLOR_GREEN_OK);

        int rx = place.cardX();
        int ry = place.cardY();
        int revealW = Math.max(4, Math.round(bw * cardProg));
        int fillCol = ArDrawHelper.withAlpha(ArDrawHelper.COLOR_BG_DEEP, cardAlpha);
        int borderCol = ArDrawHelper.withAlpha(pulsedAccent, cardAlpha);
        int railCol = ArDrawHelper.withAlpha(
                dmgFlash > 0.01f ? ArDrawHelper.lerpColor(hpColor, ArDrawHelper.COLOR_RED_ALERT, dmgFlash) : pulsedAccent,
                cardAlpha
        );

        context.enableScissor(rx - 1, ry - 1, rx + revealW + 1, ry + bh + 1);
        try {
            ArDrawHelper.drawPixelChamferedPanel(context, rx, ry, bw, bh, 4, 0, 4, 0, fillCol, borderCol);
            context.fill(rx + 1, ry + 4, rx + 3, ry + bh - 1, ArDrawHelper.hudColor(railCol));

            int activeSegs = NeuralHudMath.computeActiveSegments(displayedHpRatio, 10);
            int ghostSegs = NeuralHudMath.computeActiveSegments(ghostHpRatio, 10);
            ArDrawHelper.drawSegmentedBar(
                    context, rx + 6, ry + 12, bw - 12, 3,
                    10, activeSegs, ghostSegs,
                    ArDrawHelper.withAlpha(hpColor, cardAlpha),
                    ArDrawHelper.withAlpha(COLOR_HP_GHOST, cardAlpha),
                    ArDrawHelper.withAlpha(ArDrawHelper.COLOR_SEG_EMPTY, cardAlpha)
            );

            if (cardAlpha > 0.06f) {
                ArDrawHelper.drawScaledText(context, tr, name, rx + 6, ry + 3.5f, TEXT_SCALE,
                        ArDrawHelper.withAlpha(ArDrawHelper.COLOR_TEXT_MAIN, cardAlpha));
                float distX = rx + bw - distW - 6.0f;
                int distCol = powered ? COLOR_SUB_TEXT : ArDrawHelper.COLOR_AMBER;
                ArDrawHelper.drawScaledText(context, tr, distText, distX, ry + 3.5f, TEXT_SCALE,
                        ArDrawHelper.withAlpha(distCol, cardAlpha));
                if (pinned) {
                    ArDrawHelper.drawStatusDot(context, distX - 5.0f, ry + 6.5f, 1.8f,
                            ArDrawHelper.withAlpha(COLOR_PINNED_GOLD, cardAlpha));
                }
                ArDrawHelper.drawScaledText(context, tr, hpText, rx + 6, ry + 17.5f, TEXT_SCALE,
                        ArDrawHelper.withAlpha(hpColor, cardAlpha));
                ArDrawHelper.drawScaledText(context, tr, armorText, rx + 6, ry + 25.5f, TEXT_SCALE,
                        ArDrawHelper.withAlpha(COLOR_SUB_TEXT, cardAlpha));
            }
            if (cardProg < 0.98f) {
                context.fill(rx + revealW - 1, ry + 1, rx + revealW, ry + bh - 1, ArDrawHelper.hudColor(railCol));
            }
        } finally {
            context.disableScissor();
        }
    }
}
