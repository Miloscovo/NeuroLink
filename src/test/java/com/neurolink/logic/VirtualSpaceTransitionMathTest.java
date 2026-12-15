package com.neurolink.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VirtualSpaceTransitionMathTest {

    @Test
    void preDiveWaveAndAtmosphereReachFullLockByEndOfWindow() {
        assertEquals(0.0f, VirtualSpaceTransitionMath.computePreDiveWaveIntensity(5.0f, -1L), 1e-6f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computePreDiveWaveIntensity(5.0f, 0L), 1e-6f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computePreDiveWaveIntensity(33.0f, 500L), 1e-6f);

        long mid = VirtualSpaceTransitionMath.PRE_DIVE_DURATION_MS / 2L;
        float nearMid = VirtualSpaceTransitionMath.computePreDiveWaveIntensity(3.0f, mid);
        float farMid = VirtualSpaceTransitionMath.computePreDiveWaveIntensity(28.0f, mid);
        assertTrue(nearMid > farMid && nearMid > 0.7f);

        assertEquals(1.0f, VirtualSpaceTransitionMath.computePreDiveWaveIntensity(0.0f, VirtualSpaceTransitionMath.PRE_DIVE_DURATION_MS), 1e-6f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computePreDiveWaveIntensity(VirtualSpaceTransitionMath.PRE_DIVE_RADIUS_BLOCKS, VirtualSpaceTransitionMath.PRE_DIVE_DURATION_MS), 1e-6f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computePreDiveWaveFrontier(10.0f, VirtualSpaceTransitionMath.PRE_DIVE_DURATION_MS), 1e-6f);

        assertEquals(0.0f, VirtualSpaceTransitionMath.computePreDiveAtmosphereBlend(0L), 1e-6f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computePreDiveAtmosphereBlend(VirtualSpaceTransitionMath.PRE_DIVE_DURATION_MS), 1e-6f);
        assertEquals(VirtualSpaceTransitionMath.SEAMLESS_HORIZON_FOG_END,
                VirtualSpaceTransitionMath.computeBlendedHorizonFogEnd(192.0f, 1.0f), 1e-4f);
        assertEquals(192.0f, VirtualSpaceTransitionMath.computeBlendedHorizonFogEnd(192.0f, 0.0f), 1e-4f);
    }

    @Test
    void flattenCurvesAndChunkGatedSafetyFloorMaintainContinuityAcrossSwap() {
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeFlattenHeightScale(0L), 1e-6f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeFlattenSnapshotAlpha(0L), 1e-6f);
        assertEquals(VirtualSpaceTransitionMath.SEAMLESS_HORIZON_FOG_END,
                VirtualSpaceTransitionMath.computeVirtualEntryFogEnd(192.0f, 0L), 1e-4f);
        assertEquals(192.0f,
                VirtualSpaceTransitionMath.computeVirtualEntryFogEnd(192.0f, VirtualSpaceTransitionMath.FLATTEN_DURATION_MS), 1e-4f);

        // Safety floor stays solid at 1.0 while chunks aren't ready yet (before timeout)
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeChunkGatedSafetyFloorAlpha(false, 400L, 0L), 1e-6f);
        // Remains at 1.0 during initial settle after chunks load, then fades smoothly to 0
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeChunkGatedSafetyFloorAlpha(true, 400L, 100L), 1e-6f);
        float fading = VirtualSpaceTransitionMath.computeChunkGatedSafetyFloorAlpha(true, 600L, 300L);
        assertTrue(fading > 0.1f && fading < 0.9f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeChunkGatedSafetyFloorAlpha(true, 900L, 600L), 1e-6f);

        assertEquals(0.0f, VirtualSpaceTransitionMath.computeFlattenHeightScale(VirtualSpaceTransitionMath.FLATTEN_DURATION_MS), 1e-6f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeFlattenSnapshotAlpha(VirtualSpaceTransitionMath.FLATTEN_DURATION_MS), 1e-6f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeFlattenWaveGlow(10.0f, VirtualSpaceTransitionMath.FLATTEN_DURATION_MS), 1e-6f);
    }

    @Test
    void bottomUpAssemblySchedulesMonotonicLayersAndExitCrossFades() {
        assertEquals(15, VirtualSpaceTransitionMath.computeAssemblyTickCount(1));
        assertEquals(20, VirtualSpaceTransitionMath.computeAssemblyTickCount(16));
        assertEquals(24, VirtualSpaceTransitionMath.computeAssemblyTickCount(24));

        int totalSteps = VirtualSpaceTransitionMath.computeAssemblyTickCount(19);
        int prev = 0;
        for (int step = 1; step <= totalSteps; step++) {
            int layers = VirtualSpaceTransitionMath.computeLayersPlacedAtStep(19, step, totalSteps);
            assertTrue(layers >= prev && layers <= 19);
            prev = layers;
        }
        assertEquals(19, prev);

        long dur = VirtualSpaceTransitionMath.computeAssemblyDurationMs(16);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeAssemblyBeamAlpha(0L, dur), 1e-6f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeAssemblyBeamAlpha(dur / 2L, dur), 1e-4f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeAssemblyBeamAlpha(dur, dur), 1e-6f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeAssemblyScanYNormalized(dur, dur), 1e-6f);

        assertEquals(1.0f, VirtualSpaceTransitionMath.computeExitDissolveAlpha(0L), 1e-6f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeExitAtmosphereBlend(0L), 1e-6f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeExitDissolveAlpha(VirtualSpaceTransitionMath.EXIT_DURATION_MS), 1e-6f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeExitAtmosphereBlend(VirtualSpaceTransitionMath.EXIT_DURATION_MS), 1e-6f);
    }

    @Test
    void preExitReverseRiseFogAndTopDownDisassemblyMirrorEntry() {
        long withBuildDur = VirtualSpaceTransitionMath.computePreExitDurationMs(true);
        assertEquals(VirtualSpaceTransitionMath.PRE_EXIT_WITH_BUILD_DURATION_MS, withBuildDur);
        assertEquals(VirtualSpaceTransitionMath.PRE_EXIT_NO_BUILD_DURATION_MS,
                VirtualSpaceTransitionMath.computePreExitDurationMs(false));

        assertEquals(0.0f, VirtualSpaceTransitionMath.computePreExitHomingProgress(0L, withBuildDur), 1e-6f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computePreExitHomingProgress(withBuildDur, withBuildDur), 1e-6f);

        assertEquals(0.0f, VirtualSpaceTransitionMath.computeReverseHeightScale(0L, withBuildDur), 1e-6f);
        float midRise = VirtualSpaceTransitionMath.computeReverseHeightScale(withBuildDur / 2L, withBuildDur);
        assertTrue(midRise > 0.2f && midRise < 0.8f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeReverseHeightScale(withBuildDur, withBuildDur), 1e-6f);

        assertEquals(0.0f, VirtualSpaceTransitionMath.computeReverseSnapshotAlpha(0L, withBuildDur), 1e-6f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeReverseSnapshotAlpha(withBuildDur / 2L, withBuildDur), 1e-6f);

        assertEquals(192.0f, VirtualSpaceTransitionMath.computePreExitFogEnd(192.0f, 0L, withBuildDur), 1e-4f);
        assertEquals(VirtualSpaceTransitionMath.SEAMLESS_HORIZON_FOG_END,
                VirtualSpaceTransitionMath.computePreExitFogEnd(192.0f, withBuildDur, withBuildDur), 1e-4f);

        assertEquals(1.0f, VirtualSpaceTransitionMath.computePreExitDisassemblyScanYNormalized(0L, withBuildDur), 1e-6f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computePreExitDisassemblyScanYNormalized(withBuildDur, withBuildDur), 1e-6f);

        int steps = VirtualSpaceTransitionMath.computePreExitTickCount(true);
        int prev = 19;
        for (int s = 1; s <= steps; s++) {
            int rem = VirtualSpaceTransitionMath.computeDisassemblyRemainingLayersAtStep(19, s, steps);
            assertTrue(rem <= prev && rem >= 0);
            prev = rem;
        }
        assertEquals(0, prev);
    }

    @Test
    void realityExitWaveRecedesInwardFrom32mToZero() {
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeExitWaveIntensity(0.0f, 0L), 1e-6f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeExitWaveIntensity(32.0f, 0L), 1e-6f);

        long mid = VirtualSpaceTransitionMath.EXIT_DURATION_MS / 2L;
        float nearMid = VirtualSpaceTransitionMath.computeExitWaveIntensity(4.0f, mid);
        float farMid = VirtualSpaceTransitionMath.computeExitWaveIntensity(28.0f, mid);
        assertTrue(nearMid > farMid);

        assertEquals(0.0f, VirtualSpaceTransitionMath.computeExitWaveIntensity(0.0f, VirtualSpaceTransitionMath.EXIT_DURATION_MS), 1e-6f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeExitWaveFrontier(12.0f, VirtualSpaceTransitionMath.EXIT_DURATION_MS), 1e-6f);
    }

    @Test
    void overlapAvoidanceChecksExpandedEntityBounds() {
        double r = VirtualSpaceTransitionMath.ENTITY_OVERLAP_AVOID_RADIUS;
        assertTrue(VirtualSpaceTransitionMath.isPointWithinExpandedBounds(
                10.0, 64.0, 10.0, 10.6, 65.8, 10.6,
                11.4, 65.2, 10.3, r
        ));
        assertFalse(VirtualSpaceTransitionMath.isPointWithinExpandedBounds(
                10.0, 64.0, 10.0, 10.6, 65.8, 10.6,
                12.5, 65.2, 10.3, r
        ));
    }
}
