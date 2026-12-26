package com.neurolink.logic;

import com.neurolink.logic.DangerScanRules.ValidationResult;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DangerScanRulesTest {
    @Test
    void waveRadiusRespectsBoundsAndEaseOutMonotonicity() {
        double maxR = 24.0;
        long dur = 1100L;

        assertEquals(0.0, DangerScanRules.computeWaveRadius(-50L, dur, maxR), 1e-6);
        assertEquals(0.0, DangerScanRules.computeWaveRadius(0L, dur, maxR), 1e-6);
        assertEquals(maxR, DangerScanRules.computeWaveRadius(dur, dur, maxR), 1e-6);
        assertEquals(maxR, DangerScanRules.computeWaveRadius(dur + 500L, dur, maxR), 1e-6);
        assertEquals(0.0, DangerScanRules.computeWaveRadius(100L, 0L, maxR), 1e-6);
        assertEquals(0.0, DangerScanRules.computeWaveRadius(100L, dur, 0.0), 1e-6);

        double prev = -1.0;
        for (long t = 0; t <= dur; t += 100L) {
            double r = DangerScanRules.computeWaveRadius(t, dur, maxR);
            assertTrue(r >= prev, "Wave radius must be monotonically increasing");
            prev = r;
        }
        // Ease-out expands faster than linear halfway through
        assertTrue(DangerScanRules.computeWaveRadius(dur / 2, dur, maxR) > maxR * 0.5);
    }

    @Test
    void waveAlphaFadesInHoldsAndFadesOut() {
        assertEquals(0.0, DangerScanRules.computeWaveAlpha(-0.1), 1e-6);
        assertEquals(0.0, DangerScanRules.computeWaveAlpha(0.0), 1e-6);
        assertEquals(0.5, DangerScanRules.computeWaveAlpha(0.05), 1e-6);
        assertEquals(1.0, DangerScanRules.computeWaveAlpha(0.10), 1e-6);
        assertEquals(1.0, DangerScanRules.computeWaveAlpha(0.50), 1e-6);
        assertEquals(1.0, DangerScanRules.computeWaveAlpha(0.70), 1e-6);
        double late = DangerScanRules.computeWaveAlpha(0.85);
        assertTrue(late > 0.0 && late < 1.0);
        assertEquals(0.0, DangerScanRules.computeWaveAlpha(1.0), 1e-6);
        assertEquals(0.0, DangerScanRules.computeWaveAlpha(1.5), 1e-6);
    }

    @Test
    void revealDelayOrdersNearToFarAndInvertsWaveCurve() {
        double maxR = 24.0;
        long dur = 1100L;

        assertEquals(0L, DangerScanRules.computeRevealDelayMs(0.0, maxR, dur));
        assertEquals(0L, DangerScanRules.computeRevealDelayMs(-2.0, maxR, dur));
        assertEquals(dur, DangerScanRules.computeRevealDelayMs(maxR, maxR, dur));
        assertEquals(dur, DangerScanRules.computeRevealDelayMs(maxR + 10.0, maxR, dur));

        long near = DangerScanRules.computeRevealDelayMs(4.0, maxR, dur);
        long mid = DangerScanRules.computeRevealDelayMs(12.0, maxR, dur);
        long far = DangerScanRules.computeRevealDelayMs(22.0, maxR, dur);
        assertTrue(near < mid && mid < far, "Closer targets must reveal strictly before farther targets");

        double waveAtMid = DangerScanRules.computeWaveRadius(mid, dur, maxR);
        assertEquals(12.0, waveAtMid, 0.25);
    }

    @Test
    void outlineActivationWindowAndEndFadePulse() {
        long revealAt = 5000L;
        long duration = DangerScanRules.OUTLINE_DURATION_MS;

        assertFalse(DangerScanRules.isTargetOutlineActive(revealAt - 1L, revealAt, duration));
        assertTrue(DangerScanRules.isTargetOutlineActive(revealAt, revealAt, duration));
        assertTrue(DangerScanRules.isTargetOutlineActive(revealAt + duration - 1L, revealAt, duration));
        assertFalse(DangerScanRules.isTargetOutlineActive(revealAt + duration, revealAt, duration));

        assertEquals(
                DangerScanRules.OUTLINE_COLOR_PRIMARY,
                DangerScanRules.computeOutlineColor(revealAt, revealAt, duration)
        );
        assertEquals(
                DangerScanRules.OUTLINE_COLOR_PRIMARY,
                DangerScanRules.computeOutlineColor(revealAt + duration - DangerScanRules.OUTLINE_FADE_WINDOW_MS, revealAt, duration)
        );

        int fading = DangerScanRules.computeOutlineColor(revealAt + duration - 300L, revealAt, duration);
        assertNotEquals(DangerScanRules.OUTLINE_COLOR_PRIMARY, fading);
        assertEquals(
                DangerScanRules.OUTLINE_COLOR_FADE,
                DangerScanRules.computeOutlineColor(revealAt + duration, revealAt, duration)
        );
    }

    @Test
    void validateScanAttemptCoversAllBranchesInOrder() {
        assertEquals(ValidationResult.NO_CHIP, DangerScanRules.validateScanAttempt(false, true, false, false, 100, 3, 0));
        assertEquals(ValidationResult.NO_CHIP, DangerScanRules.validateScanAttempt(true, false, false, false, 100, 3, 0));
        assertEquals(ValidationResult.DETACHED, DangerScanRules.validateScanAttempt(true, true, true, false, 100, 3, 0));
        assertEquals(ValidationResult.DETACHED, DangerScanRules.validateScanAttempt(true, true, false, true, 100, 3, 0));
        assertEquals(ValidationResult.ON_COOLDOWN, DangerScanRules.validateScanAttempt(true, true, false, false, 0, 3, 40));
        assertEquals(ValidationResult.NO_ENERGY, DangerScanRules.validateScanAttempt(true, true, false, false, 2, 3, 0));
        assertEquals(ValidationResult.OK, DangerScanRules.validateScanAttempt(true, true, false, false, 3, 3, 0));
        assertEquals(ValidationResult.OK, DangerScanRules.validateScanAttempt(true, true, false, false, 0, 0, 0));
    }

    @Test
    void terrainCyberWaveHelpersClampSegmentsBandAndStepConnections() {
        assertEquals(0x33E6FF, DangerScanRules.WAVE_COLOR_PRIMARY);
        assertEquals(0xFF3B30, DangerScanRules.PING_COLOR_PRIMARY);

        assertEquals(DangerScanRules.TERRAIN_RING_MIN_SEGMENTS, DangerScanRules.computeRingSegmentCount(0.0));
        assertEquals(DangerScanRules.TERRAIN_RING_MIN_SEGMENTS, DangerScanRules.computeRingSegmentCount(3.0));
        int midSegs = DangerScanRules.computeRingSegmentCount(12.0);
        assertTrue(midSegs > DangerScanRules.TERRAIN_RING_MIN_SEGMENTS && midSegs < DangerScanRules.TERRAIN_RING_MAX_SEGMENTS);
        assertEquals(DangerScanRules.TERRAIN_RING_MAX_SEGMENTS, DangerScanRules.computeRingSegmentCount(48.0));

        assertEquals(0.0, DangerScanRules.computeTrailingBandFactor(10.0, 20.0, 2.6), 1e-6);
        assertEquals(0.0, DangerScanRules.computeTrailingBandFactor(20.1, 20.0, 2.6), 1e-6);
        assertEquals(1.0, DangerScanRules.computeTrailingBandFactor(20.0, 20.0, 2.6), 1e-6);
        double midBand = DangerScanRules.computeTrailingBandFactor(18.7, 20.0, 2.6);
        assertEquals(0.25, midBand, 1e-6);

        assertTrue(DangerScanRules.shouldConnectTerrainStep(64.0, 66.5, DangerScanRules.TERRAIN_STEP_MAX_DY));
        assertFalse(DangerScanRules.shouldConnectTerrainStep(64.0, 67.0, DangerScanRules.TERRAIN_STEP_MAX_DY));
        assertFalse(DangerScanRules.shouldConnectTerrainStep(Double.NaN, 64.0, DangerScanRules.TERRAIN_STEP_MAX_DY));
    }
}
