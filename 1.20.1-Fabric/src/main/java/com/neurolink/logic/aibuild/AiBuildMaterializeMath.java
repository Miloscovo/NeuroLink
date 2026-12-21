package com.neurolink.logic.aibuild;

/**
 * Pure deterministic timing and alpha curves for AI Build bottom-up cyber-grid materialization:
 * - Each newly placed non-air block stays in full Sculk Cyber-Grid for {@link #BLOCK_HOLD_MS},
 *   then smoothly fades to reveal the real Minecraft block over {@link #BLOCK_FADE_MS}.
 * - A horizontal cyan scanline tracks the active build frontier smoothly from bottom to top.
 */
public final class AiBuildMaterializeMath {
    public static final byte EVENT_START = 0;
    public static final byte EVENT_BATCH = 1;
    public static final byte EVENT_FINISH = 2;
    public static final byte EVENT_CLEAR = 3;

    public static final long BLOCK_HOLD_MS = 200L;
    public static final long BLOCK_FADE_MS = 650L;
    public static final long BLOCK_TOTAL_MS = BLOCK_HOLD_MS + BLOCK_FADE_MS;
    public static final long FINISH_LINGER_MS = 320L;
    public static final long BEAM_FADE_IN_MS = 140L;
    public static final long BEAM_FADE_OUT_MS = 280L;

    public static final float SHELL_FACE_NUDGE = 0.003f;
    public static final int MAX_OUTLINE_BOXES_PER_BLOCK = 8;

    private AiBuildMaterializeMath() {
    }

    /**
     * Cyber-grid shell opacity [0..1] for a block placed {@code ageMs} milliseconds ago.
     * Holds at {@code 1.0} for {@link #BLOCK_HOLD_MS}, then fades via smoothstep to {@code 0.0}.
     */
    public static float computeBlockGridAlpha(long ageMs) {
        if (ageMs < 0L) {
            return 1.0f;
        }
        if (ageMs <= BLOCK_HOLD_MS) {
            return 1.0f;
        }
        if (ageMs >= BLOCK_TOTAL_MS) {
            return 0.0f;
        }
        float t = (float) (ageMs - BLOCK_HOLD_MS) / (float) BLOCK_FADE_MS;
        return 1.0f - smoothstep(t);
    }

    /**
     * Extra cyan edge glow intensity [0..1] peaking right as the block starts dissolving out of grid form.
     */
    public static float computeBlockEdgeGlow(long ageMs) {
        if (ageMs < 0L || ageMs >= BLOCK_TOTAL_MS) {
            return 0.0f;
        }
        if (ageMs < BLOCK_HOLD_MS) {
            return 0.35f + 0.65f * ((float) ageMs / (float) BLOCK_HOLD_MS);
        }
        float t = (float) (ageMs - BLOCK_HOLD_MS) / (float) BLOCK_FADE_MS;
        return 1.0f - smoothstep(t);
    }

    public static boolean isBlockExpired(long ageMs) {
        return ageMs >= BLOCK_TOTAL_MS;
    }

    /**
     * Smoothly advances the horizontal scan plane height toward {@code targetY} using frame {@code deltaSec}.
     */
    public static double smoothBeamY(double currentY, double targetY, float deltaSec) {
        if (!Double.isFinite(currentY) || !Double.isFinite(targetY)) {
            return targetY;
        }
        float safeDt = Math.max(0.0f, Math.min(0.25f, deltaSec));
        double alpha = 1.0 - Math.exp(-10.0 * safeDt);
        double next = currentY + (targetY - currentY) * alpha;
        if (Math.abs(targetY - next) < 0.005) {
            return targetY;
        }
        return next;
    }

    /**
     * Opacity envelope [0..1] for the horizontal cyan scanline plane and wireframe box.
     */
    public static float computeBeamAlpha(boolean active, long sinceStartMs, long sinceFinishMs) {
        if (sinceStartMs < 0L) {
            return 0.0f;
        }
        float fadeIn = sinceStartMs >= BEAM_FADE_IN_MS
                ? 1.0f
                : smoothstep((float) sinceStartMs / (float) BEAM_FADE_IN_MS);
        if (active) {
            return fadeIn;
        }
        if (sinceFinishMs < 0L) {
            return fadeIn;
        }
        if (sinceFinishMs >= BEAM_FADE_OUT_MS) {
            return 0.0f;
        }
        return fadeIn * (1.0f - smoothstep((float) sinceFinishMs / (float) BEAM_FADE_OUT_MS));
    }

    public static float smoothstep(float x) {
        float t = Math.max(0.0f, Math.min(1.0f, x));
        return t * t * (3.0f - 2.0f * t);
    }
}
