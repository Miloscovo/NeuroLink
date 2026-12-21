package com.neurolink.logic;

import com.neurolink.logic.ProjectionTransitionMath.TransitionKind;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProjectionTransitionMathTest {
    @Test
    void progressClampsAndCompletesAtKindDuration() {
        assertEquals(1.0f, ProjectionTransitionMath.computeProgress(TransitionKind.NONE, 100L), 1e-6f);
        assertEquals(0.0f, ProjectionTransitionMath.computeProgress(TransitionKind.CONNECT, -10L), 1e-6f);
        assertEquals(0.5f, ProjectionTransitionMath.computeProgress(TransitionKind.CONNECT, 260L), 1e-6f);
        assertEquals(1.0f, ProjectionTransitionMath.computeProgress(TransitionKind.CONNECT, 520L), 1e-6f);
        assertEquals(1.0f, ProjectionTransitionMath.computeProgress(TransitionKind.DISCONNECT_BACKLASH, 999L), 1e-6f);
    }

    @Test
    void rebootVeilPeaksEarlyAndClearsCompletelyByEnd() {
        for (TransitionKind kind : new TransitionKind[]{
                TransitionKind.CONNECT, TransitionKind.DISCONNECT_NORMAL, TransitionKind.DISCONNECT_BACKLASH
        }) {
            float flashPeak = ProjectionTransitionMath.computeRebootVeilAlpha(kind, 0.15f);
            float midFade = ProjectionTransitionMath.computeRebootVeilAlpha(kind, 0.45f);
            float finished = ProjectionTransitionMath.computeRebootVeilAlpha(kind, 1.0f);

            assertTrue(flashPeak > 0.8f, kind + " should produce crisp reboot blackout peak around 150ms");
            assertTrue(midFade < flashPeak, kind + " should open rapidly after flash window");
            assertEquals(0.0f, finished, 1e-6f, kind + " must leave zero veil at completion");
            assertEquals(1.0f, ProjectionTransitionMath.computeApertureOpenProgress(kind, 1.0f), 1e-6f);
            assertEquals(0.0f, ProjectionTransitionMath.computePulseOverlayAlpha(kind, 1.0f), 1e-6f);
        }
    }

    @Test
    void fovAndRollCurvesDistinguishConnectNormalDisconnectAndBacklash() {
        double connectPeak = ProjectionTransitionMath.computeFovOffsetDegrees(TransitionKind.CONNECT, 0.12f);
        double normalTrough = ProjectionTransitionMath.computeFovOffsetDegrees(TransitionKind.DISCONNECT_NORMAL, 0.12f);

        assertEquals(ProjectionTransitionMath.CONNECT_FOV_PEAK_DEG, connectPeak, 0.05);
        assertEquals(ProjectionTransitionMath.DISCONNECT_FOV_TROUGH_DEG, normalTrough, 0.05);
        assertEquals(0.0, ProjectionTransitionMath.computeFovOffsetDegrees(TransitionKind.CONNECT, 1.0f), 1e-6);
        assertEquals(0.0, ProjectionTransitionMath.computeFovOffsetDegrees(TransitionKind.DISCONNECT_NORMAL, 1.0f), 1e-6);

        // Normal transitions never apply Z-roll tilt
        assertEquals(0.0f, ProjectionTransitionMath.computeCameraRollDegrees(TransitionKind.CONNECT, 0.2f), 1e-6f);
        assertEquals(0.0f, ProjectionTransitionMath.computeCameraRollDegrees(TransitionKind.DISCONNECT_NORMAL, 0.2f), 1e-6f);

        // Backlash oscillates both FOV and camera Z-roll before settling back to 0
        float rollQuarter = ProjectionTransitionMath.computeCameraRollDegrees(TransitionKind.DISCONNECT_BACKLASH, 0.10f);
        float rollHalf = ProjectionTransitionMath.computeCameraRollDegrees(TransitionKind.DISCONNECT_BACKLASH, 0.25f);
        assertTrue(Math.abs(rollQuarter) > 0.5f || Math.abs(rollHalf) > 0.5f);
        assertEquals(0.0f, ProjectionTransitionMath.computeCameraRollDegrees(TransitionKind.DISCONNECT_BACKLASH, 1.0f), 1e-6f);
        assertEquals(0.0, ProjectionTransitionMath.computeFovOffsetDegrees(TransitionKind.DISCONNECT_BACKLASH, 1.0f), 1e-6);
    }

    @Test
    void hudRevealCurvesStartClosedAndReachFullVisibility() {
        assertEquals(0.0f, ProjectionTransitionMath.computeConnectCockpitReveal(0.0f), 1e-6f);
        assertEquals(1.0f, ProjectionTransitionMath.computeConnectCockpitReveal(1.0f), 1e-6f);
        assertEquals(0.0f, ProjectionTransitionMath.computeReturnTelemetryReveal(0.0f), 1e-6f);
        assertEquals(1.0f, ProjectionTransitionMath.computeReturnTelemetryReveal(1.0f), 1e-6f);
    }
}
