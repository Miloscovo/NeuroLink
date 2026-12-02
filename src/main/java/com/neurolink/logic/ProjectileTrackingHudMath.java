package com.neurolink.logic;

import net.minecraft.util.math.MathHelper;

/**
 * Pure 3D clip-to-screen projection and auto-flipping card layout math for the
 * Projectile Tracking Chip's reticle-anchored scan HUD.
 */
public final class ProjectileTrackingHudMath {
    public static final int SCREEN_MARGIN = 6;
    public static final float ELBOW_DX = 10.0f;
    public static final float ELBOW_DY = 12.0f;
    public static final float ELBOW_ARM_DX = 8.0f;

    public record ProjectedPoint(boolean visible, float screenX, float screenY) {
    }

    public record CardPlacement(
            float startX,
            float startY,
            float elbowX,
            float elbowY,
            float endX,
            float endY,
            int cardX,
            int cardY,
            boolean flippedRight,
            boolean flippedDown
    ) {
    }

    private ProjectileTrackingHudMath() {
    }

    /**
     * Converts clip-space coordinates (projection * modelView * vec) into scaled HUD coordinates.
     * Points behind the camera near plane (clipW <= 0) or well outside frustum bounds return visible=false.
     */
    public static ProjectedPoint projectClipToScreen(
            float clipX,
            float clipY,
            float clipW,
            int screenWidth,
            int screenHeight
    ) {
        if (!Float.isFinite(clipX) || !Float.isFinite(clipY) || !Float.isFinite(clipW)
                || clipW <= 1.0E-4f || screenWidth <= 0 || screenHeight <= 0) {
            return new ProjectedPoint(false, 0.0f, 0.0f);
        }
        float ndcX = clipX / clipW;
        float ndcY = clipY / clipW;
        if (!Float.isFinite(ndcX) || !Float.isFinite(ndcY)
                || Math.abs(ndcX) > 2.0f || Math.abs(ndcY) > 2.0f) {
            return new ProjectedPoint(false, 0.0f, 0.0f);
        }
        float sx = (ndcX * 0.5f + 0.5f) * screenWidth;
        float sy = (0.5f - ndcY * 0.5f) * screenHeight;
        return new ProjectedPoint(true, sx, sy);
    }

    /**
     * Computes leader line and pixel scan card placement anchored near the reticle's outer corner.
     * Defaults to upper-left of the reticle (avoiding the center upper-right vital scan card) and
     * automatically flips right and/or down when approaching screen borders.
     */
    public static CardPlacement computeCardPlacement(
            float reticleX,
            float reticleY,
            float reticleRadiusPx,
            int cardWidth,
            int cardHeight,
            int screenWidth,
            int screenHeight
    ) {
        int safeCardW = Math.max(16, cardWidth);
        int safeCardH = Math.max(16, cardHeight);
        float offset = MathHelper.clamp(reticleRadiusPx, 6.0f, 26.0f);
        float totalReachX = offset + ELBOW_DX + ELBOW_ARM_DX + safeCardW;

        boolean flipRight = (reticleX - totalReachX) < SCREEN_MARGIN
                && (reticleX + totalReachX) <= (screenWidth - SCREEN_MARGIN);
        float totalReachUp = offset + ELBOW_DY + safeCardH * 0.5f;
        float totalReachDown = offset + ELBOW_DY + safeCardH * 0.5f;
        boolean flipDown = (reticleY - totalReachUp) < SCREEN_MARGIN
                && (reticleY + totalReachDown) <= (screenHeight - SCREEN_MARGIN);

        float dirX = flipRight ? 1.0f : -1.0f;
        float dirY = flipDown ? 1.0f : -1.0f;

        float startX = reticleX + dirX * offset;
        float startY = reticleY + dirY * offset;
        float elbowX = startX + dirX * ELBOW_DX;
        float elbowY = startY + dirY * ELBOW_DY;
        float endX = elbowX + dirX * ELBOW_ARM_DX;
        float endY = elbowY;

        int rawCardX = flipRight ? Math.round(endX) : Math.round(endX - safeCardW);
        int rawCardY = Math.round(endY - safeCardH * 0.5f);

        int maxCardX = Math.max(SCREEN_MARGIN, screenWidth - safeCardW - SCREEN_MARGIN);
        int maxCardY = Math.max(SCREEN_MARGIN, screenHeight - safeCardH - SCREEN_MARGIN);
        int cardX = MathHelper.clamp(rawCardX, SCREEN_MARGIN, maxCardX);
        int cardY = MathHelper.clamp(rawCardY, SCREEN_MARGIN, maxCardY);

        return new CardPlacement(
                startX, startY, elbowX, elbowY, endX, endY,
                cardX, cardY, flipRight, flipDown
        );
    }
}
