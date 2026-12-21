package com.neurolink.logic.aibuild;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiBuildMaterializeMathTest {

    @Test
    void blockGridAlphaHoldsFullThenSmoothlyFadesToZero() {
        assertEquals(1.0f, AiBuildMaterializeMath.computeBlockGridAlpha(0L), 1e-5f);
        assertEquals(1.0f, AiBuildMaterializeMath.computeBlockGridAlpha(AiBuildMaterializeMath.BLOCK_HOLD_MS), 1e-5f);

        long midFade = AiBuildMaterializeMath.BLOCK_HOLD_MS + AiBuildMaterializeMath.BLOCK_FADE_MS / 2L;
        float midAlpha = AiBuildMaterializeMath.computeBlockGridAlpha(midFade);
        assertTrue(midAlpha > 0.45f && midAlpha < 0.55f);

        float lateFade = AiBuildMaterializeMath.computeBlockGridAlpha(AiBuildMaterializeMath.BLOCK_TOTAL_MS - 40L);
        assertTrue(lateFade > 0.0f && lateFade < midAlpha);

        assertEquals(0.0f, AiBuildMaterializeMath.computeBlockGridAlpha(AiBuildMaterializeMath.BLOCK_TOTAL_MS), 1e-5f);
        assertEquals(0.0f, AiBuildMaterializeMath.computeBlockGridAlpha(AiBuildMaterializeMath.BLOCK_TOTAL_MS + 500L), 1e-5f);

        assertFalse(AiBuildMaterializeMath.isBlockExpired(AiBuildMaterializeMath.BLOCK_TOTAL_MS - 1L));
        assertTrue(AiBuildMaterializeMath.isBlockExpired(AiBuildMaterializeMath.BLOCK_TOTAL_MS));
    }

    @Test
    void edgeGlowPeaksAtHoldToFadeTransition() {
        float startGlow = AiBuildMaterializeMath.computeBlockEdgeGlow(0L);
        float peakGlow = AiBuildMaterializeMath.computeBlockEdgeGlow(AiBuildMaterializeMath.BLOCK_HOLD_MS);
        float endGlow = AiBuildMaterializeMath.computeBlockEdgeGlow(AiBuildMaterializeMath.BLOCK_TOTAL_MS);
        assertTrue(peakGlow > startGlow);
        assertEquals(1.0f, peakGlow, 1e-5f);
        assertEquals(0.0f, endGlow, 1e-5f);
    }

    @Test
    void beamYApproachesTargetSmoothlyAndBeamAlphaEnvelopesProperly() {
        double next = AiBuildMaterializeMath.smoothBeamY(64.0, 72.0, 0.05f);
        assertTrue(next > 64.0 && next < 72.0);
        assertEquals(72.0, AiBuildMaterializeMath.smoothBeamY(71.999, 72.0, 0.05f), 1e-6);

        assertEquals(0.0f, AiBuildMaterializeMath.computeBeamAlpha(true, 0L, -1L), 1e-5f);
        assertEquals(1.0f, AiBuildMaterializeMath.computeBeamAlpha(true, AiBuildMaterializeMath.BEAM_FADE_IN_MS, -1L), 1e-5f);
        float fading = AiBuildMaterializeMath.computeBeamAlpha(false, 500L, AiBuildMaterializeMath.BEAM_FADE_OUT_MS / 2L);
        assertTrue(fading > 0.4f && fading < 0.6f);
        assertEquals(0.0f, AiBuildMaterializeMath.computeBeamAlpha(false, 500L, AiBuildMaterializeMath.BEAM_FADE_OUT_MS), 1e-5f);
    }
}
