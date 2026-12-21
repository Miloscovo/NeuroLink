package com.neurolink.logic;

import net.minecraft.util.Identifier;

import java.util.List;
import java.util.Locale;

/**
 * Pure physics conversion, formatting helpers, and immutable snapshot records for the
 * enriched NeuroLink Vital Scan telemetry system.
 */
public final class VitalScanMath {
    public static final double MAX_SCAN_RANGE = NeuralProjectionRules.LOCK_ON_RANGE;
    public static final double SERVER_RANGE_TOLERANCE = MAX_SCAN_RANGE + 2.5;
    public static final long CLIENT_REFRESH_INTERVAL_MS = 500L;
    public static final int MAX_TRANSMITTED_EFFECTS = 16;
    public static final int MAX_DISPLAYED_EFFECTS = 3;

    public static final byte TAME_NONE = 0;
    public static final byte TAME_UNTAMED = 1;
    public static final byte TAME_TAMED = 2;

    public static final byte EFFECT_CAT_NEUTRAL = 0;
    public static final byte EFFECT_CAT_BENEFICIAL = 1;
    public static final byte EFFECT_CAT_HARMFUL = 2;

    private static final String[] ROMAN_LEVELS = {
            "", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"
    };

    public record EffectEntry(
            Identifier effectId,
            int amplifier,
            int durationTicks,
            boolean infinite,
            byte category
    ) {
    }

    public record ScanPayload(
            int entityId,
            boolean hasAttackDamage,
            float attackDamage,
            byte tameState,
            String ownerName,
            boolean hasVillagerData,
            Identifier professionId,
            int villagerLevel,
            boolean hasMountStats,
            float mountSpeedBlocksPerSec,
            float mountJumpBlocks,
            List<EffectEntry> effects
    ) {
    }

    private VitalScanMath() {
    }

    /**
     * Converts Minecraft's GENERIC_MOVEMENT_SPEED attribute on a controllable ground mount
     * into steady-state horizontal speed in blocks/second using vanilla ground friction (0.6 * 0.91 = 0.546)
     * and full forward input (0.98).
     */
    public static double computeHorseSpeedBlocksPerSec(double movementSpeedAttr) {
        if (movementSpeedAttr <= 0.0 || !Double.isFinite(movementSpeedAttr)) {
            return 0.0;
        }
        return movementSpeedAttr * (20.0 * 0.98 / 0.454);
    }

    /**
     * Simulates Minecraft's exact per-tick vertical horse jump trajectory (drag 0.98, gravity 0.08)
     * to compute maximum jump height in blocks from HORSE_JUMP_STRENGTH.
     */
    public static double computeHorseJumpBlocks(double jumpStrengthAttr) {
        if (jumpStrengthAttr <= 0.0 || !Double.isFinite(jumpStrengthAttr)) {
            return 0.0;
        }
        double height = 0.0;
        double vy = jumpStrengthAttr;
        for (int tick = 0; tick < 128 && vy > 0.0; tick++) {
            height += vy;
            vy = (vy - 0.08) * 0.98;
        }
        return height;
    }

    public static String formatEffectDuration(int durationTicks, boolean infinite) {
        if (infinite || durationTicks < 0) {
            return "∞";
        }
        int totalSeconds = Math.max(0, (durationTicks + 19) / 20);
        if (totalSeconds >= 60) {
            return String.format(Locale.ROOT, "%d:%02d", totalSeconds / 60, totalSeconds % 60);
        }
        return totalSeconds + "s";
    }

    public static String formatAmplifierSuffix(int amplifier) {
        if (amplifier <= 0) {
            return "";
        }
        if (amplifier < ROMAN_LEVELS.length) {
            return " " + ROMAN_LEVELS[amplifier];
        }
        return " Lv." + (amplifier + 1);
    }

    public static String formatCompactStat(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }
}
