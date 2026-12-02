package com.neurolink.logic;

/**
 * Pure procedural timing, FOV pulse, camera roll, and cyber-reboot overlay math
 * for Consciousness Projection connect and disconnect transitions.
 */
public final class ProjectionTransitionMath {
    public static final long CONNECT_DURATION_MS = 520L;
    public static final long DISCONNECT_NORMAL_DURATION_MS = 480L;
    public static final long DISCONNECT_BACKLASH_DURATION_MS = 620L;

    public static final double CONNECT_FOV_PEAK_DEG = 16.0;
    public static final double DISCONNECT_FOV_TROUGH_DEG = -12.0;
    public static final double BACKLASH_FOV_AMP_DEG = 14.0;
    public static final float BACKLASH_ROLL_AMP_DEG = 4.5f;

    public enum TransitionKind {
        NONE(0L),
        CONNECT(CONNECT_DURATION_MS),
        DISCONNECT_NORMAL(DISCONNECT_NORMAL_DURATION_MS),
        DISCONNECT_BACKLASH(DISCONNECT_BACKLASH_DURATION_MS);

        private final long durationMs;

        TransitionKind(long durationMs) {
            this.durationMs = durationMs;
        }

        public long durationMs() {
            return durationMs;
        }

        public boolean isDisconnect() {
            return this == DISCONNECT_NORMAL || this == DISCONNECT_BACKLASH;
        }
    }

    private ProjectionTransitionMath() {
    }

    public static float computeProgress(TransitionKind kind, long elapsedMs) {
        if (kind == null || kind == TransitionKind.NONE || kind.durationMs() <= 0L) {
            return 1.0f;
        }
        if (elapsedMs <= 0L) {
            return 0.0f;
        }
        return Math.min(1.0f, elapsedMs / (float) kind.durationMs());
    }

    /**
     * Computes alpha in [0, 1] for the initial ~150ms cyber-reboot blackout veil that
     * snaps closed immediately and rapidly reveals the target view.
     */
    public static float computeRebootVeilAlpha(TransitionKind kind, float progress) {
        if (kind == null || kind == TransitionKind.NONE || progress >= 1.0f) {
            return 0.0f;
        }
        float t = clamp01(progress);
        float peakRatio = kind == TransitionKind.DISCONNECT_BACKLASH ? 0.26f : 0.22f;
        float revealEnd = kind == TransitionKind.DISCONNECT_BACKLASH ? 0.62f : 0.54f;
        float peakAlpha = switch (kind) {
            case CONNECT -> 0.92f;
            case DISCONNECT_NORMAL -> 0.88f;
            case DISCONNECT_BACKLASH -> 0.95f;
            case NONE -> 0.0f;
        };

        if (t <= 0.06f) {
            return peakAlpha * smoothstep(0.0f, 0.06f, t);
        }
        if (t <= peakRatio) {
            return peakAlpha;
        }
        if (t < revealEnd) {
            float fade = 1.0f - smoothstep(peakRatio, revealEnd, t);
            return peakAlpha * fade;
        }
        return 0.0f;
    }

    /**
     * Computes horizontal/vertical iris shutter opening progress in [0, 1] starting after the initial flash.
     */
    public static float computeApertureOpenProgress(TransitionKind kind, float progress) {
        if (kind == null || kind == TransitionKind.NONE || progress >= 1.0f) {
            return 1.0f;
        }
        float t = clamp01(progress);
        float start = kind == TransitionKind.DISCONNECT_BACKLASH ? 0.22f : 0.18f;
        float end = kind == TransitionKind.DISCONNECT_BACKLASH ? 0.68f : 0.58f;
        return smoothstep(start, end, t);
    }

    /**
     * Computes residual AR scanline & pulse alpha in [0, 1] spanning the full transition.
     */
    public static float computePulseOverlayAlpha(TransitionKind kind, float progress) {
        if (kind == null || kind == TransitionKind.NONE || progress >= 1.0f) {
            return 0.0f;
        }
        float t = clamp01(progress);
        float fadeIn = smoothstep(0.0f, 0.08f, t);
        float fadeOut = 1.0f - smoothstep(0.32f, 1.0f, t);
        return clamp01(fadeIn * fadeOut);
    }

    /**
     * Computes FOV offset in degrees:
     * - CONNECT: quick warp-in peak (+16 deg) settling smoothly to 0
     * - DISCONNECT_NORMAL: pull-back trough (-12 deg) settling smoothly to 0
     * - DISCONNECT_BACKLASH: damped oscillation settling smoothly to 0
     */
    public static double computeFovOffsetDegrees(TransitionKind kind, float progress) {
        if (kind == null || kind == TransitionKind.NONE || progress <= 0.0f || progress >= 1.0f) {
            return 0.0;
        }
        float t = clamp01(progress);
        float attack = smoothstep(0.0f, 0.12f, t);
        // Normalized so attack * (1 - t)^2 peaks cleanly near t = 0.12 with value ~0.7744
        double decay = Math.pow(1.0 - t, 2.0) / 0.7744;

        return switch (kind) {
            case CONNECT -> CONNECT_FOV_PEAK_DEG * attack * decay;
            case DISCONNECT_NORMAL -> DISCONNECT_FOV_TROUGH_DEG * attack * decay;
            case DISCONNECT_BACKLASH -> BACKLASH_FOV_AMP_DEG * attack * Math.pow(1.0 - t, 1.7)
                    * (-Math.cos(t * Math.PI * 5.0));
            case NONE -> 0.0;
        };
    }

    /**
     * Computes subtle damped camera Z-roll in degrees (only active during overload backlash disconnect).
     */
    public static float computeCameraRollDegrees(TransitionKind kind, float progress) {
        if (kind != TransitionKind.DISCONNECT_BACKLASH || progress <= 0.0f || progress >= 1.0f) {
            return 0.0f;
        }
        float t = clamp01(progress);
        float attack = smoothstep(0.0f, 0.08f, t);
        double envelope = Math.pow(1.0 - t, 1.8);
        return (float) (BACKLASH_ROLL_AMP_DEG * attack * envelope * Math.sin(t * Math.PI * 6.0));
    }

    /**
     * Computes cockpit expansion factor on connect so HUD waits for the reboot veil opening.
     */
    public static float computeConnectCockpitReveal(float progress) {
        return smoothstep(0.18f, 0.95f, clamp01(progress));
    }

    /**
     * Computes normal visor telemetry reveal factor after disconnecting.
     */
    public static float computeReturnTelemetryReveal(float progress) {
        return smoothstep(0.28f, 1.0f, clamp01(progress));
    }

    private static float clamp01(float value) {
        if (Float.isNaN(value) || value <= 0.0f) {
            return 0.0f;
        }
        return Math.min(1.0f, value);
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        if (edge1 <= edge0) {
            return x >= edge1 ? 1.0f : 0.0f;
        }
        float t = clamp01((x - edge0) / (edge1 - edge0));
        return t * t * (3.0f - 2.0f * t);
    }
}
