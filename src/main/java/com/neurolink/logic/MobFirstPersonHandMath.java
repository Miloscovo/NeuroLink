package com.neurolink.logic;

import net.minecraft.util.math.MathHelper;

/**
 * Pure classification, bow-draw charge curves, FOV zoom, and procedural sway/recoil math
 * shared between server skeleton bow mechanics and first-person possessed mob hand rendering.
 */
public final class MobFirstPersonHandMath {
    public static final int BOW_FULL_CHARGE_TICKS = 20;
    public static final float BOW_MIN_RELEASE_PROGRESS = 0.15f;
    public static final float BOW_MAX_FOV_ZOOM_OFFSET = -10.5f;
    public static final long SHOT_RECOIL_DURATION_MS = 180L;

    public enum FirstPersonHandMode {
        NONE,
        ZOMBIE_REACH,
        DROWNED_REACH,
        ENDERMAN_REACH,
        SKELETON_BOW
    }

    private MobFirstPersonHandMath() {
    }

    /**
     * Classifies possessed mob variants into their first-person hand/weapon presentation mode.
     */
    public static FirstPersonHandMode classifyHandMode(
            boolean isDrowned,
            boolean isZombieVariant,
            boolean isEnderman,
            boolean isSkeletonVariant
    ) {
        if (isDrowned) {
            return FirstPersonHandMode.DROWNED_REACH;
        }
        if (isZombieVariant) {
            return FirstPersonHandMode.ZOMBIE_REACH;
        }
        if (isEnderman) {
            return FirstPersonHandMode.ENDERMAN_REACH;
        }
        if (isSkeletonVariant) {
            return FirstPersonHandMode.SKELETON_BOW;
        }
        return FirstPersonHandMode.NONE;
    }

    /**
     * Mirrors vanilla {@code BowItem.getPullProgress} with partial tick smoothing in [0, 1].
     */
    public static float computeBowPullProgress(int chargeTicks, float partialTicks) {
        if (chargeTicks <= 0) {
            return 0.0f;
        }
        float f = (chargeTicks + Math.max(0.0f, partialTicks)) / (float) BOW_FULL_CHARGE_TICKS;
        float v = (f * f + f * 2.0f) / 3.0f;
        return MathHelper.clamp(v, 0.0f, 1.0f);
    }

    /**
     * Maps normalized bow pull progress [0, 1] to arrow launch velocity [1.0, 3.0].
     */
    public static float computeBowArrowSpeed(float pullProgress) {
        return 1.0f + MathHelper.clamp(pullProgress, 0.0f, 1.0f) * 2.0f;
    }

    /**
     * Maps normalized bow pull progress [0, 1] to base arrow damage [2.0, 5.0].
     */
    public static double computeBowArrowDamage(float pullProgress) {
        return 2.0 + MathHelper.clamp(pullProgress, 0.0f, 1.0f) * 3.0;
    }

    /**
     * Smooth quadratic FOV reduction (zoom-in) while drawing a skeleton bow.
     */
    public static float computeBowDrawFovOffset(float pullProgress) {
        float clamped = MathHelper.clamp(pullProgress, 0.0f, 1.0f);
        return clamped * clamped * BOW_MAX_FOV_ZOOM_OFFSET;
    }

    /**
     * Gentle vertical idle breathing offset in first-person view space.
     */
    public static float computeBreathingSwayY(long timeMs) {
        double phase = (timeMs % 3200L) / 3200.0 * Math.PI * 2.0;
        return (float) (Math.sin(phase) * 0.011);
    }

    /**
     * Subtle recoil kick in [0, 1] decaying smoothly after firing a projectile.
     */
    public static float computeShotRecoilStrength(long elapsedMs) {
        if (elapsedMs < 0L || elapsedMs >= SHOT_RECOIL_DURATION_MS) {
            return 0.0f;
        }
        float remaining = 1.0f - (elapsedMs / (float) SHOT_RECOIL_DURATION_MS);
        return remaining * remaining;
    }
}
