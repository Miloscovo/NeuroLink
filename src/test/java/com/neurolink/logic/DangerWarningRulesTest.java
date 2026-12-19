package com.neurolink.logic;

import com.neurolink.logic.DangerWarningRules.AggregatedArc;
import com.neurolink.logic.DangerWarningRules.DirectionalThreat;
import com.neurolink.logic.DangerWarningRules.EnvironmentalHazard;
import com.neurolink.logic.DangerWarningRules.SoundCueResult;
import com.neurolink.logic.DangerWarningRules.ThreatKind;
import com.neurolink.logic.DangerWarningRules.ThreatLevel;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DangerWarningRulesTest {
    @Test
    void chipSpecIsTier1Bandwidth1AndFitsT1Interface() {
        assertEquals("chip_danger_warning", NeuralChipType.DANGER_WARNING.id());
        assertEquals(1, NeuralChipType.DANGER_WARNING.tier());
        assertEquals(1, NeuralChipType.DANGER_WARNING.bandwidthCost());

        List<NeuralChipType> rack = Arrays.asList(NeuralChipType.REMOTE_WORK, null, null, null, null, null);
        assertTrue(NeuralInterfaceSpec.canInstallChip(1, 3, rack, 1, NeuralChipType.DANGER_WARNING));
    }

    @Test
    void activationPreconditionsBlockUnpoweredMissingChipSpectatorProjectionAndVirtualSpace() {
        assertTrue(DangerWarningRules.isActive(true, true, 1, false, false, false));
        assertFalse(DangerWarningRules.isActive(false, true, 100, false, false, false));
        assertFalse(DangerWarningRules.isActive(true, false, 100, false, false, false));
        assertFalse(DangerWarningRules.isActive(true, true, 0, false, false, false));
        assertFalse(DangerWarningRules.isActive(true, true, -5, false, false, false));
        assertFalse(DangerWarningRules.isActive(true, true, 100, true, false, false));
        assertFalse(DangerWarningRules.isActive(true, true, 100, false, true, false));
        assertFalse(DangerWarningRules.isActive(true, true, 100, false, false, true));
    }

    @Test
    void relativeAngleMapsCardinalDirectionsAndWrapsAcross360Boundary() {
        // yaw = 0 faces South (+Z); right is West (-X), left is East (+X), behind is North (-Z)
        assertEquals(0.0, DangerWarningRules.computeRelativeAngleDeg(0, 0, 0.0f, 0, 10), 1e-6);
        assertEquals(180.0, DangerWarningRules.computeRelativeAngleDeg(0, 0, 0.0f, 0, -10), 1e-6);
        assertEquals(90.0, DangerWarningRules.computeRelativeAngleDeg(0, 0, 0.0f, -10, 0), 1e-6);
        assertEquals(-90.0, DangerWarningRules.computeRelativeAngleDeg(0, 0, 0.0f, 10, 0), 1e-6);

        // yaw = 359 deg (just East of South) looking toward target at (-sin(1), cos(1)) (just West of South -> right)
        double tx = -Math.sin(Math.toRadians(1.0)) * 10.0;
        double tz = Math.cos(Math.toRadians(1.0)) * 10.0;
        assertEquals(2.0, DangerWarningRules.computeRelativeAngleDeg(0, 0, 359.0f, tx, tz), 1e-4);

        // yaw = 1 deg looking toward target at 359 deg (just to the left)
        double lx = -Math.sin(Math.toRadians(359.0)) * 10.0;
        double lz = Math.cos(Math.toRadians(359.0)) * 10.0;
        assertEquals(-2.0, DangerWarningRules.computeRelativeAngleDeg(0, 0, 1.0f, lx, lz), 1e-4);

        assertEquals(10.0, DangerWarningRules.absAngularDifferenceDeg(-175.0, 175.0), 1e-6);
        assertEquals(0.0, DangerWarningRules.normalizeAngleDeg(360.0), 1e-6);
        assertEquals(180.0, DangerWarningRules.normalizeAngleDeg(-180.0), 1e-6);
    }

    @Test
    void aggregateThreatsMergesNearbyClustersAcrossSeamAndCapsAtFourHighestPriority() {
        List<DirectionalThreat> raw = List.of(
                new DirectionalThreat(175.0, ThreatLevel.WARNING, 10.0, ThreatKind.HOSTILE),
                new DirectionalThreat(-170.0, ThreatLevel.CRITICAL, 4.0, ThreatKind.HOSTILE),
                new DirectionalThreat(0.0, ThreatLevel.CRITICAL, 12.0, ThreatKind.PROJECTILE),
                new DirectionalThreat(60.0, ThreatLevel.WARNING, 8.0, ThreatKind.HOSTILE),
                new DirectionalThreat(72.0, ThreatLevel.WARNING, 12.0, ThreatKind.HOSTILE),
                new DirectionalThreat(-60.0, ThreatLevel.WARNING, 7.0, ThreatKind.HOSTILE),
                new DirectionalThreat(120.0, ThreatLevel.WARNING, 11.0, ThreatKind.HOSTILE)
        );
        List<AggregatedArc> result = DangerWarningRules.aggregateThreats(raw);
        assertEquals(4, result.size());

        // First two are CRITICAL (closest first): -170 (merged with 175) then 0
        assertEquals(ThreatLevel.CRITICAL, result.get(0).level());
        assertEquals(-170.0, result.get(0).relativeAngleDeg(), 1e-6);
        assertEquals(2, result.get(0).count());

        assertEquals(ThreatLevel.CRITICAL, result.get(1).level());
        assertEquals(0.0, result.get(1).relativeAngleDeg(), 1e-6);
        assertEquals(1, result.get(1).count());

        // Next two are nearest WARNING clusters: -60 (7m) and 60 (8m, merged with 72); 120 (11m) truncated
        assertEquals(ThreatLevel.WARNING, result.get(2).level());
        assertEquals(-60.0, result.get(2).relativeAngleDeg(), 1e-6);

        assertEquals(ThreatLevel.WARNING, result.get(3).level());
        assertEquals(60.0, result.get(3).relativeAngleDeg(), 1e-6);
        assertEquals(2, result.get(3).count());
    }

    @Test
    void incomingProjectileDetectionHandlesHitMissAwayOwnedStationaryAndOutOfRange() {
        // Straight hit toward player center
        assertTrue(DangerWarningRules.isIncomingProjectile(10, 1, 0, -1.5, 0, 0, 0, 1, 0, false));
        // Slight vertical offset still inside 2.2m corridor
        assertTrue(DangerWarningRules.isIncomingProjectile(10, 3.0, 0, -1.5, 0, 0, 0, 1, 0, false));
        // Wide miss outside 2.2m corridor
        assertFalse(DangerWarningRules.isIncomingProjectile(10, 1, 3.5, -1.5, 0, 0, 0, 1, 0, false));
        // Moving away from player
        assertFalse(DangerWarningRules.isIncomingProjectile(5, 1, 0, 1.5, 0, 0, 0, 1, 0, false));
        // Owned by player
        assertFalse(DangerWarningRules.isIncomingProjectile(10, 1, 0, -1.5, 0, 0, 0, 1, 0, true));
        // Stationary / stuck in block
        assertFalse(DangerWarningRules.isIncomingProjectile(4, 1, 0, 0.0, 0.0, 0.0, 0, 1, 0, false));
        // Outside 18m scan radius
        assertFalse(DangerWarningRules.isIncomingProjectile(20, 1, 0, -2.0, 0, 0, 0, 1, 0, false));
    }

    @Test
    void mobClassificationRespectsOcclusionWardenCreeperRangedAndFrontSilence() {
        // Warden always CRITICAL even occluded at 15m
        assertEquals(ThreatLevel.CRITICAL, DangerWarningRules.classifyMobThreat(true, false, false, false, 15.0, 0.0, false));
        // Primed creeper ignores walls up to 10m
        assertEquals(ThreatLevel.CRITICAL, DangerWarningRules.classifyMobThreat(false, true, true, false, 9.5, 0.0, false));
        // Unprimed creeper occluded at 9m ignored, clear at 5.5m critical
        assertNull(DangerWarningRules.classifyMobThreat(false, true, false, false, 9.0, 120.0, false));
        assertEquals(ThreatLevel.CRITICAL, DangerWarningRules.classifyMobThreat(false, true, false, false, 5.5, 0.0, true));
        // Front 5-14m ordinary hostile stays quiet
        assertNull(DangerWarningRules.classifyMobThreat(false, false, false, false, 10.0, 30.0, true));
        // Side/rear within 14m gives WARNING
        assertEquals(ThreatLevel.WARNING, DangerWarningRules.classifyMobThreat(false, false, false, false, 10.0, 60.0, true));
        // Occluded > 6m filtered out
        assertNull(DangerWarningRules.classifyMobThreat(false, false, false, false, 10.0, 120.0, false));
        // Close melee <= 5m critical even occluded
        assertEquals(ThreatLevel.CRITICAL, DangerWarningRules.classifyMobThreat(false, false, false, false, 4.5, 180.0, false));
        // Ranged charging aimed at player critical when visible
        assertEquals(ThreatLevel.CRITICAL, DangerWarningRules.classifyMobThreat(false, false, false, true, 12.0, 10.0, true));
        // Facing check for ranged mob
        assertTrue(DangerWarningRules.isMobFacingPlayer(0, 10, 180.0f, 0, 0, 35.0));
        assertFalse(DangerWarningRules.isMobFacingPlayer(0, 10, 0.0f, 0, 0, 35.0));
    }

    @Test
    void environmentalHazardsAndExemptionsWorkAsExpected() {
        assertEquals(EnvironmentalHazard.CLIFF,
                DangerWarningRules.classifyEnvironmentalHazard(false, false, false, false, false, 4));
        assertEquals(EnvironmentalHazard.NONE,
                DangerWarningRules.classifyEnvironmentalHazard(false, false, false, false, false, 3));
        assertEquals(EnvironmentalHazard.NONE,
                DangerWarningRules.classifyEnvironmentalHazard(false, true, false, false, true, 8));
        assertEquals(EnvironmentalHazard.NONE,
                DangerWarningRules.classifyEnvironmentalHazard(true, false, false, false, true, 8));
        assertEquals(EnvironmentalHazard.NONE,
                DangerWarningRules.classifyEnvironmentalHazard(false, false, false, true, false, 8));
        assertEquals(EnvironmentalHazard.NONE,
                DangerWarningRules.classifyEnvironmentalHazard(false, false, true, false, true, 2));
        // Lava overrides cliff when both trigger
        assertEquals(EnvironmentalHazard.LAVA,
                DangerWarningRules.classifyEnvironmentalHazard(false, false, false, false, true, 6));
        // Direction falls back to look yaw when stationary, prefers velocity when moving
        double[] movingDir = DangerWarningRules.resolveHazardCheckDirection(0.1, 0.0, 0.0f);
        assertEquals(1.0, movingDir[0], 1e-6);
        assertEquals(0.0, movingDir[1], 1e-6);
        double[] idleDir = DangerWarningRules.resolveHazardCheckDirection(0.0, 0.0, 0.0f);
        assertEquals(0.0, idleDir[0], 1e-6);
        assertEquals(1.0, idleDir[1], 1e-6);
    }

    @Test
    void bottomPillSkipAndSoundCooldownWorkProperly() {
        assertTrue(DangerWarningRules.shouldSkipArcForBottomPill(180.0, true));
        assertTrue(DangerWarningRules.shouldSkipArcForBottomPill(-160.0, true));
        assertFalse(DangerWarningRules.shouldSkipArcForBottomPill(150.0, true));
        assertFalse(DangerWarningRules.shouldSkipArcForBottomPill(180.0, false));

        SoundCueResult first = DangerWarningRules.evaluateSoundCue(true, false, 2000L, 0L);
        assertTrue(first.playSound());
        assertTrue(first.nextCriticalActive());
        assertEquals(2000L, first.nextLastSoundMs());

        // Still critical -> no repeat sound
        SoundCueResult steady = DangerWarningRules.evaluateSoundCue(true, true, 5000L, 2000L);
        assertFalse(steady.playSound());
        assertTrue(steady.nextCriticalActive());

        // Brief drop + rising edge within cooldown -> suppressed
        SoundCueResult tooSoon = DangerWarningRules.evaluateSoundCue(true, false, 3000L, 2000L);
        assertFalse(tooSoon.playSound());
        assertEquals(2000L, tooSoon.nextLastSoundMs());

        // Rising edge after 1500ms -> plays again
        SoundCueResult ready = DangerWarningRules.evaluateSoundCue(true, false, 3500L, 2000L);
        assertTrue(ready.playSound());
        assertEquals(3500L, ready.nextLastSoundMs());
    }
}
