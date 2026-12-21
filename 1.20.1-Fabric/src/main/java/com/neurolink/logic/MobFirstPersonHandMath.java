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
    public static final int CROSSBOW_DEFAULT_PULL_TICKS = 25;
    public static final float CROSSBOW_MIN_RELEASE_PROGRESS = 0.30f;
    public static final float CROSSBOW_MAX_FOV_ZOOM_OFFSET = -7.5f;
    public static final int TRIDENT_FULL_CHARGE_TICKS = 10;
    public static final float TRIDENT_MAX_FOV_ZOOM_OFFSET = -5.5f;
    public static final int IRON_GOLEM_ATTACK_TICKS = 10;
    public static final int WARDEN_SONIC_CHARGE_TICKS = 22;
    public static final long SHOT_RECOIL_DURATION_MS = 180L;

    public enum FirstPersonHandMode {
        NONE,
        ZOMBIE_REACH,
        DROWNED_REACH,
        ENDERMAN_REACH,
        SKELETON_BOW,
        NETHER_MELEE,
        PIGLIN_CROSSBOW,
        PLAYER_HELD_ITEMS,
        IRON_GOLEM_ATTACK,
        WARDEN_ATTACK,
        EVOKER_CAST,
        ILLAGER_MELEE,
        SNOW_GOLEM_THROW
    }

    private MobFirstPersonHandMath() {
    }

    /**
     * Classifies Stage 1 possessed mob variants into their first-person hand/weapon presentation mode.
     */
    public static FirstPersonHandMode classifyHandMode(
            boolean isDrowned,
            boolean isZombieVariant,
            boolean isEnderman,
            boolean isSkeletonVariant
    ) {
        return classifyHandMode(isDrowned, isZombieVariant, isEnderman, isSkeletonVariant, false, false, false);
    }

    /**
     * Classifies Stage 1 & Stage 2 possessed mob variants into first-person hand/weapon presentation modes.
     */
    public static FirstPersonHandMode classifyHandMode(
            boolean isDrowned,
            boolean isZombieVariant,
            boolean isEnderman,
            boolean isSkeletonVariant,
            boolean isPiglinCrossbow,
            boolean isNetherMelee
    ) {
        return classifyHandMode(
                isDrowned, isZombieVariant, isEnderman, isSkeletonVariant,
                isPiglinCrossbow, isNetherMelee, false
        );
    }

    /**
     * Classifies possessed mob variants into arm-free player-style held-item rendering when holding
     * any mainhand/offhand weapon or item, or mob-specific bare-hand modes when empty-handed.
     */
    public static FirstPersonHandMode classifyHandMode(
            boolean isDrowned,
            boolean isZombieVariant,
            boolean isEnderman,
            boolean isSkeletonVariant,
            boolean isPiglinCrossbow,
            boolean isNetherMelee,
            boolean hasHeldItem
    ) {
        return classifyHandMode(
                isDrowned, isZombieVariant, isEnderman, isSkeletonVariant,
                isPiglinCrossbow, isNetherMelee,
                false, false, false, false, false,
                hasHeldItem, false
        );
    }

    /**
     * Full classification covering steady bare-hand modes, player-style held weapons, and
     * attack/cast-only first-person arms (Iron Golem, Warden, Evoker, unarmed Illagers/Vex, Snow Golem).
     */
    public static FirstPersonHandMode classifyHandMode(
            boolean isDrowned,
            boolean isZombieVariant,
            boolean isEnderman,
            boolean isSkeletonVariant,
            boolean isPiglinCrossbow,
            boolean isNetherMelee,
            boolean isIronGolem,
            boolean isWarden,
            boolean isEvoker,
            boolean isIllagerMelee,
            boolean isSnowGolem,
            boolean hasHeldItem,
            boolean hasAttackOrCastMotion
    ) {
        if (hasHeldItem) {
            return FirstPersonHandMode.PLAYER_HELD_ITEMS;
        }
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
        if (isPiglinCrossbow) {
            return FirstPersonHandMode.PIGLIN_CROSSBOW;
        }
        if (isNetherMelee) {
            return FirstPersonHandMode.NETHER_MELEE;
        }
        if (!hasAttackOrCastMotion) {
            return FirstPersonHandMode.NONE;
        }
        if (isIronGolem) {
            return FirstPersonHandMode.IRON_GOLEM_ATTACK;
        }
        if (isWarden) {
            return FirstPersonHandMode.WARDEN_ATTACK;
        }
        if (isEvoker) {
            return FirstPersonHandMode.EVOKER_CAST;
        }
        if (isIllagerMelee) {
            return FirstPersonHandMode.ILLAGER_MELEE;
        }
        if (isSnowGolem) {
            return FirstPersonHandMode.SNOW_GOLEM_THROW;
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
     * Linear Piglin crossbow charging progress in [0, 1] matching {@code CrossbowItem.getPullTime}.
     */
    public static float computeCrossbowPullProgress(int chargeTicks, float partialTicks, int pullTimeTicks) {
        if (chargeTicks <= 0) {
            return 0.0f;
        }
        int denom = Math.max(1, pullTimeTicks);
        return MathHelper.clamp((chargeTicks + Math.max(0.0f, partialTicks)) / (float) denom, 0.0f, 1.0f);
    }

    /**
     * Maps normalized crossbow pull progress [0, 1] to bolt speed [1.6, 3.15].
     */
    public static float computeCrossbowArrowSpeed(float pullProgress) {
        return 1.6f + MathHelper.clamp(pullProgress, 0.0f, 1.0f) * 1.55f;
    }

    /**
     * Maps normalized crossbow pull progress [0, 1] to base bolt damage [4.5, 9.0].
     */
    public static double computeCrossbowArrowDamage(float pullProgress) {
        return 4.5 + MathHelper.clamp(pullProgress, 0.0f, 1.0f) * 4.5;
    }

    /**
     * Mild quadratic FOV zoom while charging a Piglin crossbow.
     */
    public static float computeCrossbowDrawFovOffset(float pullProgress) {
        float clamped = MathHelper.clamp(pullProgress, 0.0f, 1.0f);
        return clamped * clamped * CROSSBOW_MAX_FOV_ZOOM_OFFSET;
    }

    /**
     * Linear Drowned trident spear-raise progress in [0, 1] matching vanilla 10-tick throw threshold.
     */
    public static float computeTridentPullProgress(int chargeTicks, float partialTicks) {
        if (chargeTicks <= 0) {
            return 0.0f;
        }
        return MathHelper.clamp(
                (chargeTicks + Math.max(0.0f, partialTicks)) / (float) TRIDENT_FULL_CHARGE_TICKS,
                0.0f,
                1.0f
        );
    }

    /**
     * Subtle quadratic FOV zoom while raising a trident to throw.
     */
    public static float computeTridentDrawFovOffset(float pullProgress) {
        float clamped = MathHelper.clamp(pullProgress, 0.0f, 1.0f);
        return clamped * clamped * TRIDENT_MAX_FOV_ZOOM_OFFSET;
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

    /**
     * Normalized Iron Golem double-arm slam progress in [0, 1] across {@link #IRON_GOLEM_ATTACK_TICKS}.
     */
    public static float computeIronGolemSlamProgress(int attackTicksLeft, float tickDelta) {
        if (attackTicksLeft <= 0) {
            return 0.0f;
        }
        float clampedDelta = MathHelper.clamp(tickDelta, 0.0f, 1.0f);
        float remaining = MathHelper.clamp(attackTicksLeft - clampedDelta, 0.0f, (float) IRON_GOLEM_ATTACK_TICKS);
        return MathHelper.clamp(1.0f - (remaining / (float) IRON_GOLEM_ATTACK_TICKS), 0.0f, 1.0f);
    }

    /**
     * Smooth upward strike envelope in [0, 1] peaking early and settling cleanly to 0 at start/end.
     */
    public static float computeIronGolemSlamLift(float slamProgress) {
        if (slamProgress <= 0.0f || slamProgress >= 1.0f) {
            return 0.0f;
        }
        return MathHelper.clamp(MathHelper.sin(MathHelper.sqrt(slamProgress) * (float) Math.PI), 0.0f, 1.0f);
    }

    /**
     * Normalized Warden Sonic Boom charge progress in [0, 1] across {@link #WARDEN_SONIC_CHARGE_TICKS}.
     */
    public static float computeWardenSonicChargeProgress(int abilityStateTicks, float tickDelta) {
        if (abilityStateTicks <= 0) {
            return 0.0f;
        }
        float clampedDelta = MathHelper.clamp(tickDelta, 0.0f, 1.0f);
        float remaining = MathHelper.clamp(abilityStateTicks - clampedDelta, 0.0f, (float) WARDEN_SONIC_CHARGE_TICKS);
        return MathHelper.clamp(1.0f - (remaining / (float) WARDEN_SONIC_CHARGE_TICKS), 0.0f, 1.0f);
    }

    /**
     * Smooth entry ramp in [0, 1] lifting Warden arms into view over the initial charge window.
     */
    public static float computeWardenSonicRaiseFactor(float chargeProgress) {
        if (chargeProgress <= 0.0f) {
            return 0.0f;
        }
        float ramp = MathHelper.clamp(chargeProgress / 0.18f, 0.0f, 1.0f);
        return MathHelper.sin(ramp * (float) (Math.PI * 0.5));
    }
}
