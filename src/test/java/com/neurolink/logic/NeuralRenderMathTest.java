package com.neurolink.logic;

import net.minecraft.util.math.Vec3d;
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

    @Test
    void smoothTransitStepCapsSpeedArcsOverDistanceAndConverges() {
        Vec3d start = new Vec3d(0.0, 64.0, 0.0);
        Vec3d target = new Vec3d(20.0, 64.0, 0.0);

        Vec3d firstStep = NeuralRenderMath.computeSmoothTransitStep(
                start,
                target,
                NeuralRenderMath.MAX_TOOL_TRANSIT_SPEED,
                NeuralRenderMath.TOOL_TRANSIT_LERP,
                NeuralRenderMath.MAX_TOOL_ARC_LIFT
        );
        assertEquals(NeuralRenderMath.MAX_TOOL_TRANSIT_SPEED, firstStep.x - start.x, 1e-4);
        assertTrue(firstStep.y > start.y, "Long transit should apply upward launch arc");

        Vec3d pos = start;
        for (int tick = 0; tick < 60; tick++) {
            pos = NeuralRenderMath.computeSmoothTransitStep(
                    pos,
                    target,
                    NeuralRenderMath.MAX_TOOL_TRANSIT_SPEED,
                    NeuralRenderMath.TOOL_TRANSIT_LERP,
                    NeuralRenderMath.MAX_TOOL_ARC_LIFT
            );
        }
        assertEquals(0.0, pos.distanceTo(target), 1e-3);
    }

    @Test
    void yawSteppingWrapsAcross180BoundaryAndCapsTurnRate() {
        float wrapped = NeuralRenderMath.stepYawSmoothly(170.0f, -170.0f, 15.0f);
        assertEquals(-175.0f, wrapped, 1e-4f);

        float arrived = NeuralRenderMath.stepYawSmoothly(-175.0f, -170.0f, 15.0f);
        assertEquals(-170.0f, arrived, 1e-4f);
    }

    @Test
    void flightAttitudeIdleHoverAndClassicWorkSwingAreBounded() {
        assertEquals(0.0f, NeuralRenderMath.computeToolFlightPitchDeg(0.0f), 1e-6f);
        assertEquals(-28.0f, NeuralRenderMath.computeToolFlightPitchDeg((float) NeuralRenderMath.MAX_TOOL_TRANSIT_SPEED), 1e-4f);

        float rightBank = NeuralRenderMath.computeToolBankRollDeg(20.0f, 1.0f);
        float leftBank = NeuralRenderMath.computeToolBankRollDeg(-20.0f, 1.0f);
        assertTrue(rightBank > 0.0f);
        assertEquals(-rightBank, leftBank, 1e-4f);

        NeuralRenderMath.ToolIdleMotion idle = NeuralRenderMath.computeToolIdleMotion(10.0f);
        assertTrue(Math.abs(idle.bobY()) <= 0.105f);
        assertTrue(Math.abs(idle.driftX()) <= 0.046f);

        float minSwing = Float.POSITIVE_INFINITY;
        float maxSwing = Float.NEGATIVE_INFINITY;
        float maxBob = 0.0f;
        for (int tick = 0; tick < 80; tick++) {
            float t = tick * 0.25f;
            float bob = NeuralRenderMath.computeClassicWorkBobY(t);
            float swing = NeuralRenderMath.computeClassicWorkSwingDeg(t);
            assertTrue(Math.abs(bob) <= 0.08f + 1e-4f);
            assertTrue(Math.abs(swing) <= 40.0f + 1e-3f);
            maxBob = Math.max(maxBob, Math.abs(bob));
            minSwing = Math.min(minSwing, swing);
            maxSwing = Math.max(maxSwing, swing);
        }
        assertTrue(maxBob > 0.075f);
        assertTrue(maxSwing > 39.0f && minSwing < -39.0f);
        assertEquals(0.0f, NeuralRenderMath.computeClassicWorkBobY(Float.NaN), 1e-6f);
        assertEquals(0.0f, NeuralRenderMath.computeClassicWorkSwingDeg(Float.POSITIVE_INFINITY), 1e-6f);
    }
}
