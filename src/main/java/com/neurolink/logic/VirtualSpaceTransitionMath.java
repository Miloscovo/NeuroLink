package com.neurolink.logic;

/**
 * Pure deterministic curves, fog/sky blending, wave fronts, and bottom-up/top-down assembly scheduling
 * for seamless Neural Network Space dive entry and mirror reverse exit transitions:
 * 1) Pre-dive 32-block cyber-grid conversion wave & atmosphere cross-fade in reality (1000ms),
 * 2) Chunk-gated flatten & dissolve + horizon fog relaxation into superflat Neural Network Space (900ms),
 * 3) Forward bottom-up streamed build materialization (750-1200ms),
 * 4) Mirror reverse exit: top-down disassembly + rising reality contour & fog gather inside Neural Network Space
 *    (650-900ms), followed by seamless reality swap with 32m -> 0m inward receding wave (800ms).
 */
public final class VirtualSpaceTransitionMath {
    public static final byte PACKET_PRE_DIVE = 0;
    public static final byte PACKET_ABORT = 1;
    public static final byte PACKET_ENTER_VIRTUAL = 2;
    public static final byte PACKET_EXIT_VIRTUAL = 3;
    public static final byte PACKET_BUILD_ASSEMBLY = 4;
    public static final byte PACKET_PRE_EXIT = 5;

    public static final long PRE_DIVE_DURATION_MS = 1000L;
    public static final int PRE_DIVE_TICKS = 20;
    public static final float PRE_DIVE_RADIUS_BLOCKS = 32.0f;
    public static final float PRE_DIVE_WAVE_BAND = 4.6f;

    public static final long FLATTEN_DURATION_MS = 900L;
    public static final float FLATTEN_WAVE_BAND = 5.4f;
    public static final float SEAMLESS_HORIZON_FOG_END = 34.0f;

    public static final long SAFETY_FLOOR_SETTLE_MS = 150L;
    public static final long SAFETY_FLOOR_FADE_MS = 350L;
    public static final long SAFETY_FLOOR_MAX_WAIT_MS = 1800L;

    public static final long ASSEMBLY_DELAY_AFTER_ENTER_MS = 700L;
    public static final int ASSEMBLY_DELAY_TICKS = 14;
    public static final int MIN_ASSEMBLY_TICKS = 15;
    public static final int MAX_ASSEMBLY_TICKS = 24;

    public static final long PRE_EXIT_WITH_BUILD_DURATION_MS = 900L;
    public static final int PRE_EXIT_WITH_BUILD_TICKS = 18;
    public static final long PRE_EXIT_NO_BUILD_DURATION_MS = 650L;
    public static final int PRE_EXIT_NO_BUILD_TICKS = 13;

    public static final long EXIT_DURATION_MS = 800L;
    public static final double ENTITY_OVERLAP_AVOID_RADIUS = 1.2;

    private VirtualSpaceTransitionMath() {
    }

    /**
     * Reality pre-dive cyber-grid conversion coverage [0..1] for exposed surfaces within 32 blocks.
     * Reaches full 1.0 across the entire 32-block sphere before {@link #PRE_DIVE_DURATION_MS}.
     */
    public static float computePreDiveWaveIntensity(float distanceBlocks, long elapsedMs) {
        if (distanceBlocks < 0.0f || distanceBlocks > PRE_DIVE_RADIUS_BLOCKS || elapsedMs < 0L) {
            return 0.0f;
        }
        if (elapsedMs >= PRE_DIVE_DURATION_MS) {
            return 1.0f;
        }
        float p = smoothstep((float) elapsedMs / (float) PRE_DIVE_DURATION_MS);
        float waveRadius = p * (PRE_DIVE_RADIUS_BLOCKS + PRE_DIVE_WAVE_BAND);
        float raw = (waveRadius - distanceBlocks) / PRE_DIVE_WAVE_BAND;
        return smoothstep(raw);
    }

    /**
     * Luminous frontier highlight [0..1] along the expanding pre-dive cyber-grid wavefront.
     */
    public static float computePreDiveWaveFrontier(float distanceBlocks, long elapsedMs) {
        if (distanceBlocks < 0.0f || distanceBlocks > PRE_DIVE_RADIUS_BLOCKS || elapsedMs <= 0L || elapsedMs >= PRE_DIVE_DURATION_MS) {
            return 0.0f;
        }
        float rawProgress = clamp01((float) elapsedMs / (float) PRE_DIVE_DURATION_MS);
        float waveCenter = smoothstep(rawProgress) * (PRE_DIVE_RADIUS_BLOCKS + PRE_DIVE_WAVE_BAND) - PRE_DIVE_WAVE_BAND * 0.45f;
        float fade = Math.min(clamp01(rawProgress / 0.10f), clamp01((1.0f - rawProgress) / 0.12f));
        return bellCurve(distanceBlocks, waveCenter, 2.5f) * fade;
    }

    /**
     * Cross-fade factor [0..1] for blending reality sky & fog color into Virtual Space's dark cyber horizon
     * during PRE_DIVE_GRID. Locks to 1.0 slightly before teleport so there is zero sky flash across the seam.
     */
    public static float computePreDiveAtmosphereBlend(long elapsedMs) {
        if (elapsedMs <= 0L) {
            return 0.0f;
        }
        long lockMs = (long) (PRE_DIVE_DURATION_MS * 0.90f);
        if (elapsedMs >= lockMs) {
            return 1.0f;
        }
        return smoothstep((float) elapsedMs / (float) lockMs);
    }

    /**
     * Reverse sky & fog blend [1..0] when exiting Virtual Space back to reality.
     */
    public static float computeExitAtmosphereBlend(long elapsedMs) {
        if (elapsedMs <= 0L) {
            return 1.0f;
        }
        if (elapsedMs >= EXIT_DURATION_MS) {
            return 0.0f;
        }
        return 1.0f - smoothstep((float) elapsedMs / (float) EXIT_DURATION_MS);
    }

    /**
     * Computes reality-side fog end distance pulled inward cleanly toward {@link #SEAMLESS_HORIZON_FOG_END}
     * so blocks beyond the 32-block cyber-grid radius dissolve into matching horizon mist before dimension swap.
     */
    public static float computeBlendedHorizonFogEnd(float vanillaFogEnd, float atmosphereBlend) {
        if (vanillaFogEnd <= 0.0f) {
            return SEAMLESS_HORIZON_FOG_END;
        }
        float target = Math.min(vanillaFogEnd, SEAMLESS_HORIZON_FOG_END);
        return lerp(clamp01(atmosphereBlend), vanillaFogEnd, target);
    }

    /**
     * Computes Virtual-Space-side fog end distance starting identically at {@link #SEAMLESS_HORIZON_FOG_END}
     * and smoothly relaxing back out to {@code vanillaFogEnd} as terrain flattens.
     */
    public static float computeVirtualEntryFogEnd(float vanillaFogEnd, long elapsedMs) {
        if (elapsedMs <= 0L) {
            return Math.min(vanillaFogEnd, SEAMLESS_HORIZON_FOG_END);
        }
        long relaxMs = 750L;
        if (elapsedMs >= relaxMs) {
            return vanillaFogEnd;
        }
        float targetStart = Math.min(vanillaFogEnd, SEAMLESS_HORIZON_FOG_END);
        return lerp(smoothstep((float) elapsedMs / (float) relaxMs), targetStart, vanillaFogEnd);
    }

    /**
     * Vertical flattening factor [1..0] collapsing the captured 3D reality cyber-grid contours smoothly
     * onto the flat ground horizon over {@link #FLATTEN_DURATION_MS}.
     */
    public static float computeFlattenHeightScale(long elapsedMs) {
        if (elapsedMs <= 0L) {
            return 1.0f;
        }
        if (elapsedMs >= FLATTEN_DURATION_MS) {
            return 0.0f;
        }
        float p = clamp01((float) elapsedMs / (float) FLATTEN_DURATION_MS);
        return 1.0f - smoothstep(p / 0.78f);
    }

    /**
     * Dissolve opacity [1..0] for the captured reality cyber-grid silhouette inside Virtual Space.
     */
    public static float computeFlattenSnapshotAlpha(long elapsedMs) {
        if (elapsedMs < 0L || elapsedMs >= FLATTEN_DURATION_MS) {
            return 0.0f;
        }
        float p = clamp01((float) elapsedMs / (float) FLATTEN_DURATION_MS);
        if (p <= 0.30f) {
            return 1.0f;
        }
        return 1.0f - smoothstep((p - 0.30f) / 0.70f);
    }

    /**
     * Chunk-gated safety floor opacity [0..1] preventing any void flash while Virtual Space chunks upload
     * and Sodium finishes building meshes, then smoothly fading out once ready.
     */
    public static float computeChunkGatedSafetyFloorAlpha(
            boolean chunksReady,
            long elapsedSinceEnterMs,
            long elapsedSinceChunksReadyMs
    ) {
        if (elapsedSinceEnterMs < 0L) {
            return 0.0f;
        }
        if (!chunksReady) {
            if (elapsedSinceEnterMs < SAFETY_FLOOR_MAX_WAIT_MS) {
                return 1.0f;
            }
            long over = elapsedSinceEnterMs - SAFETY_FLOOR_MAX_WAIT_MS;
            if (over >= SAFETY_FLOOR_FADE_MS) {
                return 0.0f;
            }
            return 1.0f - smoothstep((float) over / (float) SAFETY_FLOOR_FADE_MS);
        }
        if (elapsedSinceChunksReadyMs < SAFETY_FLOOR_SETTLE_MS) {
            return 1.0f;
        }
        long fadeElapsed = elapsedSinceChunksReadyMs - SAFETY_FLOOR_SETTLE_MS;
        if (fadeElapsed >= SAFETY_FLOOR_FADE_MS) {
            return 0.0f;
        }
        return 1.0f - smoothstep((float) fadeElapsed / (float) SAFETY_FLOOR_FADE_MS);
    }

    /**
     * Outward horizon pulse wave intensity [0..1] across the flattening grid.
     */
    public static float computeFlattenWaveGlow(float horizDist, long elapsedMs) {
        if (horizDist < 0.0f || horizDist > PRE_DIVE_RADIUS_BLOCKS + 4.0f || elapsedMs <= 0L || elapsedMs >= FLATTEN_DURATION_MS) {
            return 0.0f;
        }
        float p = clamp01((float) elapsedMs / (float) FLATTEN_DURATION_MS);
        float center = smoothstep(p) * (PRE_DIVE_RADIUS_BLOCKS + 4.0f);
        float env = 1.0f - smoothstep((p - 0.55f) / 0.45f);
        return bellCurve(horizDist, center, 3.4f) * env;
    }

    public static int computeAssemblyTickCount(int height) {
        int safeH = Math.max(1, height);
        return Math.max(MIN_ASSEMBLY_TICKS, Math.min(MAX_ASSEMBLY_TICKS, 12 + safeH / 2));
    }

    public static long computeAssemblyDurationMs(int height) {
        return computeAssemblyTickCount(height) * 50L;
    }

    public static int computeLayersPlacedAtStep(int totalHeight, int step, int totalSteps) {
        if (totalHeight <= 0 || step <= 0 || totalSteps <= 0) {
            return 0;
        }
        if (step >= totalSteps) {
            return totalHeight;
        }
        return Math.min(totalHeight, (int) Math.ceil((double) step * (double) totalHeight / (double) totalSteps));
    }

    public static float computeAssemblyScanYNormalized(long elapsedMs, long durationMs) {
        if (elapsedMs <= 0L || durationMs <= 0L) {
            return 0.0f;
        }
        if (elapsedMs >= durationMs) {
            return 1.0f;
        }
        return smoothstep((float) elapsedMs / (float) durationMs);
    }

    public static float computeAssemblyBeamAlpha(long elapsedMs, long durationMs) {
        if (elapsedMs < 0L || durationMs <= 0L || elapsedMs >= durationMs) {
            return 0.0f;
        }
        float p = clamp01((float) elapsedMs / (float) durationMs);
        float inFade = smoothstep(p / 0.08f);
        float outFade = smoothstep((1.0f - p) / 0.14f);
        return Math.min(inFade, outFade);
    }

    /**
     * Reverse dissolve overlay intensity [1..0] when returning from Neural Network Space to reality.
     */
    public static float computeExitDissolveAlpha(long elapsedMs) {
        if (elapsedMs < 0L || elapsedMs >= EXIT_DURATION_MS) {
            return 0.0f;
        }
        return 1.0f - smoothstep((float) elapsedMs / (float) EXIT_DURATION_MS);
    }

    public static long computePreExitDurationMs(boolean hasBuild) {
        return hasBuild ? PRE_EXIT_WITH_BUILD_DURATION_MS : PRE_EXIT_NO_BUILD_DURATION_MS;
    }

    public static int computePreExitTickCount(boolean hasBuild) {
        return hasBuild ? PRE_EXIT_WITH_BUILD_TICKS : PRE_EXIT_NO_BUILD_TICKS;
    }

    /**
     * Smooth player homing factor [0..1] during Stage 1 pre-exit return to origin center.
     */
    public static float computePreExitHomingProgress(long elapsedMs, long durationMs) {
        if (elapsedMs <= 0L || durationMs <= 0L) {
            return 0.0f;
        }
        if (elapsedMs >= durationMs) {
            return 1.0f;
        }
        return smoothstep((float) elapsedMs / (float) durationMs);
    }

    /**
     * Mirror vertical rise factor [0..1] raising captured reality terrain & grass contours out of the flat grid
     * during Stage 1 pre-exit inside Neural Network Space. Reaches full 1.0 slightly before teleport.
     */
    public static float computeReverseHeightScale(long elapsedMs, long durationMs) {
        if (elapsedMs <= 0L || durationMs <= 0L) {
            return 0.0f;
        }
        float p = clamp01((float) elapsedMs / (float) durationMs);
        if (p <= 0.12f) {
            return 0.0f;
        }
        if (p >= 0.92f) {
            return 1.0f;
        }
        return smoothstep((p - 0.12f) / 0.80f);
    }

    /**
     * Opacity fade-in [0..1] for the rising reality cyber-grid silhouette during Stage 1 pre-exit.
     */
    public static float computeReverseSnapshotAlpha(long elapsedMs, long durationMs) {
        if (elapsedMs <= 0L || durationMs <= 0L) {
            return 0.0f;
        }
        float p = clamp01((float) elapsedMs / (float) durationMs);
        if (p >= 0.45f) {
            return 1.0f;
        }
        return smoothstep(p / 0.45f);
    }

    /**
     * Inward contracting cyber pulse wave intensity [0..1] across the floor during Stage 1 pre-exit.
     */
    public static float computeReverseWaveGlow(float horizDist, long elapsedMs, long durationMs) {
        if (horizDist < 0.0f || horizDist > PRE_DIVE_RADIUS_BLOCKS + 4.0f || elapsedMs <= 0L || durationMs <= 0L || elapsedMs >= durationMs) {
            return 0.0f;
        }
        float p = clamp01((float) elapsedMs / (float) durationMs);
        float center = (1.0f - smoothstep(p)) * (PRE_DIVE_RADIUS_BLOCKS + 4.0f);
        float env = Math.min(smoothstep(p / 0.15f), smoothstep((1.0f - p) / 0.20f));
        return bellCurve(horizDist, center, 3.4f) * env;
    }

    /**
     * Tightens Neural Network Space horizon fog inward back down to {@link #SEAMLESS_HORIZON_FOG_END}
     * before returning to reality so distant horizon silhouettes match seamlessly at swap.
     */
    public static float computePreExitFogEnd(float vanillaFogEnd, long elapsedMs, long durationMs) {
        if (vanillaFogEnd <= 0.0f || durationMs <= 0L) {
            return SEAMLESS_HORIZON_FOG_END;
        }
        float target = Math.min(vanillaFogEnd, SEAMLESS_HORIZON_FOG_END);
        if (elapsedMs <= 0L) {
            return vanillaFogEnd;
        }
        long lockMs = (long) (durationMs * 0.90f);
        if (elapsedMs >= lockMs) {
            return target;
        }
        return lerp(smoothstep((float) elapsedMs / (float) lockMs), vanillaFogEnd, target);
    }

    /**
     * Top-down scanning beam Y position [1..0] for pre-exit build disassembly.
     */
    public static float computePreExitDisassemblyScanYNormalized(long elapsedMs, long durationMs) {
        if (elapsedMs <= 0L || durationMs <= 0L) {
            return 1.0f;
        }
        if (elapsedMs >= durationMs) {
            return 0.0f;
        }
        return 1.0f - smoothstep((float) elapsedMs / (float) durationMs);
    }

    public static float computePreExitDisassemblyBeamAlpha(long elapsedMs, long durationMs) {
        return computeAssemblyBeamAlpha(elapsedMs, durationMs);
    }

    /**
     * Mirror of {@link #computeLayersPlacedAtStep} for top-down server-side layer disassembly.
     */
    public static int computeDisassemblyRemainingLayersAtStep(int totalHeight, int step, int totalSteps) {
        if (totalHeight <= 0 || totalSteps <= 0) {
            return 0;
        }
        if (step <= 0) {
            return totalHeight;
        }
        if (step >= totalSteps) {
            return 0;
        }
        return Math.max(0, totalHeight - computeLayersPlacedAtStep(totalHeight, step, totalSteps));
    }

    /**
     * Stage 2 reality-side receding cyber-grid wave coverage [1..0] shrinking inward from 32m -> 0m
     * as an exact time-mirror of {@link #computePreDiveWaveIntensity}.
     */
    public static float computeExitWaveIntensity(float distanceBlocks, long elapsedMs) {
        if (distanceBlocks < 0.0f || distanceBlocks > PRE_DIVE_RADIUS_BLOCKS) {
            return 0.0f;
        }
        if (elapsedMs <= 0L) {
            return 1.0f;
        }
        if (elapsedMs >= EXIT_DURATION_MS) {
            return 0.0f;
        }
        float p = smoothstep((float) elapsedMs / (float) EXIT_DURATION_MS);
        float waveRadius = (1.0f - p) * (PRE_DIVE_RADIUS_BLOCKS + PRE_DIVE_WAVE_BAND);
        float raw = (waveRadius - distanceBlocks) / PRE_DIVE_WAVE_BAND;
        return smoothstep(raw);
    }

    /**
     * Returns true when a point (such as camera or player position) lies within {@code radius} blocks
     * of an axis-aligned entity bounding box.
     */
    public static boolean isPointWithinExpandedBounds(
            double minX, double minY, double minZ,
            double maxX, double maxY, double maxZ,
            double px, double py, double pz,
            double radius
    ) {
        if (radius < 0.0) {
            return false;
        }
        return px >= minX - radius && px <= maxX + radius
                && py >= minY - radius && py <= maxY + radius
                && pz >= minZ - radius && pz <= maxZ + radius;
    }

    /**
     * Luminous frontier highlight [0..1] along the inward-receding Stage 2 exit restoration wave.
     */
    public static float computeExitWaveFrontier(float distanceBlocks, long elapsedMs) {
        if (distanceBlocks < 0.0f || distanceBlocks > PRE_DIVE_RADIUS_BLOCKS || elapsedMs <= 0L || elapsedMs >= EXIT_DURATION_MS) {
            return 0.0f;
        }
        float rawProgress = clamp01((float) elapsedMs / (float) EXIT_DURATION_MS);
        float waveCenter = (1.0f - smoothstep(rawProgress)) * (PRE_DIVE_RADIUS_BLOCKS + PRE_DIVE_WAVE_BAND)
                - PRE_DIVE_WAVE_BAND * 0.45f;
        float fade = Math.min(clamp01(rawProgress / 0.12f), clamp01((1.0f - rawProgress) / 0.12f));
        return bellCurve(distanceBlocks, waveCenter, 2.5f) * fade;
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

    public static float lerp(float t, float a, float b) {
        return a + clamp01(t) * (b - a);
    }

    public static float smoothstep(float x) {
        float c = clamp01(x);
        return c * c * (3.0f - 2.0f * c);
    }

    public static float clamp01(float x) {
        return Math.max(0.0f, Math.min(1.0f, x));
    }
}
