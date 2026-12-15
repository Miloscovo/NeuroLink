package com.neurolink.logic;

/**
 * Pure deterministic timing and laser-sweep math for the Spatial Imprint confirmation sequence:
 * immediate dual-pass 3D holographic scan -> crisp lock-in fadeout.
 */
public final class SpatialImprintAnimationMath {
    public static final double VFX_BROADCAST_RADIUS = 48.0;

    public static final long SCAN_DURATION_MS = 1200L;
    public static final long LOCK_FADE_DURATION_MS = 300L;

    public static final long LOCK_FADE_START_MS = SCAN_DURATION_MS;
    public static final long TOTAL_DURATION_MS = LOCK_FADE_START_MS + LOCK_FADE_DURATION_MS;

    public enum Phase {
        SCANNING,
        LOCK_FADE,
        FINISHED
    }

    private SpatialImprintAnimationMath() {
    }

    public static Phase getPhase(long elapsedMs) {
        if (elapsedMs < 0L || elapsedMs >= TOTAL_DURATION_MS) {
            return Phase.FINISHED;
        }
        if (elapsedMs < LOCK_FADE_START_MS) {
            return Phase.SCANNING;
        }
        return Phase.LOCK_FADE;
    }

    public static float computeTotalProgress(long elapsedMs) {
        if (elapsedMs <= 0L) {
            return 0.0f;
        }
        if (elapsedMs >= TOTAL_DURATION_MS) {
            return 1.0f;
        }
        return (float) elapsedMs / (float) TOTAL_DURATION_MS;
    }

    public static float computePhaseProgress(long elapsedMs) {
        Phase phase = getPhase(elapsedMs);
        return switch (phase) {
            case SCANNING -> clamp01((float) elapsedMs / (float) SCAN_DURATION_MS);
            case LOCK_FADE -> clamp01((float) (elapsedMs - LOCK_FADE_START_MS) / (float) LOCK_FADE_DURATION_MS);
            case FINISHED -> 1.0f;
        };
    }

    /**
     * Normalized vertical scan-plane height [0..1] across the selection box during SCANNING:
     * climbs from bottom (0) to top (1) across [0..0.65], then performs a crisp top-down lock sweep [0.65..1.0].
     */
    public static float computeScanPlaneYNormalized(long elapsedMs) {
        if (getPhase(elapsedMs) != Phase.SCANNING) {
            return 0.0f;
        }
        float p = computePhaseProgress(elapsedMs);
        if (p <= 0.65f) {
            return smoothstep(p / 0.65f);
        }
        return 1.0f - smoothstep((p - 0.65f) / 0.35f);
    }

    /**
     * Normalized horizontal cross-sweep laser position [0..1] during SCANNING.
     */
    public static float computeCrossSweepNormalized(long elapsedMs) {
        if (getPhase(elapsedMs) != Phase.SCANNING) {
            return 0.0f;
        }
        return smoothstep(computePhaseProgress(elapsedMs));
    }

    /**
     * Overall scan-plane visibility envelope [0..1] during SCANNING.
     */
    public static float computeScanBeamAlpha(long elapsedMs) {
        if (getPhase(elapsedMs) != Phase.SCANNING) {
            return 0.0f;
        }
        float p = computePhaseProgress(elapsedMs);
        float inFade = smoothstep(p / 0.08f);
        float outFade = smoothstep((1.0f - p) / 0.10f);
        return Math.min(inFade, outFade);
    }

    /**
     * Lock-in residual glow envelope [0..1] during LOCK_FADE, fading smoothly to 0 at completion.
     */
    public static float computeLockHoldAlpha(long elapsedMs) {
        if (getPhase(elapsedMs) != Phase.LOCK_FADE) {
            return 0.0f;
        }
        return 1.0f - smoothstep(computePhaseProgress(elapsedMs));
    }

    /**
     * Target-block highlight intensity [0..1] inside the selection box as the laser planes sweep across it,
     * followed by a synchronized lock flash and brief LOCK_FADE decay.
     */
    public static float computeTargetBlockPulse(float normalizedY, float normalizedHoriz, long elapsedMs) {
        Phase phase = getPhase(elapsedMs);
        if (phase == Phase.LOCK_FADE) {
            return computeLockHoldAlpha(elapsedMs) * 0.45f;
        }
        if (phase != Phase.SCANNING) {
            return 0.0f;
        }
        float beamAlpha = computeScanBeamAlpha(elapsedMs);
        float scanP = computePhaseProgress(elapsedMs);
        float planeY = computeScanPlaneYNormalized(elapsedMs);
        float planeHoriz = computeCrossSweepNormalized(elapsedMs);

        float verticalProximity = bellCurve(normalizedY, planeY, 0.18f);
        float horizProximity = bellCurve(normalizedHoriz, planeHoriz, 0.16f) * 0.72f;
        float lockFlash = bellCurve(scanP, 0.90f, 0.09f) * 0.90f;
        return clamp01(Math.max(Math.max(verticalProximity, horizProximity), lockFlash) * beamAlpha);
    }

    /**
     * AR visor sweep prompt envelope [0..1] for the caster's HUD. Strictly 0 when FINISHED.
     */
    public static float computeHudSweepEnvelope(long elapsedMs) {
        Phase phase = getPhase(elapsedMs);
        return switch (phase) {
            case SCANNING -> smoothstep(computePhaseProgress(elapsedMs) / 0.15f);
            case LOCK_FADE -> 1.0f - smoothstep(computePhaseProgress(elapsedMs));
            case FINISHED -> 0.0f;
        };
    }

    private static float bellCurve(float x, float center, float radius) {
        if (radius <= 0.0f) {
            return 0.0f;
        }
        float d = Math.abs(x - center) / radius;
        if (d >= 1.0f) {
            return 0.0f;
        }
        float inv = 1.0f - d;
        return inv * inv;
    }

    public static float smoothstep(float x) {
        float c = clamp01(x);
        return c * c * (3.0f - 2.0f * c);
    }

    public static float clamp01(float x) {
        return Math.max(0.0f, Math.min(1.0f, x));
    }
}
