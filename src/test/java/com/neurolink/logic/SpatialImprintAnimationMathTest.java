package com.neurolink.logic;

import com.neurolink.logic.SpatialImprintAnimationMath.Phase;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SpatialImprintAnimationMathTest {

    @Test
    void phasesStartImmediatelyWithScanningThenLockFadeAndFinish() {
        assertEquals(Phase.FINISHED, SpatialImprintAnimationMath.getPhase(-1L));
        assertEquals(Phase.SCANNING, SpatialImprintAnimationMath.getPhase(0L));
        assertEquals(Phase.SCANNING, SpatialImprintAnimationMath.getPhase(SpatialImprintAnimationMath.LOCK_FADE_START_MS - 1L));
        assertEquals(Phase.LOCK_FADE, SpatialImprintAnimationMath.getPhase(SpatialImprintAnimationMath.LOCK_FADE_START_MS));
        assertEquals(Phase.LOCK_FADE, SpatialImprintAnimationMath.getPhase(SpatialImprintAnimationMath.TOTAL_DURATION_MS - 1L));
        assertEquals(Phase.FINISHED, SpatialImprintAnimationMath.getPhase(SpatialImprintAnimationMath.TOTAL_DURATION_MS));
        assertEquals(1500L, SpatialImprintAnimationMath.TOTAL_DURATION_MS);
    }

    @Test
    void dualPassScanBeamSweepsUpAndDownAndClearsDuringLockFade() {
        assertEquals(0.0f, SpatialImprintAnimationMath.computeScanBeamAlpha(0L), 1e-6f);
        assertEquals(0.0f, SpatialImprintAnimationMath.computeScanPlaneYNormalized(0L), 1e-6f);

        long scanRisePeak = Math.round(SpatialImprintAnimationMath.SCAN_DURATION_MS * 0.65);
        assertEquals(1.0f, SpatialImprintAnimationMath.computeScanPlaneYNormalized(scanRisePeak), 0.02f);

        long scanMid = SpatialImprintAnimationMath.SCAN_DURATION_MS / 2L;
        assertEquals(1.0f, SpatialImprintAnimationMath.computeScanBeamAlpha(scanMid), 1e-4f);
        assertTrue(SpatialImprintAnimationMath.computeTargetBlockPulse(
                SpatialImprintAnimationMath.computeScanPlaneYNormalized(scanMid),
                0.5f,
                scanMid
        ) > 0.7f);

        assertEquals(0.0f, SpatialImprintAnimationMath.computeScanBeamAlpha(SpatialImprintAnimationMath.LOCK_FADE_START_MS), 1e-6f);
        assertEquals(0.0f, SpatialImprintAnimationMath.computeScanPlaneYNormalized(SpatialImprintAnimationMath.LOCK_FADE_START_MS), 1e-6f);
        assertEquals(0.0f, SpatialImprintAnimationMath.computeCrossSweepNormalized(SpatialImprintAnimationMath.LOCK_FADE_START_MS), 1e-6f);
    }

    @Test
    void lockFadeAndHudEnvelopeDecaySmoothlyAndReturnZeroAtEnd() {
        long lockStart = SpatialImprintAnimationMath.LOCK_FADE_START_MS;
        long lockMid = lockStart + SpatialImprintAnimationMath.LOCK_FADE_DURATION_MS / 2L;

        assertEquals(1.0f, SpatialImprintAnimationMath.computeLockHoldAlpha(lockStart), 1e-6f);
        assertEquals(1.0f, SpatialImprintAnimationMath.computeHudSweepEnvelope(lockStart), 1e-6f);

        assertTrue(SpatialImprintAnimationMath.computeLockHoldAlpha(lockMid) > 0.1f);
        assertTrue(SpatialImprintAnimationMath.computeLockHoldAlpha(lockMid) < 0.9f);
        assertTrue(SpatialImprintAnimationMath.computeTargetBlockPulse(0.5f, 0.5f, lockMid) > 0.05f);

        assertEquals(0.0f, SpatialImprintAnimationMath.computeLockHoldAlpha(SpatialImprintAnimationMath.TOTAL_DURATION_MS), 1e-6f);
        assertEquals(0.0f, SpatialImprintAnimationMath.computeTargetBlockPulse(0.5f, 0.5f, SpatialImprintAnimationMath.TOTAL_DURATION_MS), 1e-6f);
        assertEquals(0.0f, SpatialImprintAnimationMath.computeHudSweepEnvelope(SpatialImprintAnimationMath.TOTAL_DURATION_MS), 1e-6f);
    }
}
