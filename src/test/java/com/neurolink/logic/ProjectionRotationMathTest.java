package com.neurolink.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProjectionRotationMathTest {
    @Test
    void normalizePrevAnglePrevents360MeridianSpin() {
        float prev = -179.0f;
        float target = 181.0f;
        float adjusted = ProjectionRotationMath.normalizePrevAngleNearTarget(prev, target);

        assertEquals(181.0f, adjusted, 0.001f);
        assertTrue(Math.abs(target - adjusted) <= 180.0f);
    }

    @Test
    void normalizePrevAngleWrapsNegativeTurnContinuously() {
        float prev = 179.0f;
        float target = -182.0f;
        float adjusted = ProjectionRotationMath.normalizePrevAngleNearTarget(prev, target);

        assertEquals(-181.0f, adjusted, 0.001f);
        assertTrue(Math.abs(target - adjusted) <= 180.0f);
    }

    @Test
    void normalizePrevAngleHandlesMultiTurnOffsetsAndNonFiniteInputs() {
        assertEquals(722.0f, ProjectionRotationMath.normalizePrevAngleNearTarget(2.0f, 725.0f), 0.001f);
        assertEquals(45.0f, ProjectionRotationMath.normalizePrevAngleNearTarget(Float.NaN, 45.0f), 0.001f);
        assertEquals(0.0f, ProjectionRotationMath.normalizePrevAngleNearTarget(10.0f, Float.POSITIVE_INFINITY), 0.001f);
    }

    @Test
    void clampPitchBoundsToVanillaRange() {
        assertEquals(-90.0f, ProjectionRotationMath.clampPitch(-125.0f), 0.001f);
        assertEquals(90.0f, ProjectionRotationMath.clampPitch(95.0f), 0.001f);
        assertEquals(22.5f, ProjectionRotationMath.clampPitch(22.5f), 0.001f);
        assertEquals(0.0f, ProjectionRotationMath.clampPitch(Float.NaN), 0.001f);
    }
}
