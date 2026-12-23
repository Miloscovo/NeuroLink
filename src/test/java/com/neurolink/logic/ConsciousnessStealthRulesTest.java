package com.neurolink.logic;

import com.neurolink.logic.ConsciousnessStealthRules.GhostSnapshot;
import com.neurolink.logic.ConsciousnessStealthRules.HazardCheckResult;
import com.neurolink.logic.ConsciousnessStealthRules.HazardKind;
import com.neurolink.logic.ConsciousnessStealthRules.HazardMarker;
import com.neurolink.logic.ConsciousnessStealthRules.PlaybackSample;
import com.neurolink.logic.ConsciousnessStealthRules.Point3D;
import com.neurolink.logic.ConsciousnessStealthRules.TrailPoint;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ConsciousnessStealthRulesTest {

    @Test
    void recordPointDeduplicatesAndCapsWhilePreservingOrigin() {
        List<TrailPoint> trail = new ArrayList<>();
        TrailPoint origin = new TrailPoint(0.0, 64.0, 0.0, 0.0f, 0.0f);

        assertTrue(ConsciousnessStealthRules.recordPoint(trail, origin, 5));
        // Virtually identical position & look should be skipped
        assertFalse(ConsciousnessStealthRules.recordPoint(trail, new TrailPoint(0.05, 64.0, 0.05, 1.0f, 0.5f), 5));
        // Pure rotation beyond threshold should record
        assertTrue(ConsciousnessStealthRules.recordPoint(trail, new TrailPoint(0.05, 64.0, 0.05, 10.0f, 0.0f), 5));

        for (int i = 1; i <= 10; i++) {
            ConsciousnessStealthRules.recordPoint(trail, new TrailPoint(i, 64.0, 0.0, 0.0f, 0.0f), 5);
        }

        assertEquals(5, trail.size());
        assertEquals(origin, trail.get(0));
        assertEquals(10.0, trail.get(trail.size() - 1).x(), 1.0E-6);

        assertFalse(ConsciousnessStealthRules.isTeleportJump(origin, new TrailPoint(4.0, 64.0, 0.0, 0.0f, 0.0f)));
        assertTrue(ConsciousnessStealthRules.isTeleportJump(origin, new TrailPoint(9.0, 64.0, 0.0, 0.0f, 0.0f)));
    }

    @Test
    void samplePlaybackInterpolatesEndMidpointAndOriginContinuously() {
        List<TrailPoint> trail = List.of(
                new TrailPoint(0.0, 64.0, 0.0, 350.0f, 0.0f),
                new TrailPoint(5.0, 66.0, 0.0, 0.0f, 10.0f),
                new TrailPoint(10.0, 68.0, 0.0, 10.0f, 20.0f)
        );

        PlaybackSample start = ConsciousnessStealthRules.samplePlayback(trail, 0L, 450L);
        assertEquals(10.0, start.x(), 1.0E-5);
        assertEquals(68.0, start.y(), 1.0E-5);
        assertEquals(10.0f, start.yaw(), 1.0E-3f);
        assertEquals(0.0f, start.progress(), 1.0E-5f);

        PlaybackSample mid = ConsciousnessStealthRules.samplePlayback(trail, 225L, 450L);
        assertEquals(5.0, mid.x(), 1.0E-4);
        assertEquals(66.0, mid.y(), 1.0E-4);
        assertEquals(0.0f, mid.yaw(), 1.0E-2f);
        assertEquals(10.0f, mid.pitch(), 1.0E-2f);
        assertEquals(0.5f, mid.progress(), 1.0E-5f);

        PlaybackSample end = ConsciousnessStealthRules.samplePlayback(trail, 450L, 450L);
        assertEquals(0.0, end.x(), 1.0E-5);
        assertEquals(64.0, end.y(), 1.0E-5);
        assertEquals(350.0f, end.yaw(), 1.0E-3f);
        assertEquals(1.0f, end.progress(), 1.0E-5f);

        // Verify angle wrap midpoint across 350 -> 10 passes through 0 rather than 180
        assertEquals(0.0f, ConsciousnessStealthRules.lerpAngleDegrees(350.0f, 10.0f, 0.5f), 1.0E-3f);
    }

    @Test
    void evaluateEnvironmentHazardDetectsLavaVoidAndFatalFall() {
        assertEquals(HazardKind.LAVA, ConsciousnessStealthRules.evaluateEnvironmentHazard(true, 64.0, -64, 0.0, false));
        assertEquals(HazardKind.VOID, ConsciousnessStealthRules.evaluateEnvironmentHazard(false, -67.0, -64, 20.0, false));
        assertNull(ConsciousnessStealthRules.evaluateEnvironmentHazard(false, 64.0, -64, 15.0, false));
        assertNull(ConsciousnessStealthRules.evaluateEnvironmentHazard(false, 64.0, -64, 11.9, true));
        assertEquals(HazardKind.FALL, ConsciousnessStealthRules.evaluateEnvironmentHazard(false, 64.0, -64, 12.0, true));
    }

    @Test
    void evaluateMobProximityMarksWithoutTriggeringEmergencyStealth() {
        assertEquals(HazardCheckResult.NONE, ConsciousnessStealthRules.evaluateMobProximity(false, 3.0));
        assertEquals(new HazardCheckResult(HazardKind.HOSTILE, false), ConsciousnessStealthRules.evaluateMobProximity(false, 2.2));
        assertEquals(new HazardCheckResult(HazardKind.HOSTILE, false), ConsciousnessStealthRules.evaluateMobProximity(false, 1.4));

        assertEquals(HazardCheckResult.NONE, ConsciousnessStealthRules.evaluateMobProximity(true, 6.0));
        assertEquals(new HazardCheckResult(HazardKind.WARDEN_SCULK, false), ConsciousnessStealthRules.evaluateMobProximity(true, 4.5));
        assertEquals(new HazardCheckResult(HazardKind.WARDEN_SCULK, false), ConsciousnessStealthRules.evaluateMobProximity(true, 2.9));
    }

    @Test
    void overloadRampAllowsCleanFullRunInRangeAndSpikesOutOfRange() {
        // Default 30s (600 ticks) run reaches ~80% cleanly without backlash
        double overload30s = 0.0;
        for (int i = 0; i < 600; i++) {
            overload30s = ConsciousnessStealthRules.stepStealthOverload(overload30s, 16.0, 32.0, 600, 0.05);
        }
        assertEquals(80.0, overload30s, 1.0E-3);

        // Custom 10s (200 ticks) run also scales to ~80% cleanly
        double overload10s = 0.0;
        for (int i = 0; i < 200; i++) {
            overload10s = ConsciousnessStealthRules.stepStealthOverload(overload10s, 16.0, 32.0, 200, 0.05);
        }
        assertEquals(80.0, overload10s, 1.0E-3);

        double spiked = ConsciousnessStealthRules.stepStealthOverload(overload30s, 48.0, 32.0, 600, 0.5);
        assertTrue(spiked >= 100.0);
    }

    @Test
    void echoAlphaAndHazardDeduplicationBehaveAtBoundaries() {
        assertEquals(1.0f, ConsciousnessStealthRules.computeEchoAlpha(15_000L, 15_000L), 1.0E-5f);
        assertEquals(1.0f, ConsciousnessStealthRules.computeEchoAlpha(6_000L, 15_000L), 1.0E-5f);
        float fading = ConsciousnessStealthRules.computeEchoAlpha(3_000L, 15_000L);
        assertEquals(0.25f, fading, 1.0E-5f);
        assertEquals(0.0f, ConsciousnessStealthRules.computeEchoAlpha(0L, 15_000L), 1.0E-5f);
        assertEquals(0.0f, ConsciousnessStealthRules.computeEchoAlpha(-50L, 15_000L), 1.0E-5f);

        List<HazardMarker> markers = new ArrayList<>();
        HazardMarker m1 = new HazardMarker(1.0, 64.0, 1.0, HazardKind.LAVA);
        assertTrue(ConsciousnessStealthRules.shouldAddHazardMarker(markers, m1));
        markers.add(m1);
        assertFalse(ConsciousnessStealthRules.shouldAddHazardMarker(markers, new HazardMarker(2.0, 64.0, 1.0, HazardKind.LAVA)));
        assertTrue(ConsciousnessStealthRules.shouldAddHazardMarker(markers, new HazardMarker(1.0, 64.0, 1.0, HazardKind.HOSTILE)));
    }

    @Test
    void ghostSnapshotsRespectSpacingCapAndOpacityRamp() {
        List<GhostSnapshot> ghosts = new ArrayList<>();
        assertFalse(ConsciousnessStealthRules.shouldRecordGhost(0.0, 64.0, 0.0,
                new GhostSnapshot(2.4, 64.0, 0.0, 0.0f, 0.0f, 0.0f, false)));
        assertTrue(ConsciousnessStealthRules.shouldRecordGhost(0.0, 64.0, 0.0,
                new GhostSnapshot(2.5, 64.0, 0.0, 0.0f, 0.0f, 0.0f, false)));

        for (int i = 1; i <= 20; i++) {
            ConsciousnessStealthRules.appendGhostSnapshot(
                    ghosts,
                    new GhostSnapshot(i * 2.5, 64.0, 0.0, 0.0f, 0.0f, 0.0f, i % 2 == 0),
                    ConsciousnessStealthRules.MAX_GHOST_SNAPSHOTS
            );
        }
        assertEquals(ConsciousnessStealthRules.MAX_GHOST_SNAPSHOTS, ghosts.size());
        assertEquals(7 * 2.5, ghosts.get(0).x(), 1.0E-5);
        assertEquals(20 * 2.5, ghosts.get(ghosts.size() - 1).x(), 1.0E-5);

        List<GhostSnapshot> unlimited = new ArrayList<>();
        for (int i = 1; i <= 25; i++) {
            ConsciousnessStealthRules.appendGhostSnapshot(
                    unlimited,
                    new GhostSnapshot(i * 2.5, 64.0, 0.0, 0.0f, 0.0f, 0.0f, false)
            );
        }
        assertEquals(25, unlimited.size());
        assertEquals(2.5, unlimited.get(0).x(), 1.0E-5);
        assertEquals(25 * 2.5, unlimited.get(24).x(), 1.0E-5);

        float oldest = ConsciousnessStealthRules.computeGhostAlpha(0, ghosts.size(), 1.0f);
        float newest = ConsciousnessStealthRules.computeGhostAlpha(ghosts.size() - 1, ghosts.size(), 1.0f);
        assertEquals(0.20f, oldest, 1.0E-4f);
        assertEquals(0.44f, newest, 1.0E-4f);
        assertEquals(0.0f, ConsciousnessStealthRules.computeGhostAlpha(0, ghosts.size(), 0.0f), 1.0E-5f);
        assertEquals(0.22f, ConsciousnessStealthRules.computeGhostAlpha(ghosts.size() - 1, ghosts.size(), 0.5f), 1.0E-4f);

        GhostSnapshot compat = new GhostSnapshot(1.0, 64.0, 2.0, 90.0f, 80.0f, 5.0f, true);
        assertEquals(0.0f, compat.limbPos(), 1.0E-6f);
        assertEquals(0.0f, compat.limbSpeed(), 1.0E-6f);
        assertEquals(0.0f, compat.leaningPitch(), 1.0E-6f);

        GhostSnapshot stride = new GhostSnapshot(1.0, 64.0, 2.0, 90.0f, 80.0f, 5.0f, false, 3.25f, 0.85f, 0.6f);
        assertEquals(3.25f, stride.limbPos(), 1.0E-6f);
        assertEquals(0.85f, stride.limbSpeed(), 1.0E-6f);
        assertEquals(0.6f, stride.leaningPitch(), 1.0E-6f);
    }

    @Test
    void hologramAnimationCurvesStayInSafeVisualBounds() {
        for (long t = 0L; t <= 4_000L; t += 125L) {
            float alpha = ConsciousnessStealthRules.computeHologramAlpha(t);
            assertTrue(alpha >= 0.36f && alpha <= 0.64f, "alpha out of range at " + t + ": " + alpha);
            float mix = ConsciousnessStealthRules.computeHologramColorMix(t);
            assertTrue(mix >= 0.0f && mix <= 1.0f, "mix out of range at " + t + ": " + mix);
        }
    }

    @Test
    void smoothTrailPointsAndMiterVectorsStayContinuousAndBounded() {
        List<TrailPoint> corner = List.of(
                new TrailPoint(0.0, 64.0, 0.0, 0.0f, 0.0f),
                new TrailPoint(4.0, 64.0, 0.0, 0.0f, 0.0f),
                new TrailPoint(4.0, 64.0, 4.0, 90.0f, 0.0f)
        );
        List<Point3D> smoothed = ConsciousnessStealthRules.smoothTrailPoints(corner, 0.35, 3);
        assertEquals(7, smoothed.size());
        assertEquals(0.0, smoothed.get(0).x(), 1.0E-6);
        assertEquals(64.35, smoothed.get(0).y(), 1.0E-6);
        assertEquals(4.0, smoothed.get(smoothed.size() - 1).x(), 1.0E-6);
        assertEquals(4.0, smoothed.get(smoothed.size() - 1).z(), 1.0E-6);

        double halfWidth = 0.04;
        Point3D miter = ConsciousnessStealthRules.computeMiterSideVector(
                new Point3D(0.0, 0.0, 0.0),
                new Point3D(2.0, 0.0, 0.0),
                new Point3D(2.0, 0.0, 2.0),
                2.0, 5.0, 0.0,
                halfWidth
        );
        double len = Math.sqrt(miter.x() * miter.x() + miter.y() * miter.y() + miter.z() * miter.z());
        assertTrue(Double.isFinite(len));
        assertTrue(len >= halfWidth - 1.0E-6 && len <= halfWidth * 2.2 + 1.0E-6, "unexpected miter length: " + len);

        // Extreme hairpin reversal must clamp safely
        Point3D hairpin = ConsciousnessStealthRules.computeMiterSideVector(
                new Point3D(0.0, 0.0, 0.0),
                new Point3D(2.0, 0.0, 0.0),
                new Point3D(0.1, 0.0, 0.05),
                2.0, 5.0, 0.0,
                halfWidth
        );
        double hairLen = Math.sqrt(hairpin.x() * hairpin.x() + hairpin.y() * hairpin.y() + hairpin.z() * hairpin.z());
        assertTrue(Double.isFinite(hairLen) && hairLen <= halfWidth * 2.2 + 1.0E-6);
    }
}
