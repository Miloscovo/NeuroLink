package com.neurolink.logic;

/**
 * Pure, loader-free math, timing, color, and validation rules for the Danger Warning Chip's
 * active tactical pulse scan.
 */
public final class DangerScanRules {
    public static final double DEFAULT_RADIUS = 24.0;
    public static final int DEFAULT_ENERGY_COST = 3;
    public static final int DEFAULT_COOLDOWN_TICKS = 200;
    public static final long WAVE_DURATION_MS = 1100L;
    public static final long OUTLINE_DURATION_MS = 6000L;
    public static final long OUTLINE_FADE_WINDOW_MS = 1500L;
    public static final long RESULT_HUD_HOLD_MS = 2500L;
    public static final long PING_RING_DURATION_MS = 320L;
    public static final long PING_SOUND_THROTTLE_MS = 90L;
    public static final int MAX_TARGETS = 64;
    public static final int OUTLINE_COLOR_PRIMARY = 0xFF3333;
    public static final int OUTLINE_COLOR_FADE = 0xAA2222;
    public static final int WAVE_COLOR_PRIMARY = 0x33E6FF;
    public static final int WAVE_COLOR_SECONDARY = 0x14A6CC;
    public static final int WAVE_CORE_HIGHLIGHT = 0xD8FAFF;
    public static final int PING_COLOR_PRIMARY = 0xFF3B30;
    public static final int PING_COLOR_SECONDARY = 0xFF6B4A;
    public static final int TERRAIN_SEARCH_HALF_HEIGHT = 8;
    public static final double TERRAIN_BAND_WIDTH = 2.6;
    public static final double TERRAIN_STEP_MAX_DY = 2.5;
    public static final double TERRAIN_SURFACE_LIFT = 0.035;
    public static final int TERRAIN_RING_MIN_SEGMENTS = 64;
    public static final int TERRAIN_RING_MAX_SEGMENTS = 192;
    public static final double EASE_OUT_EXPONENT = 2.2;

    public enum ValidationResult {
        OK,
        NO_CHIP,
        DETACHED,
        NO_ENERGY,
        ON_COOLDOWN
    }

    private DangerScanRules() {
    }

    /**
     * Computes the expanding spherical pulse radius using an ease-out curve {@code 1 - (1 - t)^2.2}.
     */
    public static double computeWaveRadius(long elapsedMs, long durationMs, double maxRadius) {
        if (!Double.isFinite(maxRadius) || maxRadius <= 0.0 || durationMs <= 0L || elapsedMs <= 0L) {
            return 0.0;
        }
        if (elapsedMs >= durationMs) {
            return maxRadius;
        }
        double t = (double) elapsedMs / (double) durationMs;
        double eased = 1.0 - Math.pow(1.0 - t, EASE_OUT_EXPONENT);
        return maxRadius * Math.max(0.0, Math.min(1.0, eased));
    }

    /**
     * Computes normalized wave opacity: quick fade-in across [0, 0.10], hold across [0.10, 0.70],
     * and smooth fade-out across [0.70, 1.00].
     */
    public static double computeWaveAlpha(double progress) {
        if (!Double.isFinite(progress) || progress <= 0.0 || progress >= 1.0) {
            return 0.0;
        }
        if (progress < 0.10) {
            return progress / 0.10;
        }
        if (progress > 0.70) {
            double fadeT = (1.0 - progress) / 0.30;
            return fadeT * fadeT * (3.0 - 2.0 * fadeT);
        }
        return 1.0;
    }

    /**
     * Inverts the ease-out wave curve to compute when the expanding wavefront reaches a target
     * at {@code targetDistance}, producing near-to-far staggered reveal delays.
     */
    public static long computeRevealDelayMs(double targetDistance, double maxRadius, long waveDurationMs) {
        if (!Double.isFinite(targetDistance) || !Double.isFinite(maxRadius)
                || targetDistance <= 0.0 || maxRadius <= 0.0 || waveDurationMs <= 0L) {
            return 0L;
        }
        if (targetDistance >= maxRadius) {
            return waveDurationMs;
        }
        double ratio = Math.max(0.0, Math.min(1.0, targetDistance / maxRadius));
        double t = 1.0 - Math.pow(1.0 - ratio, 1.0 / EASE_OUT_EXPONENT);
        long delay = Math.round(t * waveDurationMs);
        return Math.max(0L, Math.min(waveDurationMs, delay));
    }

    public static boolean isTargetOutlineActive(long nowMs, long revealAtMs, long outlineDurationMs) {
        if (outlineDurationMs <= 0L) {
            return false;
        }
        return nowMs >= revealAtMs && nowMs < revealAtMs + outlineDurationMs;
    }

    /**
     * Returns {@link #OUTLINE_COLOR_PRIMARY} during most of the highlight window, then applies a
     * subtle pulse toward {@link #OUTLINE_COLOR_FADE} during the final 1500ms.
     */
    public static int computeOutlineColor(long nowMs, long revealAtMs, long outlineDurationMs) {
        if (outlineDurationMs <= 0L) {
            return OUTLINE_COLOR_PRIMARY;
        }
        long expireAtMs = revealAtMs + outlineDurationMs;
        long remainingMs = expireAtMs - nowMs;
        if (remainingMs >= OUTLINE_FADE_WINDOW_MS) {
            return OUTLINE_COLOR_PRIMARY;
        }
        if (remainingMs <= 0L) {
            return OUTLINE_COLOR_FADE;
        }
        double fadeProgress = 1.0 - ((double) remainingMs / (double) OUTLINE_FADE_WINDOW_MS);
        double pulse = 0.5 + 0.5 * Math.sin(fadeProgress * Math.PI * 6.0);
        double blend = Math.max(0.0, Math.min(1.0, fadeProgress * (0.55 + 0.45 * pulse)));
        return lerpRgb(OUTLINE_COLOR_PRIMARY, OUTLINE_COLOR_FADE, blend);
    }

    public static ValidationResult validateScanAttempt(
            boolean hasInterface,
            boolean hasChip,
            boolean detached,
            boolean spectator,
            int energy,
            int energyCost,
            int cooldownRemainingTicks
    ) {
        if (!hasInterface || !hasChip) {
            return ValidationResult.NO_CHIP;
        }
        if (detached || spectator) {
            return ValidationResult.DETACHED;
        }
        if (cooldownRemainingTicks > 0) {
            return ValidationResult.ON_COOLDOWN;
        }
        if (energy < Math.max(0, energyCost)) {
            return ValidationResult.NO_ENERGY;
        }
        return ValidationResult.OK;
    }

    /**
     * Computes adaptive contour ring segments so the terrain-hugging scan line maintains roughly
     * 0.65-block horizontal sampling resolution across small and large scan radii.
     */
    public static int computeRingSegmentCount(double radius) {
        if (!Double.isFinite(radius) || radius <= 0.0) {
            return TERRAIN_RING_MIN_SEGMENTS;
        }
        int computed = (int) Math.ceil((2.0 * Math.PI * radius) / 0.65);
        return Math.max(TERRAIN_RING_MIN_SEGMENTS, Math.min(TERRAIN_RING_MAX_SEGMENTS, computed));
    }

    /**
     * Computes normalized intensity inside the trailing terrain band {@code [waveRadius - bandWidth, waveRadius]}.
     * Returns 0 outside the band and ramps quadratically toward 1 at the sharp leading edge.
     */
    public static double computeTrailingBandFactor(double distance, double waveRadius, double bandWidth) {
        if (!Double.isFinite(distance) || !Double.isFinite(waveRadius) || !Double.isFinite(bandWidth)
                || bandWidth <= 0.0 || waveRadius <= 0.0) {
            return 0.0;
        }
        double inner = waveRadius - bandWidth;
        if (distance < inner || distance > waveRadius) {
            return 0.0;
        }
        double t = (distance - inner) / bandWidth;
        t = Math.max(0.0, Math.min(1.0, t));
        return t * t;
    }

    public static boolean shouldConnectTerrainStep(double yA, double yB, double maxStepDy) {
        if (!Double.isFinite(yA) || !Double.isFinite(yB) || !Double.isFinite(maxStepDy) || maxStepDy < 0.0) {
            return false;
        }
        return Math.abs(yB - yA) <= maxStepDy;
    }

    private static int lerpRgb(int fromHex, int toHex, double t) {
        int r0 = (fromHex >> 16) & 0xFF;
        int g0 = (fromHex >> 8) & 0xFF;
        int b0 = fromHex & 0xFF;
        int r1 = (toHex >> 16) & 0xFF;
        int g1 = (toHex >> 8) & 0xFF;
        int b1 = toHex & 0xFF;
        int r = (int) Math.round(r0 + (r1 - r0) * t);
        int g = (int) Math.round(g0 + (g1 - g0) * t);
        int b = (int) Math.round(b0 + (b1 - b0) * t);
        return (Math.max(0, Math.min(255, r)) << 16)
                | (Math.max(0, Math.min(255, g)) << 8)
                | Math.max(0, Math.min(255, b));
    }
}
