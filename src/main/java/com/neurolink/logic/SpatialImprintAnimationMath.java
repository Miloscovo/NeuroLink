package com.neurolink.logic;

/**
 * Pure deterministic wave, timing, and laser-sweep math for the Spatial Imprint
 * confirmation sequence: surrounding cyber-grid expansion -> neural laser scan -> grid retraction.
 */
public final class SpatialImprintAnimationMath {
    public static final float SURROUNDING_GRID_RADIUS = 12.0f;
    public static final float WAVE_BAND_BLOCKS = 2.6f;
    public static final double VFX_BROADCAST_RADIUS = 48.0;

    public static final long EXPAND_DURATION_MS = 750L;
    public static final long SCAN_DURATION_MS = 1200L;
    public static final long RETRACT_DURATION_MS = 550L;

    public static final long SCAN_START_MS = EXPAND_DURATION_MS;
    public static final long RETRACT_START_MS = SCAN_START_MS + SCAN_DURATION_MS;
    public static final long TOTAL_DURATION_MS = RETRACT_START_MS + RETRACT_DURATION_MS;

    public enum Phase {
        EXPANDING,
        SCANNING,
        RETRACTING,
        FINISHED
    }

    private SpatialImprintAnimationMath() {
    }

    public static Phase getPhase(long elapsedMs) {
        if (elapsedMs < 0L || elapsedMs >= TOTAL_DURATION_MS) {
            return Phase.FINISHED;
        }
        if (elapsedMs < SCAN_START_MS) {
            return Phase.EXPANDING;
        }
        if (elapsedMs < RETRACT_START_MS) {
            return Phase.SCANNING;
        }
        return Phase.RETRACTING;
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
            case EXPANDING -> clamp01((float) elapsedMs / (float) EXPAND_DURATION_MS);
            case SCANNING -> clamp01((float) (elapsedMs - SCAN_START_MS) / (float) SCAN_DURATION_MS);
            case RETRACTING -> clamp01((float) (elapsedMs - RETRACT_START_MS) / (float) RETRACT_DURATION_MS);
            case FINISHED -> 1.0f;
        };
    }

    /**
     * Euclidean 3D distance from a block coordinate to the nearest block inside [min..max].
     * Returns 0 for blocks inside the selection bounding box, and >= 1.0 for blocks strictly outside.
     */
    public static float distanceOutsideSelectionBox(
            int x, int y, int z,
            int minX, int minY, int minZ,
            int maxX, int maxY, int maxZ
    ) {
        int dx = 0;
        if (x < minX) {
            dx = minX - x;
        } else if (x > maxX) {
            dx = x - maxX;
        }
        int dy = 0;
        if (y < minY) {
            dy = minY - y;
        } else if (y > maxY) {
            dy = y - maxY;
        }
        int dz = 0;
        if (z < minZ) {
            dz = minZ - z;
        } else if (z > maxZ) {
            dz = z - maxZ;
        }
        if (dx == 0 && dy == 0 && dz == 0) {
            return 0.0f;
        }
        return (float) Math.sqrt((double) dx * dx + (double) dy * dy + (double) dz * dz);
    }

    /**
     * Computes how strongly a surrounding block at distance {@code distanceBlocks} (> 0)
     * should appear converted into the Sculk Cyber Grid overlay [0..1].
     * Blocks inside the selection (distance <= 0) or outside {@link #SURROUNDING_GRID_RADIUS} always return 0.
     */
    public static float computeSurroundingGridIntensity(float distanceBlocks, long elapsedMs) {
        if (distanceBlocks <= 0.0f || distanceBlocks > SURROUNDING_GRID_RADIUS) {
            return 0.0f;
        }
        Phase phase = getPhase(elapsedMs);
        return switch (phase) {
            case EXPANDING -> {
                float p = smoothstep(computePhaseProgress(elapsedMs));
                float waveRadius = p * (SURROUNDING_GRID_RADIUS + WAVE_BAND_BLOCKS);
                float raw = (waveRadius - distanceBlocks) / WAVE_BAND_BLOCKS;
                yield smoothstep(raw);
            }
            case SCANNING -> 1.0f;
            case RETRACTING -> {
                float p = smoothstep(computePhaseProgress(elapsedMs));
                float maxFront = SURROUNDING_GRID_RADIUS + WAVE_BAND_BLOCKS;
                float recedeFront = maxFront * (1.0f - p);
                float raw = (recedeFront - distanceBlocks) / WAVE_BAND_BLOCKS;
                yield smoothstep(raw);
            }
            case FINISHED -> 0.0f;
        };
    }

    /**
     * Computes a crisp leading/trailing energy-frontier glow [0..1] propagating across the
     * surrounding blocks during wave expansion, harmonic scan ripples, and wave retraction.
     */
    public static float computeWaveEdgeGlow(float distanceBlocks, long elapsedMs) {
        if (distanceBlocks <= 0.0f || distanceBlocks > SURROUNDING_GRID_RADIUS) {
            return 0.0f;
        }
        Phase phase = getPhase(elapsedMs);
        return switch (phase) {
            case EXPANDING -> {
                float rawProgress = computePhaseProgress(elapsedMs);
                float p = smoothstep(rawProgress);
                float waveCenter = p * (SURROUNDING_GRID_RADIUS + WAVE_BAND_BLOCKS) - WAVE_BAND_BLOCKS * 0.45f;
                float edgeFade = Math.min(clamp01(rawProgress / 0.12f), clamp01((1.0f - rawProgress) / 0.14f));
                yield bellCurve(distanceBlocks, waveCenter, 1.35f) * edgeFade;
            }
            case SCANNING -> {
                float scanP = computePhaseProgress(elapsedMs);
                float rippleCenter = scanP * (SURROUNDING_GRID_RADIUS + 2.0f);
                yield bellCurve(distanceBlocks, rippleCenter, 2.2f) * 0.35f;
            }
            case RETRACTING -> {
                float rawProgress = computePhaseProgress(elapsedMs);
                float p = smoothstep(rawProgress);
                float maxFront = SURROUNDING_GRID_RADIUS + WAVE_BAND_BLOCKS;
                float recedeCenter = maxFront * (1.0f - p) - WAVE_BAND_BLOCKS * 0.45f;
                float edgeFade = Math.min(clamp01(rawProgress / 0.10f), clamp01((1.0f - rawProgress) / 0.14f));
                yield bellCurve(distanceBlocks, recedeCenter, 1.35f) * 0.85f * edgeFade;
            }
            case FINISHED -> 0.0f;
        };
    }

    /**
     * Normalized vertical scan-plane height [0..1] across the selection box during SCANNING:
     * climbs from bottom (0) to top (1) across [0..0.65], then performs a crisp top-down lock sweep [0.65..1.0].
     */
    public static float computeScanPlaneYNormalized(long elapsedMs) {
        Phase phase = getPhase(elapsedMs);
        if (phase != Phase.SCANNING) {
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
     * Overall scan-plane visibility envelope [0..1], smoothly fading in and out at SCANNING edges.
     */
    public static float computeScanBeamAlpha(long elapsedMs) {
        if (getPhase(elapsedMs) != Phase.SCANNING) {
            return 0.0f;
        }
        float p = computePhaseProgress(elapsedMs);
        float inFade = smoothstep(p / 0.10f);
        float outFade = smoothstep((1.0f - p) / 0.12f);
        return Math.min(inFade, outFade);
    }

    /**
     * Target-block highlight intensity [0..1] inside the selection box as the laser planes sweep across it
     * plus a synchronized final capture pulse near the end of the scan window.
     */
    public static float computeTargetBlockPulse(float normalizedY, float normalizedHoriz, long elapsedMs) {
        if (getPhase(elapsedMs) != Phase.SCANNING) {
            return 0.0f;
        }
        float beamAlpha = computeScanBeamAlpha(elapsedMs);
        float scanP = computePhaseProgress(elapsedMs);
        float planeY = computeScanPlaneYNormalized(elapsedMs);
        float planeHoriz = computeCrossSweepNormalized(elapsedMs);

        float verticalProximity = bellCurve(normalizedY, planeY, 0.18f);
        float horizProximity = bellCurve(normalizedHoriz, planeHoriz, 0.16f) * 0.72f;
        float lockFlash = bellCurve(scanP, 0.90f, 0.08f) * 0.85f;
        return clamp01(Math.max(Math.max(verticalProximity, horizProximity), lockFlash) * beamAlpha);
    }

    /**
     * AR visor sweep prompt envelope [0..1] for the caster's HUD. Strictly 0 when FINISHED.
     */
    public static float computeHudSweepEnvelope(long elapsedMs) {
        Phase phase = getPhase(elapsedMs);
        return switch (phase) {
            case EXPANDING -> smoothstep(computePhaseProgress(elapsedMs) / 0.35f) * 0.65f;
            case SCANNING -> {
                float p = computePhaseProgress(elapsedMs);
                yield 0.65f + 0.35f * Math.min(smoothstep(p / 0.2f), 1.0f);
            }
            case RETRACTING -> 1.0f - smoothstep(computePhaseProgress(elapsedMs));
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
