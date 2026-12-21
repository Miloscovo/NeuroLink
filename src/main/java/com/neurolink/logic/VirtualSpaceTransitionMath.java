package com.neurolink.logic;

/**
 * Pure deterministic curves, fog/sky blending, wave fronts, and bottom-up/top-down assembly scheduling
 * for seamless Neural Network Space dive entry and mirror reverse exit transitions:
 * 1) Pre-dive 48-block cyber-grid conversion wave + smooth low-terrain upward lift to foot plane (1400ms),
 * 2) Chunk-gated flatten & dissolve + horizon fog relaxation into superflat Neural Network Space (900ms),
 * 3) Forward bottom-up streamed build materialization (750-1200ms),
 * 4) Mirror reverse exit: if a build is present, complete top-down disassembly first (900ms) + calm flat-grid
 *    buffer (150ms) before starting rising reality contour, entities, wave & fog gather (650ms),
 *    followed by seamless reality swap with low-terrain descent & 48m -> 0m receding wave (1050ms).
 */
public final class VirtualSpaceTransitionMath {
    public static final byte PACKET_PRE_DIVE = 0;
    public static final byte PACKET_ABORT = 1;
    public static final byte PACKET_ENTER_VIRTUAL = 2;
    public static final byte PACKET_EXIT_VIRTUAL = 3;
    public static final byte PACKET_BUILD_ASSEMBLY = 4;
    public static final byte PACKET_PRE_EXIT = 5;

    public static final long PRE_DIVE_DURATION_MS = 1400L;
    public static final int PRE_DIVE_TICKS = 28;
    public static final long PRE_DIVE_WAVE_DURATION_MS = 950L;
    public static final float PRE_DIVE_RADIUS_BLOCKS = 48.0f;
    public static final float PRE_DIVE_WAVE_BAND = 4.6f;
    public static final float PRE_DIVE_VEGETATION_WAVE_BAND = 1.4f;
    public static final float VEGETATION_CROSS_MIN = 0.02f;
    public static final float VEGETATION_CROSS_MAX = 0.98f;
    public static final float VEGETATION_MICRO_STAGGER_STEP = 0.00045f;

    public static final long FLATTEN_DURATION_MS = 900L;
    public static final float FLATTEN_WAVE_BAND = 5.4f;
    public static final float SEAMLESS_HORIZON_FOG_END = 50.0f;

    public static final long SAFETY_FLOOR_SETTLE_MS = 150L;
    public static final long SAFETY_FLOOR_FADE_MS = 350L;
    public static final long SAFETY_FLOOR_MAX_WAIT_MS = 1800L;

    public static final long ASSEMBLY_DELAY_AFTER_ENTER_MS = 700L;
    public static final int ASSEMBLY_DELAY_TICKS = 14;
    public static final int MIN_ASSEMBLY_TICKS = 15;
    public static final int MAX_ASSEMBLY_TICKS = 24;

    public static final long PRE_EXIT_DISASSEMBLY_DURATION_MS = 900L;
    public static final int PRE_EXIT_DISASSEMBLY_TICKS = 18;
    public static final long PRE_EXIT_BUFFER_DURATION_MS = 150L;
    public static final int PRE_EXIT_BUFFER_TICKS = 3;
    public static final long PRE_EXIT_NO_BUILD_DURATION_MS = 650L;
    public static final int PRE_EXIT_NO_BUILD_TICKS = 13;
    public static final long PRE_EXIT_WITH_BUILD_DURATION_MS =
            PRE_EXIT_DISASSEMBLY_DURATION_MS + PRE_EXIT_BUFFER_DURATION_MS + PRE_EXIT_NO_BUILD_DURATION_MS;
    public static final int PRE_EXIT_WITH_BUILD_TICKS =
            PRE_EXIT_DISASSEMBLY_TICKS + PRE_EXIT_BUFFER_TICKS + PRE_EXIT_NO_BUILD_TICKS;

    public static final long EXIT_DURATION_MS = 1050L;
    public static final long EXIT_WAVE_DELAY_MS = 320L;
    public static final float LIFT_SURFACE_OFFSET = 0.003f;
    public static final double ENTITY_OVERLAP_AVOID_RADIUS = 1.2;
    public static final double ENTITY_OVERLAP_DEADZONE_RADIUS = 0.8;
    public static final double ENTITY_CAMERA_CORE_CLIP_RADIUS = 0.35;
    public static final long ENTITY_PRE_DIVE_DEADZONE_FADE_MS = 240L;
    public static final long ENTITY_EXIT_DEADZONE_FADE_MS = 280L;
    public static final long EXIT_ENTITY_CROSSFADE_MS = 260L;
    public static final double EXIT_ENTITY_MATCH_RADIUS = 0.85;
    public static final float ENTITY_SCAN_RING_HALF_BAND = 0.24f;
    public static final double PRE_DIVE_FOV_PULL_DEG = -5.5;
    public static final double VIRTUAL_ENTRY_FOV_OVERSHOOT_DEG = 2.5;
    public static final double PRE_EXIT_FOV_PULL_DEG = -4.0;
    public static final long SWAP_SYNC_PULSE_DURATION_MS = 260L;
    public static final float SWAP_SYNC_PULSE_MAX_ALPHA = 0.16f;
    public static final float VISOR_VIGNETTE_MAX_ALPHA = 0.28f;

    private VirtualSpaceTransitionMath() {
    }

    /**
     * Reality pre-dive cyber-grid conversion coverage [0..1] for exposed surfaces within 48 blocks.
     * Completes full 0..48m coverage by {@link #PRE_DIVE_WAVE_DURATION_MS} so low terrain can lift cleanly afterward.
     */
    public static float computePreDiveWaveIntensity(float distanceBlocks, long elapsedMs) {
        return computePreDiveBandIntensity(distanceBlocks, elapsedMs, PRE_DIVE_WAVE_BAND);
    }

    /**
     * Crisp, fast-locking pre-dive coverage [0..1] for vegetation so green grass turns opaque immediately
     * when touched by the wavefront instead of fading semi-transparently across the full band.
     */
    public static float computePreDiveVegetationWaveIntensity(float distanceBlocks, long elapsedMs) {
        return computePreDiveBandIntensity(distanceBlocks, elapsedMs, PRE_DIVE_VEGETATION_WAVE_BAND);
    }

    private static float computePreDiveBandIntensity(float distanceBlocks, long elapsedMs, float bandWidth) {
        if (distanceBlocks < 0.0f || distanceBlocks > PRE_DIVE_RADIUS_BLOCKS || elapsedMs < 0L) {
            return 0.0f;
        }
        if (elapsedMs >= PRE_DIVE_WAVE_DURATION_MS) {
            return 1.0f;
        }
        float p = smoothstep((float) elapsedMs / (float) PRE_DIVE_WAVE_DURATION_MS);
        float waveRadius = p * (PRE_DIVE_RADIUS_BLOCKS + PRE_DIVE_WAVE_BAND);
        return smoothstep((waveRadius - distanceBlocks) / Math.max(0.1f, bandWidth));
    }

    /**
     * Luminous frontier highlight [0..1] along the expanding pre-dive cyber-grid wavefront.
     */
    public static float computePreDiveWaveFrontier(float distanceBlocks, long elapsedMs) {
        if (distanceBlocks < 0.0f || distanceBlocks > PRE_DIVE_RADIUS_BLOCKS
                || elapsedMs <= 0L || elapsedMs >= PRE_DIVE_WAVE_DURATION_MS) {
            return 0.0f;
        }
        float rawProgress = clamp01((float) elapsedMs / (float) PRE_DIVE_WAVE_DURATION_MS);
        float waveCenter = smoothstep(rawProgress) * (PRE_DIVE_RADIUS_BLOCKS + PRE_DIVE_WAVE_BAND) - PRE_DIVE_WAVE_BAND * 0.45f;
        float fade = Math.min(clamp01(rawProgress / 0.10f), clamp01((1.0f - rawProgress) / 0.12f));
        return bellCurve(distanceBlocks, waveCenter, 2.5f) * fade;
    }

    /**
     * Smooth upward lift progress [0..1] raising terrain & slopes below player level up to foot plane (y = 0)
     * in reality after the cyber-grid wave passes over each distance ring, reaching full 1.0 before swap.
     */
    public static float computePreDiveLowLiftFactor(float distanceBlocks, long elapsedMs) {
        if (distanceBlocks < 0.0f || distanceBlocks > PRE_DIVE_RADIUS_BLOCKS || elapsedMs <= 0L) {
            return 0.0f;
        }
        float normD = clamp01(distanceBlocks / PRE_DIVE_RADIUS_BLOCKS);
        long startMs = 450L + Math.round(normD * 420.0f);
        long endMs = startMs + 480L;
        if (elapsedMs <= startMs) {
            return 0.0f;
        }
        if (elapsedMs >= endMs) {
            return 1.0f;
        }
        return smoothstep((float) (elapsedMs - startMs) / 480.0f);
    }

    /**
     * Raises vertex height below the player's foot plane smoothly up toward {@link #LIFT_SURFACE_OFFSET},
     * leaving terrain at or above foot level untouched.
     */
    public static float computeLowLiftedY(float origY, float liftFactor) {
        if (origY >= LIFT_SURFACE_OFFSET || liftFactor <= 0.0f) {
            return origY;
        }
        return lerp(clamp01(liftFactor), origY, LIFT_SURFACE_OFFSET);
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

    public static long computePreExitDisassemblyDurationMs(boolean hasBuild) {
        return hasBuild ? PRE_EXIT_DISASSEMBLY_DURATION_MS : 0L;
    }

    public static int computePreExitDisassemblyTickCount(boolean hasBuild) {
        return hasBuild ? PRE_EXIT_DISASSEMBLY_TICKS : 0;
    }

    public static long computePreExitTerrainStartMs(boolean hasBuild) {
        return hasBuild ? PRE_EXIT_DISASSEMBLY_DURATION_MS + PRE_EXIT_BUFFER_DURATION_MS : 0L;
    }

    public static long computePreExitTerrainDurationMs() {
        return PRE_EXIT_NO_BUILD_DURATION_MS;
    }

    public static long computePreExitTerrainElapsedMs(long elapsedMs, boolean hasBuild) {
        if (elapsedMs <= 0L) {
            return 0L;
        }
        long startMs = computePreExitTerrainStartMs(hasBuild);
        return elapsedMs <= startMs ? 0L : elapsedMs - startMs;
    }

    public static boolean isPreExitInTerrainPhase(long elapsedMs, boolean hasBuild) {
        return elapsedMs >= computePreExitTerrainStartMs(hasBuild);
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
     * Mirror low-terrain descent progress [1..0] in reality on exit: starts flush at foot plane (1.0)
     * and lowers depressed terrain smoothly back down to natural world height BEFORE the inward
     * receding wave exposes the real world underneath.
     */
    public static float computeExitLowLiftFactor(float distanceBlocks, long elapsedMs) {
        if (distanceBlocks < 0.0f || distanceBlocks > PRE_DIVE_RADIUS_BLOCKS) {
            return 0.0f;
        }
        if (elapsedMs <= 0L) {
            return 1.0f;
        }
        float normD = clamp01(distanceBlocks / PRE_DIVE_RADIUS_BLOCKS);
        long startMs = 20L + Math.round((1.0f - normD) * 240.0f);
        long endMs = startMs + 340L;
        if (elapsedMs <= startMs) {
            return 1.0f;
        }
        if (elapsedMs >= endMs) {
            return 0.0f;
        }
        return 1.0f - smoothstep((float) (elapsedMs - startMs) / 340.0f);
    }

    /**
     * Stage 2 reality-side receding cyber-grid wave coverage [1..0] shrinking inward from 48m -> 0m
     * after outer depressed terrain finishes settling back to reality elevation.
     */
    public static float computeExitWaveIntensity(float distanceBlocks, long elapsedMs) {
        return computeExitBandIntensity(distanceBlocks, elapsedMs, PRE_DIVE_WAVE_BAND);
    }

    /**
     * Crisp receding coverage [1..0] for vegetation so covered grass stays fully opaque right up until
     * the inward-sweeping frontier crosses it.
     */
    public static float computeExitVegetationWaveIntensity(float distanceBlocks, long elapsedMs) {
        return computeExitBandIntensity(distanceBlocks, elapsedMs, PRE_DIVE_VEGETATION_WAVE_BAND);
    }

    private static float computeExitBandIntensity(float distanceBlocks, long elapsedMs, float bandWidth) {
        if (distanceBlocks < 0.0f || distanceBlocks > PRE_DIVE_RADIUS_BLOCKS) {
            return 0.0f;
        }
        if (elapsedMs <= EXIT_WAVE_DELAY_MS) {
            return 1.0f;
        }
        if (elapsedMs >= EXIT_DURATION_MS) {
            return 0.0f;
        }
        float span = (float) (EXIT_DURATION_MS - EXIT_WAVE_DELAY_MS);
        float p = smoothstep((float) (elapsedMs - EXIT_WAVE_DELAY_MS) / span);
        float waveRadius = (1.0f - p) * (PRE_DIVE_RADIUS_BLOCKS + PRE_DIVE_WAVE_BAND);
        return smoothstep((waveRadius - distanceBlocks) / Math.max(0.1f, bandWidth));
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
        if (distanceBlocks < 0.0f || distanceBlocks > PRE_DIVE_RADIUS_BLOCKS
                || elapsedMs <= EXIT_WAVE_DELAY_MS || elapsedMs >= EXIT_DURATION_MS) {
            return 0.0f;
        }
        float span = (float) (EXIT_DURATION_MS - EXIT_WAVE_DELAY_MS);
        float rawProgress = clamp01((float) (elapsedMs - EXIT_WAVE_DELAY_MS) / span);
        float waveCenter = (1.0f - smoothstep(rawProgress)) * (PRE_DIVE_RADIUS_BLOCKS + PRE_DIVE_WAVE_BAND)
                - PRE_DIVE_WAVE_BAND * 0.45f;
        float fade = Math.min(clamp01(rawProgress / 0.12f), clamp01((1.0f - rawProgress) / 0.12f));
        return bellCurve(distanceBlocks, waveCenter, 2.5f) * fade;
    }

    /**
     * Holographic cyber-grid conversion mix [0..1] for surrounding entities during PRE_DIVE_GRID.
     */
    public static float computePreDiveEntityHologramMix(float distanceBlocks, long elapsedMs) {
        return computePreDiveVegetationWaveIntensity(distanceBlocks, elapsedMs);
    }

    /**
     * Reverse holographic mix [1..0] for surrounding reality entities during EXIT_DISSOLVE.
     */
    public static float computeExitEntityHologramMix(float distanceBlocks, long elapsedMs) {
        return computeExitVegetationWaveIntensity(distanceBlocks, elapsedMs);
    }

    /**
     * Smooth near-camera deadzone visibility [0..1] preventing sudden pop-out or pop-in on entry/exit.
     */
    public static float computeEntityOverlapFade(double cameraDist, boolean inCameraCore, long elapsedMs, boolean entering) {
        if (entering) {
            if (inCameraCore || cameraDist <= ENTITY_CAMERA_CORE_CLIP_RADIUS) {
                return 0.0f;
            }
            if (cameraDist >= ENTITY_OVERLAP_DEADZONE_RADIUS) {
                return 1.0f;
            }
            return 1.0f - smoothstep((float) elapsedMs / (float) ENTITY_PRE_DIVE_DEADZONE_FADE_MS);
        }
        if (cameraDist >= ENTITY_OVERLAP_DEADZONE_RADIUS && !inCameraCore) {
            return 1.0f;
        }
        long startFadeMs = Math.max(0L, EXIT_DURATION_MS - ENTITY_EXIT_DEADZONE_FADE_MS);
        if (inCameraCore && elapsedMs < EXIT_DURATION_MS - 140L) {
            return 0.0f;
        }
        if (elapsedMs <= startFadeMs) {
            return 0.0f;
        }
        if (elapsedMs >= EXIT_DURATION_MS) {
            return 1.0f;
        }
        return smoothstep((float) (elapsedMs - startFadeMs) / (float) ENTITY_EXIT_DEADZONE_FADE_MS);
    }

    /**
     * Visibility [0..1] for surrounding entities during PRE_DIVE_GRID (deadzone fades smoothly out,
     * while farther entities stay coherent to enter FLATTEN_TO_GRID collapse and dissolve naturally into fog past 50m).
     */
    public static float computePreDiveEntityVisibility(float distanceBlocks, double cameraDist, boolean inCameraCore, long elapsedMs) {
        return computeEntityOverlapFade(cameraDist, inCameraCore, elapsedMs, true);
    }

    /**
     * Visibility [0..1] for surrounding live entities during EXIT_DISSOLVE.
     */
    public static float computeExitEntityVisibility(float distanceBlocks, double cameraDist, boolean inCameraCore, long elapsedMs) {
        return computeExitEntityVisibility(distanceBlocks, cameraDist, inCameraCore, elapsedMs, true);
    }

    /**
     * Visibility [0..1] for surrounding live entities during EXIT_DISSOLVE, blending unmatched
     * moved/newly-spawned entities smoothly in while stationary entities hand off seamlessly at 1.0.
     */
    public static float computeExitEntityVisibility(
            float distanceBlocks,
            double cameraDist,
            boolean inCameraCore,
            long elapsedMs,
            boolean matchedStationarySnapshot
    ) {
        float deadzoneFade = computeEntityOverlapFade(cameraDist, inCameraCore, elapsedMs, false);
        float arrivalAlpha = computeExitLiveArrivalAlpha(elapsedMs, matchedStationarySnapshot);
        return clamp01(Math.min(deadzoneFade, arrivalAlpha));
    }

    /**
     * Opacity fade-out [1..0] over {@link #EXIT_ENTITY_CROSSFADE_MS} for stale Stage 1 entity
     * snapshot ghosts whose live entity wandered away or despawned before returning to reality.
     */
    public static float computeExitStaleGhostAlpha(long elapsedMs) {
        if (elapsedMs <= 0L) {
            return 1.0f;
        }
        if (elapsedMs >= EXIT_ENTITY_CROSSFADE_MS) {
            return 0.0f;
        }
        return 1.0f - smoothstep((float) elapsedMs / (float) EXIT_ENTITY_CROSSFADE_MS);
    }

    /**
     * Smooth condensation alpha [0..1] for live reality entities on exit; stationary entities that
     * matched their Stage 1 rising silhouette continue seamlessly at 1.0 while moved/new entities fade in.
     */
    public static float computeExitLiveArrivalAlpha(long elapsedMs, boolean matchedStationarySnapshot) {
        if (matchedStationarySnapshot) {
            return 1.0f;
        }
        if (elapsedMs <= 0L) {
            return 0.0f;
        }
        if (elapsedMs >= EXIT_ENTITY_CROSSFADE_MS) {
            return 1.0f;
        }
        return smoothstep((float) elapsedMs / (float) EXIT_ENTITY_CROSSFADE_MS);
    }

    /**
     * Luminous vertical scan-ring pulse envelope [0..1] as the cyber frontier sweeps over an entity.
     */
    public static float computeEntityScanRingIntensity(float distanceBlocks, long elapsedMs, boolean entering) {
        if (distanceBlocks < 0.0f || distanceBlocks > PRE_DIVE_RADIUS_BLOCKS) {
            return 0.0f;
        }
        if (entering) {
            if (elapsedMs <= 0L || elapsedMs >= PRE_DIVE_WAVE_DURATION_MS) {
                return 0.0f;
            }
            float rawProgress = clamp01((float) elapsedMs / (float) PRE_DIVE_WAVE_DURATION_MS);
            float waveCenter = smoothstep(rawProgress) * (PRE_DIVE_RADIUS_BLOCKS + PRE_DIVE_WAVE_BAND) - PRE_DIVE_WAVE_BAND * 0.45f;
            float env = Math.min(clamp01(rawProgress / 0.08f), clamp01((1.0f - rawProgress) / 0.10f));
            return bellCurve(distanceBlocks, waveCenter, 3.8f) * env;
        }
        if (elapsedMs <= EXIT_WAVE_DELAY_MS || elapsedMs >= EXIT_DURATION_MS) {
            return 0.0f;
        }
        float span = (float) (EXIT_DURATION_MS - EXIT_WAVE_DELAY_MS);
        float rawProgress = clamp01((float) (elapsedMs - EXIT_WAVE_DELAY_MS) / span);
        float waveCenter = (1.0f - smoothstep(rawProgress)) * (PRE_DIVE_RADIUS_BLOCKS + PRE_DIVE_WAVE_BAND) - PRE_DIVE_WAVE_BAND * 0.45f;
        float env = Math.min(clamp01(rawProgress / 0.10f), clamp01((1.0f - rawProgress) / 0.10f));
        return bellCurve(distanceBlocks, waveCenter, 3.8f) * env;
    }

    /**
     * Vertical normalized sweep position [0..1] across an entity's height during scan-ring transit
     * (bottom-to-top on entry, top-to-bottom on exit).
     */
    public static float computeEntityScanRingNormY(float distanceBlocks, long elapsedMs, boolean entering) {
        float sweepRadius = 3.8f;
        if (entering) {
            if (elapsedMs <= 0L) {
                return 0.0f;
            }
            if (elapsedMs >= PRE_DIVE_WAVE_DURATION_MS) {
                return 1.0f;
            }
            float rawProgress = clamp01((float) elapsedMs / (float) PRE_DIVE_WAVE_DURATION_MS);
            float waveCenter = smoothstep(rawProgress) * (PRE_DIVE_RADIUS_BLOCKS + PRE_DIVE_WAVE_BAND) - PRE_DIVE_WAVE_BAND * 0.45f;
            return smoothstep((waveCenter - distanceBlocks + sweepRadius) / (sweepRadius * 2.0f));
        }
        if (elapsedMs <= EXIT_WAVE_DELAY_MS) {
            return 1.0f;
        }
        if (elapsedMs >= EXIT_DURATION_MS) {
            return 0.0f;
        }
        float span = (float) (EXIT_DURATION_MS - EXIT_WAVE_DELAY_MS);
        float rawProgress = clamp01((float) (elapsedMs - EXIT_WAVE_DELAY_MS) / span);
        float waveCenter = (1.0f - smoothstep(rawProgress)) * (PRE_DIVE_RADIUS_BLOCKS + PRE_DIVE_WAVE_BAND) - PRE_DIVE_WAVE_BAND * 0.45f;
        return smoothstep((waveCenter - distanceBlocks + sweepRadius) / (sweepRadius * 2.0f));
    }

    /**
     * Vertical lift offset (>= 0) keeping low-terrain entities flush atop rising/descending cyber terrain.
     */
    public static float computeEntityLowLiftDelta(
            double entityBottomY,
            double anchorY,
            float distanceBlocks,
            long elapsedMs,
            boolean entering
    ) {
        if (entityBottomY >= anchorY) {
            return 0.0f;
        }
        float origRelY = (float) (entityBottomY - anchorY);
        float liftFactor = entering
                ? computePreDiveLowLiftFactor(distanceBlocks, elapsedMs)
                : computeExitLowLiftFactor(distanceBlocks, elapsedMs);
        return Math.max(0.0f, computeLowLiftedY(origRelY, liftFactor) - origRelY);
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

    /**
     * Exact minimum horizontal local bound guaranteeing rotated {@code tinted_cross} models ([0.05..0.95] + offset)
     * never protrude past cyber-grid coverage unless sealed behind an adjacent solid opaque block.
     */
    public static double computeVegetationLocalMinBound(double modelOffset, boolean fullyOccludedBySolid) {
        if (fullyOccludedBySolid) {
            return 0.0;
        }
        return Math.min(0.0, VEGETATION_CROSS_MIN + modelOffset);
    }

    /**
     * Exact maximum horizontal local bound enclosing {@code tinted_cross} models ([0.05..0.95] + offset).
     */
    public static double computeVegetationLocalMaxBound(double modelOffset, boolean fullyOccludedBySolid) {
        if (fullyOccludedBySolid) {
            return 1.0;
        }
        return Math.max(1.0, VEGETATION_CROSS_MAX + modelOffset);
    }

    /**
     * Full vertical upper bound ensuring tall grass/flower tips and positive vertical offsets remain enclosed.
     */
    public static double computeVegetationLocalMaxY(double rawOutlineMaxY, double modelOffsetY, boolean ceilingSolid) {
        if (ceilingSolid) {
            return 1.0;
        }
        return Math.max(1.0, Math.max(rawOutlineMaxY, 1.0) + Math.max(0.0, modelOffsetY) + 0.04);
    }

    /**
     * Tiny deterministic per-cell micro-offset [0.00045..0.00360] preventing Z-fighting when adjacent
     * expanded vegetation boxes overlap or abut solid block edges.
     */
    public static float computeVegetationMicroStagger(int x, int y, int z) {
        int hash = x * 73856093 ^ y * 19349663 ^ z * 83492791;
        return ((hash & 7) + 1) * VEGETATION_MICRO_STAGGER_STEP;
    }

    /**
     * Gentle FOV focus pull [0 -> -5.5 deg] during reality pre-dive transition.
     */
    public static double computePreDiveFovOffset(long elapsedMs) {
        if (elapsedMs <= 0L) {
            return 0.0;
        }
        if (elapsedMs >= PRE_DIVE_DURATION_MS) {
            return PRE_DIVE_FOV_PULL_DEG;
        }
        return smoothstep((float) elapsedMs / (float) PRE_DIVE_DURATION_MS) * PRE_DIVE_FOV_PULL_DEG;
    }

    /**
     * Opens continuously from {@link #PRE_DIVE_FOV_PULL_DEG} through a subtle release overshoot
     * and settles smoothly back to 0.0 as the superflat grid stabilizes.
     */
    public static double computeVirtualEntryFovOffset(long elapsedMs) {
        if (elapsedMs <= 0L) {
            return PRE_DIVE_FOV_PULL_DEG;
        }
        if (elapsedMs >= FLATTEN_DURATION_MS) {
            return 0.0;
        }
        float p = clamp01((float) elapsedMs / (float) FLATTEN_DURATION_MS);
        if (p <= 0.55f) {
            return lerp(smoothstep(p / 0.55f), (float) PRE_DIVE_FOV_PULL_DEG, (float) VIRTUAL_ENTRY_FOV_OVERSHOOT_DEG);
        }
        return lerp(smoothstep((p - 0.55f) / 0.45f), (float) VIRTUAL_ENTRY_FOV_OVERSHOOT_DEG, 0.0f);
    }

    /**
     * Mirror FOV pull [0 -> -4.0 deg] during Stage 1 pre-exit terrain reconstruction only.
     */
    public static double computePreExitFovOffset(long terrainElapsedMs, long terrainDurationMs) {
        if (terrainElapsedMs <= 0L || terrainDurationMs <= 0L) {
            return 0.0;
        }
        if (terrainElapsedMs >= terrainDurationMs) {
            return PRE_EXIT_FOV_PULL_DEG;
        }
        return smoothstep((float) terrainElapsedMs / (float) terrainDurationMs) * PRE_EXIT_FOV_PULL_DEG;
    }

    /**
     * Settles smoothly from {@link #PRE_EXIT_FOV_PULL_DEG} back to 0.0 on return to reality.
     */
    public static double computeExitFovOffset(long elapsedMs) {
        if (elapsedMs <= 0L) {
            return PRE_EXIT_FOV_PULL_DEG;
        }
        if (elapsedMs >= EXIT_DURATION_MS) {
            return 0.0;
        }
        return lerp(smoothstep((float) elapsedMs / (float) EXIT_DURATION_MS), (float) PRE_EXIT_FOV_PULL_DEG, 0.0f);
    }

    /**
     * Normalized edge-vignette alpha [0..{@link #VISOR_VIGNETTE_MAX_ALPHA}] ramping in before swap
     * or fading gently out afterward.
     */
    public static float computeVisorVignetteAlpha(float progress01, boolean rampIn) {
        float p = clamp01(progress01);
        float env = rampIn ? smoothstep(p / 0.25f) : (1.0f - smoothstep(p));
        return env * VISOR_VIGNETTE_MAX_ALPHA;
    }

    /**
     * Normalized vertical scanline position [0..1] sweeping top-to-bottom on entry and bottom-to-top on exit.
     */
    public static float computeVisorScanlineYNormalized(float progress01, boolean downward) {
        float s = smoothstep(progress01);
        return downward ? s : (1.0f - s);
    }

    /**
     * Subtle translucent cyan eye-sync shimmer triggered briefly right on dimension swap.
     */
    public static float computeSwapSyncPulseAlpha(long elapsedSinceSwapMs) {
        if (elapsedSinceSwapMs < 0L || elapsedSinceSwapMs >= SWAP_SYNC_PULSE_DURATION_MS) {
            return 0.0f;
        }
        float p = clamp01((float) elapsedSinceSwapMs / (float) SWAP_SYNC_PULSE_DURATION_MS);
        float env = p <= 0.20f ? smoothstep(p / 0.20f) : (1.0f - smoothstep((p - 0.20f) / 0.80f));
        return env * SWAP_SYNC_PULSE_MAX_ALPHA;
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
