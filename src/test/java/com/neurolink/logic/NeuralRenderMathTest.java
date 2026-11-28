package com.neurolink.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NeuralRenderMathTest {
    @Test
    void headScaleExpandsOnlyWhenHelmetEquipped() {
        assertEquals(1.0f, NeuralRenderMath.resolveHeadScale(false), 1e-6f);
        assertEquals(1.14f, NeuralRenderMath.resolveHeadScale(true), 1e-6f);
        assertEquals(-0.25f, NeuralRenderMath.HEAD_CENTER_Y_BLOCKS, 1e-6f);
    }

    @Test
    void projectionPulseAlphaStaysBounded() {
        for (int tick = 0; tick < 200; tick++) {
            float alpha = NeuralRenderMath.computeProjectionPulseAlpha(tick * 0.5f);
            assertTrue(alpha >= 0.43f && alpha <= 1.0f, "Alpha out of expected pulse range: " + alpha);
        }
    }

    @Test
    void tendrilPoseDormantWhenUnpoweredAndMirroredRollWhenPowered() {
        assertEquals(
                NeuralRenderMath.TendrilPose.ZERO,
                NeuralRenderMath.computeTendrilPose(40.0f, false, false)
        );
        assertEquals(
                NeuralRenderMath.TendrilPose.ZERO,
                NeuralRenderMath.computeTendrilPose(40.0f, false, true)
        );

        NeuralRenderMath.TendrilPose idlePose = NeuralRenderMath.computeTendrilPose(12.0f, true, false);
        assertEquals(-idlePose.leftRoll(), idlePose.rightRoll(), 1e-6f);
        assertTrue(Math.abs(idlePose.leftPitch()) <= 0.06f + 1e-6f);
        assertTrue(Math.abs(idlePose.leftRoll()) <= 0.05f + 1e-6f);

        NeuralRenderMath.TendrilPose bodyPose = NeuralRenderMath.computeTendrilPose(12.0f, true, true);
        assertEquals(-bodyPose.leftRoll(), bodyPose.rightRoll(), 1e-6f);
        assertTrue(Math.abs(bodyPose.leftPitch()) <= 0.11f + 1e-6f);
        assertTrue(Math.abs(bodyPose.leftRoll()) <= 0.09f + 1e-6f);
    }

    @Test
    void minimumBlockLightPreservesBrighterLightAndRaisesDarkCaves() {
        assertEquals(11, NeuralRenderMath.applyMinimumBlockLight(0, NeuralRenderMath.MIN_TOOL_BLOCK_LIGHT));
        assertEquals(11, NeuralRenderMath.applyMinimumBlockLight(5, NeuralRenderMath.MIN_TOOL_BLOCK_LIGHT));
        assertEquals(14, NeuralRenderMath.applyMinimumBlockLight(14, NeuralRenderMath.MIN_TOOL_BLOCK_LIGHT));
        assertEquals(15, NeuralRenderMath.applyMinimumBlockLight(20, 20));
        assertEquals(11, NeuralRenderMath.applyMinimumBlockLight(-3, NeuralRenderMath.MIN_TOOL_BLOCK_LIGHT));
    }
}
