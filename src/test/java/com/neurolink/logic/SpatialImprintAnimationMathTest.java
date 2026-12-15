package com.neurolink.logic;

import com.neurolink.logic.SpatialImprintAnimationMath.Phase;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SpatialImprintAnimationMathTest {

    @Test
    void phasesFollowExactConfiguredTimeline() {
        assertEquals(Phase.FINISHED, SpatialImprintAnimationMath.getPhase(-1L));
        assertEquals(Phase.EXPANDING, SpatialImprintAnimationMath.getPhase(0L));
        assertEquals(Phase.EXPANDING, SpatialImprintAnimationMath.getPhase(SpatialImprintAnimationMath.SCAN_START_MS - 1L));
        assertEquals(Phase.SCANNING, SpatialImprintAnimationMath.getPhase(SpatialImprintAnimationMath.SCAN_START_MS));
        assertEquals(Phase.SCANNING, SpatialImprintAnimationMath.getPhase(SpatialImprintAnimationMath.RETRACT_START_MS - 1L));
        assertEquals(Phase.RETRACTING, SpatialImprintAnimationMath.getPhase(SpatialImprintAnimationMath.RETRACT_START_MS));
        assertEquals(Phase.RETRACTING, SpatialImprintAnimationMath.getPhase(SpatialImprintAnimationMath.TOTAL_DURATION_MS - 1L));
        assertEquals(Phase.FINISHED, SpatialImprintAnimationMath.getPhase(SpatialImprintAnimationMath.TOTAL_DURATION_MS));
    }

    @Test
    void insideBoxAndOutOfRadiusBlocksNeverTurnIntoCyberGrid() {
        float inside = SpatialImprintAnimationMath.distanceOutsideSelectionBox(5, 65, 5, 4, 64, 4, 8, 68, 8);
        assertEquals(0.0f, inside, 1e-6f);

        float diagonalOut = SpatialImprintAnimationMath.distanceOutsideSelectionBox(11, 68, 12, 4, 64, 4, 8, 68, 8);
        assertEquals(5.0f, diagonalOut, 1e-5f);

        for (long t : new long[]{0L, 400L, 1200L, 2100L, 2500L}) {
            assertEquals(0.0f, SpatialImprintAnimationMath.computeSurroundingGridIntensity(0.0f, t), 1e-6f);
            assertEquals(0.0f, SpatialImprintAnimationMath.computeSurroundingGridIntensity(12.5f, t), 1e-6f);
            assertEquals(0.0f, SpatialImprintAnimationMath.computeWaveEdgeGlow(0.0f, t), 1e-6f);
            assertEquals(0.0f, SpatialImprintAnimationMath.computeWaveEdgeGlow(12.5f, t), 1e-6f);
        }
    }

    @Test
    void gridExpandsOutwardReachesFullCoverageBeforeScanAndRetractsInwardToZero() {
        // At t=0 even immediate neighbors start clear
        assertEquals(0.0f, SpatialImprintAnimationMath.computeSurroundingGridIntensity(1.0f, 0L), 1e-6f);

        // Mid-expand: closer blocks convert before farther blocks
        float nearMid = SpatialImprintAnimationMath.computeSurroundingGridIntensity(2.0f, 350L);
        float farMid = SpatialImprintAnimationMath.computeSurroundingGridIntensity(10.0f, 350L);
        assertTrue(nearMid > farMid && nearMid > 0.5f);

        // At scan window across the whole 1..12 block shell, grid conversion is complete (1.0)
        assertEquals(1.0f, SpatialImprintAnimationMath.computeSurroundingGridIntensity(1.0f, SpatialImprintAnimationMath.SCAN_START_MS), 1e-6f);
        assertEquals(1.0f, SpatialImprintAnimationMath.computeSurroundingGridIntensity(SpatialImprintAnimationMath.SURROUNDING_GRID_RADIUS, SpatialImprintAnimationMath.SCAN_START_MS), 1e-6f);

        // Mid-retract: outer blocks return toward normal faster than inner blocks
        long midRetract = SpatialImprintAnimationMath.RETRACT_START_MS + SpatialImprintAnimationMath.RETRACT_DURATION_MS / 2;
        float nearRetract = SpatialImprintAnimationMath.computeSurroundingGridIntensity(2.0f, midRetract);
        float farRetract = SpatialImprintAnimationMath.computeSurroundingGridIntensity(11.0f, midRetract);
        assertTrue(nearRetract > farRetract);

        // When finished, everything returns strictly to 0
        assertEquals(0.0f, SpatialImprintAnimationMath.computeSurroundingGridIntensity(1.0f, SpatialImprintAnimationMath.TOTAL_DURATION_MS), 1e-6f);
        assertEquals(0.0f, SpatialImprintAnimationMath.computeSurroundingGridIntensity(12.0f, SpatialImprintAnimationMath.TOTAL_DURATION_MS), 1e-6f);
    }

    @Test
    void dualPassScanBeamAndTargetPulsesClearAtPhaseBoundaries() {
        assertEquals(0.0f, SpatialImprintAnimationMath.computeScanBeamAlpha(0L), 1e-6f);
        assertEquals(0.0f, SpatialImprintAnimationMath.computeScanBeamAlpha(SpatialImprintAnimationMath.SCAN_START_MS), 1e-6f);

        long scanRisePeak = SpatialImprintAnimationMath.SCAN_START_MS + (long) (SpatialImprintAnimationMath.SCAN_DURATION_MS * 0.65f);
        assertEquals(1.0f, SpatialImprintAnimationMath.computeScanPlaneYNormalized(scanRisePeak), 0.02f);

        long scanMid = SpatialImprintAnimationMath.SCAN_START_MS + SpatialImprintAnimationMath.SCAN_DURATION_MS / 2;
        assertEquals(1.0f, SpatialImprintAnimationMath.computeScanBeamAlpha(scanMid), 1e-4f);
        assertTrue(SpatialImprintAnimationMath.computeTargetBlockPulse(
                SpatialImprintAnimationMath.computeScanPlaneYNormalized(scanMid),
                0.5f,
                scanMid
        ) > 0.7f);

        assertEquals(0.0f, SpatialImprintAnimationMath.computeScanBeamAlpha(SpatialImprintAnimationMath.RETRACT_START_MS), 1e-6f);
        assertEquals(0.0f, SpatialImprintAnimationMath.computeTargetBlockPulse(0.5f, 0.5f, SpatialImprintAnimationMath.RETRACT_START_MS), 1e-6f);
        assertEquals(0.0f, SpatialImprintAnimationMath.computeHudSweepEnvelope(SpatialImprintAnimationMath.TOTAL_DURATION_MS), 1e-6f);
    }
}
