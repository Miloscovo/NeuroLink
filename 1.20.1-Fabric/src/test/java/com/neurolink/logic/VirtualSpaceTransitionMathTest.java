package com.neurolink.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VirtualSpaceTransitionMathTest {

    @Test
    void preDiveWaveAndAtmosphereReachFullLockByEndOfWindow() {
        assertEquals(0.0f, VirtualSpaceTransitionMath.computePreDiveWaveIntensity(5.0f, -1L), 1e-6f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computePreDiveWaveIntensity(5.0f, 0L), 1e-6f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computePreDiveWaveIntensity(33.0f, 500L), 1e-6f);

        long midWave = VirtualSpaceTransitionMath.PRE_DIVE_WAVE_DURATION_MS / 2L;
        float nearMid = VirtualSpaceTransitionMath.computePreDiveWaveIntensity(3.0f, midWave);
        float farMid = VirtualSpaceTransitionMath.computePreDiveWaveIntensity(28.0f, midWave);
        assertTrue(nearMid > farMid && nearMid > 0.7f);

        assertEquals(1.0f, VirtualSpaceTransitionMath.computePreDiveWaveIntensity(0.0f, VirtualSpaceTransitionMath.PRE_DIVE_WAVE_DURATION_MS), 1e-6f);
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
    void preExitReverseRiseFogAndTopDownDisassemblyAreStrictlySequential() {
        long withBuildDur = VirtualSpaceTransitionMath.computePreExitDurationMs(true);
        long disDur = VirtualSpaceTransitionMath.computePreExitDisassemblyDurationMs(true);
        long terrainStart = VirtualSpaceTransitionMath.computePreExitTerrainStartMs(true);
        long terrainDur = VirtualSpaceTransitionMath.computePreExitTerrainDurationMs();

        assertEquals(VirtualSpaceTransitionMath.PRE_EXIT_WITH_BUILD_DURATION_MS, withBuildDur);
        assertEquals(1700L, withBuildDur);
        assertEquals(34, VirtualSpaceTransitionMath.computePreExitTickCount(true));
        assertEquals(900L, disDur);
        assertEquals(18, VirtualSpaceTransitionMath.computePreExitDisassemblyTickCount(true));
        assertEquals(1050L, terrainStart);
        assertEquals(650L, terrainDur);
        assertEquals(VirtualSpaceTransitionMath.PRE_EXIT_NO_BUILD_DURATION_MS,
                VirtualSpaceTransitionMath.computePreExitDurationMs(false));
        assertEquals(0L, VirtualSpaceTransitionMath.computePreExitDisassemblyDurationMs(false));
        assertEquals(0, VirtualSpaceTransitionMath.computePreExitDisassemblyTickCount(false));
        assertEquals(0L, VirtualSpaceTransitionMath.computePreExitTerrainStartMs(false));

        // During disassembly (0..900ms) and buffer gap (900..1050ms), terrain phase stays strictly dormant
        assertFalse(VirtualSpaceTransitionMath.isPreExitInTerrainPhase(0L, true));
        assertFalse(VirtualSpaceTransitionMath.isPreExitInTerrainPhase(disDur, true));
        assertFalse(VirtualSpaceTransitionMath.isPreExitInTerrainPhase(terrainStart - 1L, true));
        assertEquals(0L, VirtualSpaceTransitionMath.computePreExitTerrainElapsedMs(0L, true));
        assertEquals(0L, VirtualSpaceTransitionMath.computePreExitTerrainElapsedMs(disDur, true));
        assertEquals(0L, VirtualSpaceTransitionMath.computePreExitTerrainElapsedMs(terrainStart, true));

        // Disassembly beam finishes at disDur (900ms), and layer count reaches 0 at step 18
        assertEquals(1.0f, VirtualSpaceTransitionMath.computePreExitDisassemblyScanYNormalized(0L, disDur), 1e-6f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computePreExitDisassemblyScanYNormalized(disDur, disDur), 1e-6f);
        int disSteps = VirtualSpaceTransitionMath.computePreExitDisassemblyTickCount(true);
        int prev = 19;
        for (int s = 1; s <= disSteps; s++) {
            int rem = VirtualSpaceTransitionMath.computeDisassemblyRemainingLayersAtStep(19, s, disSteps);
            assertTrue(rem <= prev && rem >= 0);
            prev = rem;
        }
        assertEquals(0, prev);

        // Once terrain phase starts at 1050ms, rise/alpha/fog transition cleanly over 650ms
        assertTrue(VirtualSpaceTransitionMath.isPreExitInTerrainPhase(terrainStart, true));
        assertTrue(VirtualSpaceTransitionMath.isPreExitInTerrainPhase(0L, false));
        long terrainMid = VirtualSpaceTransitionMath.computePreExitTerrainElapsedMs(terrainStart + terrainDur / 2L, true);
        assertEquals(terrainDur / 2L, terrainMid);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeReverseHeightScale(0L, terrainDur), 1e-6f);
        float midRise = VirtualSpaceTransitionMath.computeReverseHeightScale(terrainMid, terrainDur);
        assertTrue(midRise > 0.2f && midRise < 0.8f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeReverseHeightScale(terrainDur, terrainDur), 1e-6f);

        assertEquals(0.0f, VirtualSpaceTransitionMath.computeReverseSnapshotAlpha(0L, terrainDur), 1e-6f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeReverseSnapshotAlpha(terrainMid, terrainDur), 1e-6f);

        assertEquals(192.0f, VirtualSpaceTransitionMath.computePreExitFogEnd(192.0f, 0L, terrainDur), 1e-4f);
        assertEquals(VirtualSpaceTransitionMath.SEAMLESS_HORIZON_FOG_END,
                VirtualSpaceTransitionMath.computePreExitFogEnd(192.0f, terrainDur, terrainDur), 1e-4f);

        assertEquals(0.0f, VirtualSpaceTransitionMath.computePreExitHomingProgress(0L, withBuildDur), 1e-6f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computePreExitHomingProgress(withBuildDur, withBuildDur), 1e-6f);
    }

    @Test
    void realityExitWaveRecedesInwardFrom48mToZero() {
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeExitWaveIntensity(0.0f, 0L), 1e-6f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeExitWaveIntensity(VirtualSpaceTransitionMath.PRE_DIVE_RADIUS_BLOCKS, 0L), 1e-6f);

        long mid = VirtualSpaceTransitionMath.EXIT_DURATION_MS / 2L;
        float nearMid = VirtualSpaceTransitionMath.computeExitWaveIntensity(4.0f, mid);
        float farMid = VirtualSpaceTransitionMath.computeExitWaveIntensity(40.0f, mid);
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

    @Test
    void lowTerrainLiftAndExitDescentAreSmoothWaveGatedAndSymmetric() {
        // Before wave converts a distance ring, it remains unlifted; reaches 1.0 before PRE_DIVE_DURATION_MS
        assertEquals(0.0f, VirtualSpaceTransitionMath.computePreDiveLowLiftFactor(28.0f, 400L), 1e-6f);
        float nearLift = VirtualSpaceTransitionMath.computePreDiveLowLiftFactor(4.0f, 650L);
        float farLift = VirtualSpaceTransitionMath.computePreDiveLowLiftFactor(28.0f, 650L);
        assertTrue(nearLift > farLift && nearLift > 0.1f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computePreDiveLowLiftFactor(0.0f, VirtualSpaceTransitionMath.PRE_DIVE_DURATION_MS), 1e-6f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computePreDiveLowLiftFactor(VirtualSpaceTransitionMath.PRE_DIVE_RADIUS_BLOCKS, VirtualSpaceTransitionMath.PRE_DIVE_DURATION_MS), 1e-6f);

        // Blocks at/above foot level remain unchanged; blocks below smoothly interpolate toward ground plane
        assertEquals(2.5f, VirtualSpaceTransitionMath.computeLowLiftedY(2.5f, 0.7f), 1e-6f);
        assertEquals(-4.0f, VirtualSpaceTransitionMath.computeLowLiftedY(-4.0f, 0.0f), 1e-6f);
        float halfRaised = VirtualSpaceTransitionMath.computeLowLiftedY(-4.0f, 0.5f);
        assertTrue(halfRaised > -4.0f && halfRaised < 0.003f);
        assertEquals(VirtualSpaceTransitionMath.LIFT_SURFACE_OFFSET, VirtualSpaceTransitionMath.computeLowLiftedY(-4.0f, 1.0f), 1e-6f);

        // Exit: outer rings start lifted at 1.0, settle down BEFORE receding wave fades them below 0.9
        float outerRadius = VirtualSpaceTransitionMath.PRE_DIVE_RADIUS_BLOCKS;
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeExitLowLiftFactor(28.0f, 0L), 1e-6f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeExitLowLiftFactor(outerRadius, 360L), 1e-6f);
        assertTrue(VirtualSpaceTransitionMath.computeExitWaveIntensity(outerRadius, 360L) > 0.6f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeExitLowLiftFactor(0.0f, VirtualSpaceTransitionMath.EXIT_DURATION_MS), 1e-6f);
    }

    @Test
    void vegetationWaveLocksEarlierAndExitsCrisplyWithZeroLeakBand() {
        long midDive = VirtualSpaceTransitionMath.PRE_DIVE_WAVE_DURATION_MS / 2L;
        float midWaveRadius = (VirtualSpaceTransitionMath.PRE_DIVE_RADIUS_BLOCKS + VirtualSpaceTransitionMath.PRE_DIVE_WAVE_BAND) * 0.5f;
        // Behind the frontier inside the 4.6m solid fade band (> 1.4m behind frontier), vegetation is already 1.0 while solid is still ramping
        float behindDist = midWaveRadius - 2.5f;
        assertEquals(1.0f, VirtualSpaceTransitionMath.computePreDiveVegetationWaveIntensity(behindDist, midDive), 1e-6f);
        assertTrue(VirtualSpaceTransitionMath.computePreDiveWaveIntensity(behindDist, midDive) < 1.0f);

        // At start and completion, both boundaries match cleanly for 48m radius
        assertEquals(0.0f, VirtualSpaceTransitionMath.computePreDiveVegetationWaveIntensity(VirtualSpaceTransitionMath.PRE_DIVE_RADIUS_BLOCKS, 0L), 1e-6f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computePreDiveVegetationWaveIntensity(VirtualSpaceTransitionMath.PRE_DIVE_RADIUS_BLOCKS, VirtualSpaceTransitionMath.PRE_DIVE_WAVE_DURATION_MS), 1e-6f);

        // Exit: before wave recedes, 48m vegetation stays fully opaque (1.0); inside safe radius stays 1.0 while solid starts fading; at exit completion, 0m reaches 0.0
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeExitVegetationWaveIntensity(VirtualSpaceTransitionMath.PRE_DIVE_RADIUS_BLOCKS, 0L), 1e-6f);
        long midExit = (VirtualSpaceTransitionMath.EXIT_WAVE_DELAY_MS + VirtualSpaceTransitionMath.EXIT_DURATION_MS) / 2L;
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeExitVegetationWaveIntensity(behindDist, midExit), 1e-6f);
        assertTrue(VirtualSpaceTransitionMath.computeExitWaveIntensity(behindDist, midExit) < 1.0f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeExitVegetationWaveIntensity(0.0f, VirtualSpaceTransitionMath.EXIT_DURATION_MS), 1e-6f);
    }

    @Test
    void entityHologramMixAndOverlapFadeTransitionSmoothly() {
        // Wave mix: enters 0 -> 1 cleanly, exits 1 -> 0 cleanly
        assertEquals(0.0f, VirtualSpaceTransitionMath.computePreDiveEntityHologramMix(12.0f, 0L), 1e-6f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computePreDiveEntityHologramMix(12.0f, VirtualSpaceTransitionMath.PRE_DIVE_WAVE_DURATION_MS), 1e-6f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeExitEntityHologramMix(12.0f, 0L), 1e-6f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeExitEntityHologramMix(12.0f, VirtualSpaceTransitionMath.EXIT_DURATION_MS), 1e-6f);

        // Near entity at 1.5m (outside 0.8m deadzone) participates in full hologram transition without hard pop
        assertEquals(1.0f, VirtualSpaceTransitionMath.computePreDiveEntityVisibility(1.5f, 1.5, false, 120L), 1e-6f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeExitEntityVisibility(1.5f, 1.5, false, 0L), 1e-6f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeExitEntityVisibility(1.5f, 1.5, false, VirtualSpaceTransitionMath.EXIT_DURATION_MS), 1e-6f);

        // Deadzone entity at 0.55m smoothly fades out on entry and softly fades back in near exit tail
        assertEquals(1.0f, VirtualSpaceTransitionMath.computePreDiveEntityVisibility(0.55f, 0.55, false, 0L), 1e-6f);
        float entryMidFade = VirtualSpaceTransitionMath.computePreDiveEntityVisibility(0.55f, 0.55, false, VirtualSpaceTransitionMath.ENTITY_PRE_DIVE_DEADZONE_FADE_MS / 2L);
        assertTrue(entryMidFade > 0.1f && entryMidFade < 0.9f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computePreDiveEntityVisibility(0.55f, 0.55, false, VirtualSpaceTransitionMath.ENTITY_PRE_DIVE_DEADZONE_FADE_MS), 1e-6f);

        assertEquals(0.0f, VirtualSpaceTransitionMath.computeExitEntityVisibility(0.55f, 0.55, false, 200L), 1e-6f);
        long exitTailMid = VirtualSpaceTransitionMath.EXIT_DURATION_MS - VirtualSpaceTransitionMath.ENTITY_EXIT_DEADZONE_FADE_MS / 2L;
        float exitMidFade = VirtualSpaceTransitionMath.computeExitEntityVisibility(0.55f, 0.55, false, exitTailMid);
        assertTrue(exitMidFade > 0.1f && exitMidFade < 0.9f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeExitEntityVisibility(0.55f, 0.55, false, VirtualSpaceTransitionMath.EXIT_DURATION_MS), 1e-6f);

        // Inner camera-core clip is suppressed immediately on entry
        assertEquals(0.0f, VirtualSpaceTransitionMath.computePreDiveEntityVisibility(0.2f, 0.2, true, 0L), 1e-6f);
    }

    @Test
    void entityScanRingAndLowTerrainLiftTrackGroundInLockstep() {
        long midDive = VirtualSpaceTransitionMath.PRE_DIVE_WAVE_DURATION_MS / 2L;
        float midWaveRadius = (VirtualSpaceTransitionMath.PRE_DIVE_RADIUS_BLOCKS + VirtualSpaceTransitionMath.PRE_DIVE_WAVE_BAND) * 0.5f - VirtualSpaceTransitionMath.PRE_DIVE_WAVE_BAND * 0.45f;
        assertTrue(VirtualSpaceTransitionMath.computeEntityScanRingIntensity(midWaveRadius, midDive, true) > 0.8f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeEntityScanRingIntensity(20.0f, 0L, true), 1e-6f);

        float earlyScanY = VirtualSpaceTransitionMath.computeEntityScanRingNormY(12.0f, 0L, true);
        float doneScanY = VirtualSpaceTransitionMath.computeEntityScanRingNormY(12.0f, VirtualSpaceTransitionMath.PRE_DIVE_WAVE_DURATION_MS, true);
        assertTrue(doneScanY > earlyScanY);

        float exitStartScanY = VirtualSpaceTransitionMath.computeEntityScanRingNormY(12.0f, 0L, false);
        float exitEndScanY = VirtualSpaceTransitionMath.computeEntityScanRingNormY(12.0f, VirtualSpaceTransitionMath.EXIT_DURATION_MS, false);
        assertTrue(exitStartScanY > exitEndScanY);

        // Low-terrain entities track rising/lowering ground smoothly; entities at/above foot plane receive zero offset
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeEntityLowLiftDelta(66.0, 64.0, 12.0f, 900L, true), 1e-6f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeEntityLowLiftDelta(60.0, 64.0, 12.0f, 0L, true), 1e-6f);
        float fullLift = VirtualSpaceTransitionMath.computeEntityLowLiftDelta(
                60.0, 64.0, 12.0f, VirtualSpaceTransitionMath.PRE_DIVE_DURATION_MS, true
        );
        assertEquals(4.0f + VirtualSpaceTransitionMath.LIFT_SURFACE_OFFSET, fullLift, 1e-4f);

        // On exit: starts fully lifted at foot level and descends smoothly to 0
        float exitStartLift = VirtualSpaceTransitionMath.computeEntityLowLiftDelta(60.0, 64.0, 12.0f, 0L, false);
        assertEquals(4.0f + VirtualSpaceTransitionMath.LIFT_SURFACE_OFFSET, exitStartLift, 1e-4f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeEntityLowLiftDelta(
                60.0, 64.0, 12.0f, VirtualSpaceTransitionMath.EXIT_DURATION_MS, false
        ), 1e-6f);
    }

    @Test
    void exitEntityCrossfadeHandsOffStationaryWithoutGapAndDissolvesMovedGhosts() {
        long crossfadeMid = VirtualSpaceTransitionMath.EXIT_ENTITY_CROSSFADE_MS / 2L;

        // Stale ghost alpha starts at 1.0, smoothly fades out by EXIT_ENTITY_CROSSFADE_MS
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeExitStaleGhostAlpha(0L), 1e-6f);
        float ghostMid = VirtualSpaceTransitionMath.computeExitStaleGhostAlpha(crossfadeMid);
        assertTrue(ghostMid > 0.2f && ghostMid < 0.8f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeExitStaleGhostAlpha(VirtualSpaceTransitionMath.EXIT_ENTITY_CROSSFADE_MS), 1e-6f);

        // Stationary matched entity stays at 1.0 visibility from t = 0 (seamless continuity from Stage 1 snapshot)
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeExitLiveArrivalAlpha(0L, true), 1e-6f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeExitEntityVisibility(6.0f, 6.0, false, 0L, true), 1e-6f);

        // Displaced/newly-spawned entity fades cleanly 0 -> 1 over EXIT_ENTITY_CROSSFADE_MS without popping
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeExitLiveArrivalAlpha(0L, false), 1e-6f);
        float liveMid = VirtualSpaceTransitionMath.computeExitEntityVisibility(6.0f, 6.0, false, crossfadeMid, false);
        assertTrue(liveMid > 0.2f && liveMid < 0.8f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeExitEntityVisibility(6.0f, 6.0, false, VirtualSpaceTransitionMath.EXIT_ENTITY_CROSSFADE_MS, false), 1e-6f);

        // Deadzone (< 0.8m) still suppresses early exit reveal even if matched
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeExitEntityVisibility(0.55f, 0.55, false, 0L, true), 1e-6f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeExitEntityVisibility(0.55f, 0.55, false, VirtualSpaceTransitionMath.EXIT_DURATION_MS, true), 1e-6f);
    }

    @Test
    void vegetationEnclosureCoversDiagonalCrossBoundsAndMicroStagger() {
        // Vanilla tinted_cross corners span [0.05..0.95] + offset in [-0.25..+0.25] => [-0.20..+1.20].
        // Computed bounds [0.02..0.98] + offset must strictly enclose -0.20 and +1.20 when unoccluded.
        double minBound = VirtualSpaceTransitionMath.computeVegetationLocalMinBound(-0.25, false);
        double maxBound = VirtualSpaceTransitionMath.computeVegetationLocalMaxBound(0.25, false);
        assertTrue(minBound < -0.20, "Must enclose extreme negative cross-blade at -0.20, got " + minBound);
        assertTrue(maxBound > 1.20, "Must enclose extreme positive cross-blade at +1.20, got " + maxBound);

        // Zero or inward offset clamps cleanly to [0.0..1.0] when open
        assertEquals(0.0, VirtualSpaceTransitionMath.computeVegetationLocalMinBound(0.15, false), 1e-6);
        assertEquals(1.0, VirtualSpaceTransitionMath.computeVegetationLocalMaxBound(-0.15, false), 1e-6);

        // Fully occluded solid walls keep bounds flush at [0.0..1.0]
        assertEquals(0.0, VirtualSpaceTransitionMath.computeVegetationLocalMinBound(-0.25, true), 1e-6);
        assertEquals(1.0, VirtualSpaceTransitionMath.computeVegetationLocalMaxBound(0.25, true), 1e-6);

        // Height encloses at least 1.0 + positive vertical offset + margin when ceiling is open
        assertTrue(VirtualSpaceTransitionMath.computeVegetationLocalMaxY(0.8125, 0.12, false) > 1.15);
        assertEquals(1.0, VirtualSpaceTransitionMath.computeVegetationLocalMaxY(0.8125, 0.12, true), 1e-6);

        // Micro-stagger stays strictly positive and below 0.005 to separate coplanar adjacent grass faces
        float s1 = VirtualSpaceTransitionMath.computeVegetationMicroStagger(10, 64, 20);
        float s2 = VirtualSpaceTransitionMath.computeVegetationMicroStagger(11, 64, 20);
        assertTrue(s1 > 0.0f && s1 < 0.005f);
        assertTrue(s2 > 0.0f && s2 < 0.005f);
        assertTrue(s1 != s2);
    }

    @Test
    void immersionFovAndVisorCurvesAreContinuousAcrossDimensionSwaps() {
        // Entry FOV: 0 -> -5.5 continuously into entry -5.5 -> +2.5 overshoot -> 0
        assertEquals(0.0, VirtualSpaceTransitionMath.computePreDiveFovOffset(0L), 1e-6);
        double preDiveEnd = VirtualSpaceTransitionMath.computePreDiveFovOffset(VirtualSpaceTransitionMath.PRE_DIVE_DURATION_MS);
        double entryStart = VirtualSpaceTransitionMath.computeVirtualEntryFovOffset(0L);
        assertEquals(VirtualSpaceTransitionMath.PRE_DIVE_FOV_PULL_DEG, preDiveEnd, 1e-6);
        assertEquals(preDiveEnd, entryStart, 1e-6);
        assertTrue(VirtualSpaceTransitionMath.computeVirtualEntryFovOffset((long) (VirtualSpaceTransitionMath.FLATTEN_DURATION_MS * 0.55)) > 1.5);
        assertEquals(0.0, VirtualSpaceTransitionMath.computeVirtualEntryFovOffset(VirtualSpaceTransitionMath.FLATTEN_DURATION_MS), 1e-6);

        // Exit FOV: 0 during disassembly, pulls to -4.0 during terrain phase, relaxes to 0 in reality
        assertEquals(0.0, VirtualSpaceTransitionMath.computePreExitFovOffset(0L, 650L), 1e-6);
        double preExitEnd = VirtualSpaceTransitionMath.computePreExitFovOffset(650L, 650L);
        assertEquals(VirtualSpaceTransitionMath.PRE_EXIT_FOV_PULL_DEG, preExitEnd, 1e-6);
        assertEquals(preExitEnd, VirtualSpaceTransitionMath.computeExitFovOffset(0L), 1e-6);
        assertEquals(0.0, VirtualSpaceTransitionMath.computeExitFovOffset(VirtualSpaceTransitionMath.EXIT_DURATION_MS), 1e-6);

        // Visor vignette ramps smoothly within bounds; scanline mirrors direction; sync shimmer stays gentle
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeVisorVignetteAlpha(0.0f, true), 1e-6f);
        assertEquals(VirtualSpaceTransitionMath.VISOR_VIGNETTE_MAX_ALPHA, VirtualSpaceTransitionMath.computeVisorVignetteAlpha(1.0f, true), 1e-6f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeVisorVignetteAlpha(1.0f, false), 1e-6f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeVisorScanlineYNormalized(0.0f, true), 1e-6f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeVisorScanlineYNormalized(1.0f, true), 1e-6f);
        assertEquals(1.0f, VirtualSpaceTransitionMath.computeVisorScanlineYNormalized(0.0f, false), 1e-6f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeVisorScanlineYNormalized(1.0f, false), 1e-6f);

        assertEquals(0.0f, VirtualSpaceTransitionMath.computeSwapSyncPulseAlpha(-1L), 1e-6f);
        assertEquals(VirtualSpaceTransitionMath.SWAP_SYNC_PULSE_MAX_ALPHA,
                VirtualSpaceTransitionMath.computeSwapSyncPulseAlpha((long) (VirtualSpaceTransitionMath.SWAP_SYNC_PULSE_DURATION_MS * 0.20)), 1e-4f);
        assertEquals(0.0f, VirtualSpaceTransitionMath.computeSwapSyncPulseAlpha(VirtualSpaceTransitionMath.SWAP_SYNC_PULSE_DURATION_MS), 1e-6f);
    }
}
