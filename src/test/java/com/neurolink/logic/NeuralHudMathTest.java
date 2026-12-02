package com.neurolink.logic;

import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NeuralHudMathTest {
    @Test
    void bootProgressEasesSmoothlyAndClampsBounds() {
        assertEquals(0.0f, NeuralHudMath.computeBootProgress(-50L, 400L), 1e-6f);
        assertEquals(0.0f, NeuralHudMath.computeBootProgress(0L, 400L), 1e-6f);
        float mid = NeuralHudMath.computeBootProgress(200L, 400L);
        assertTrue(mid > 0.5f && mid < 1.0f);
        assertEquals(1.0f, NeuralHudMath.computeBootProgress(400L, 400L), 1e-6f);
        assertEquals(1.0f, NeuralHudMath.computeBootProgress(900L, 400L), 1e-6f);
    }

    @Test
    void relativeBearingMatchesMinecraftYawConvention() {
        Vec3d origin = new Vec3d(0, 64, 0);
        // Yaw 0 faces +Z; body straight ahead (+Z)
        assertEquals(0.0, NeuralHudMath.computeRelativeBearingDegrees(origin, 0.0f, new Vec3d(0, 64, 16)), 1e-4);
        // Body at -X is 90 degrees to the right when facing +Z
        assertEquals(90.0, NeuralHudMath.computeRelativeBearingDegrees(origin, 0.0f, new Vec3d(-16, 64, 0)), 1e-4);
        // Body at +X is 90 degrees to the left when facing +Z
        assertEquals(-90.0, NeuralHudMath.computeRelativeBearingDegrees(origin, 0.0f, new Vec3d(16, 64, 0)), 1e-4);
        // Facing +90 (-X) looking at body at (-16, 64, 0) -> straight ahead
        assertEquals(0.0, NeuralHudMath.computeRelativeBearingDegrees(origin, 90.0f, new Vec3d(-16, 64, 0)), 1e-4);

        assertEquals(1.0f, NeuralHudMath.computeCompassOffset(135.0), 1e-6f);
        assertEquals(-1.0f, NeuralHudMath.computeCompassOffset(-150.0), 1e-6f);
    }

    @Test
    void signalStrengthAndCrosshairPriorityMatchRules() {
        assertEquals(NeuralHudMath.SignalQuality.NORMAL, NeuralHudMath.classifySignalQuality(0.5));
        assertEquals(NeuralHudMath.SignalQuality.WARNING, NeuralHudMath.classifySignalQuality(0.85));
        assertEquals(NeuralHudMath.SignalQuality.CRITICAL, NeuralHudMath.classifySignalQuality(1.15));

        assertEquals(100, NeuralHudMath.computeSignalStrengthPercent(0.0));
        assertEquals(10, NeuralHudMath.computeSignalStrengthPercent(1.0));
        assertEquals(0, NeuralHudMath.computeSignalStrengthPercent(1.05));
        assertEquals(0, NeuralHudMath.computeSignalBarCount(1.05));
        assertTrue(NeuralHudMath.computeSignalBarCount(0.2) >= 4);

        // Active tool suppresses telekinetic pull and favors retarget > remote interact
        assertEquals(
                NeuralHudMath.CrosshairActionKind.TELEKINETIC_RETARGET,
                NeuralHudMath.selectCrosshairAction(true, true, true, true, true)
        );
        assertEquals(
                NeuralHudMath.CrosshairActionKind.REMOTE_INTERACT,
                NeuralHudMath.selectCrosshairAction(true, true, false, false, true)
        );

        // Without active tool: pull > remote interact > deploy preview
        assertEquals(
                NeuralHudMath.CrosshairActionKind.TELEKINETIC_PULL,
                NeuralHudMath.selectCrosshairAction(false, true, false, true, true)
        );
        assertEquals(
                NeuralHudMath.CrosshairActionKind.REMOTE_INTERACT,
                NeuralHudMath.selectCrosshairAction(false, false, false, true, true)
        );
        assertEquals(
                NeuralHudMath.CrosshairActionKind.TELEKINETIC_DEPLOY,
                NeuralHudMath.selectCrosshairAction(false, false, false, true, false)
        );
    }

    @Test
    void crosshairChoreographyOrdersBracketsLeaderAndCardSequentially() {
        // Early phase: brackets animate first before leader & card
        float early = 0.15f;
        assertTrue(NeuralHudMath.computeBracketRevealProgress(early) > 0.4f);
        assertEquals(0.0f, NeuralHudMath.computeLeaderRevealProgress(early), 1e-6f);
        assertEquals(0.0f, NeuralHudMath.computeCardRevealProgress(early), 1e-6f);

        // Mid phase: brackets locked, leader extending, card not yet open
        float mid = 0.45f;
        assertEquals(1.0f, NeuralHudMath.computeBracketRevealProgress(mid), 1e-6f);
        float midLeader = NeuralHudMath.computeLeaderRevealProgress(mid);
        assertTrue(midLeader > 0.5f && midLeader < 1.0f);
        assertEquals(0.0f, NeuralHudMath.computeCardRevealProgress(mid), 1e-6f);

        // Late phase: leader complete, card unfolding
        float late = 0.76f;
        assertEquals(1.0f, NeuralHudMath.computeLeaderRevealProgress(late), 1e-6f);
        float lateCard = NeuralHudMath.computeCardRevealProgress(late);
        assertTrue(lateCard > 0.5f && lateCard < 1.0f);

        // Open and close stepping obey 250ms / 150ms asymmetric rates
        float opened = NeuralHudMath.stepChannelProgress(0.0f, true, 125.0f, 250L, 150L);
        assertEquals(0.5f, opened, 1e-4f);
        float closed = NeuralHudMath.stepChannelProgress(opened, false, 75.0f, 250L, 150L);
        assertEquals(0.0f, closed, 1e-4f);
    }

    @Test
    void leaderPolylineAndPulseInterpolateAcrossElbow() {
        // Diagonal (0,0)->(3,4) has len 5, horizontal (3,4)->(8,4) has len 5 (total 10)
        NeuralHudMath.PolylineTip firstSeg = NeuralHudMath.computeLeaderTip(0, 0, 3, 4, 8, 4, 0.25f);
        assertFalse(firstSeg.pastElbow());
        assertEquals(1.5f, firstSeg.tipX(), 1e-4f);
        assertEquals(2.0f, firstSeg.tipY(), 1e-4f);

        NeuralHudMath.PolylineTip secondSeg = NeuralHudMath.computeLeaderTip(0, 0, 3, 4, 8, 4, 0.8f);
        assertTrue(secondSeg.pastElbow());
        assertEquals(6.0f, secondSeg.tipX(), 1e-4f);
        assertEquals(4.0f, secondSeg.tipY(), 1e-4f);

        assertEquals(1.0f, NeuralHudMath.computePulseStrength(0L, 120L), 1e-6f);
        assertEquals(0.25f, NeuralHudMath.computePulseStrength(60L, 120L), 1e-6f);
        assertEquals(0.0f, NeuralHudMath.computePulseStrength(120L, 120L), 1e-6f);
    }

    @Test
    void visorCornerScalePulseAndSweepMathStaySafeAcrossResolutions() {
        assertEquals(1.0f, NeuralHudMath.computeVisorCornerScale(640, 360), 1e-6f);
        assertEquals(1.0f, NeuralHudMath.computeVisorCornerScale(480, 270), 1e-6f);

        float narrowScale = NeuralHudMath.computeVisorCornerScale(320, 240);
        assertTrue(narrowScale >= 0.55f && narrowScale < 1.0f);
        assertTrue(narrowScale * NeuralHudMath.VISOR_CORNER_BASE_SPAN <= 62.0f,
                "Bottom corner must stay clear of 91px centered hotbar on narrow windows");
        assertEquals(0.55f, NeuralHudMath.computeVisorCornerScale(100, 100), 1e-6f);

        // Sweep reveals elbow before tail during boot and reaches 1.0 cleanly
        float bootEarly = 0.25f;
        assertTrue(NeuralHudMath.computeCornerSweepReveal(bootEarly, 0.0f)
                > NeuralHudMath.computeCornerSweepReveal(bootEarly, 0.72f));
        assertEquals(1.0f, NeuralHudMath.computeCornerSweepReveal(1.0f, 0.72f), 1e-6f);

        // Pulse multipliers remain bounded across idle, projecting, and alert states
        for (long t : new long[]{0L, 125L, 410L, 999L}) {
            float idle = NeuralHudMath.computeVisorPulseMultiplier(t, false, false);
            float proj = NeuralHudMath.computeVisorPulseMultiplier(t, true, false);
            float alert = NeuralHudMath.computeVisorPulseMultiplier(t, false, true);
            assertTrue(idle >= 0.85f && idle <= 1.0f);
            assertTrue(proj >= 0.78f && proj <= 1.0f);
            assertTrue(alert >= 0.55f && alert <= 1.0f);
        }
    }
}
