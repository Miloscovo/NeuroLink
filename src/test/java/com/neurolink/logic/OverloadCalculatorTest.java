package com.neurolink.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OverloadCalculatorTest {
    @Test
    void decaysBelowWarningThresholdAndClimbsAbove75Percent() {
        double decayed = OverloadCalculator.stepOverload(30.0, 0.5, 1.0);
        assertEquals(27.0, decayed, 1e-6);

        double zeroed = OverloadCalculator.stepOverload(1.0, 0.5, 1.0);
        assertEquals(0.0, zeroed, 1e-6);

        double climbed = OverloadCalculator.stepOverload(10.0, 1.0, 1.0);
        assertEquals(22.5, climbed, 1e-6);
    }

    @Test
    void damageSpikeClampsAtHundred() {
        assertEquals(36.0, OverloadCalculator.applyDamageSpike(20.0, 4.0f), 1e-6);
        assertEquals(100.0, OverloadCalculator.applyDamageSpike(90.0, 10.0f), 1e-6);
    }

    @Test
    void computesDirectSignalRatioForIntermediate48AndAdvanced80Ranges() {
        assertEquals(0.0, OverloadCalculator.computeDirectSignalRatio(0.0, 48.0), 1e-6);
        assertEquals(0.0, OverloadCalculator.computeDirectSignalRatio(-5.0, 48.0), 1e-6);
        assertEquals(0.0, OverloadCalculator.computeDirectSignalRatio(Double.NaN, 48.0), 1e-6);

        double t2Ratio = OverloadCalculator.computeDirectSignalRatio(60.0, 48.0);
        double t3Ratio = OverloadCalculator.computeDirectSignalRatio(60.0, 80.0);
        assertEquals(60.0 / 48.0, t2Ratio, 1e-6);
        assertTrue(t2Ratio > OverloadCalculator.OVERLOAD_DISCONNECT_RATIO);
        assertEquals(60.0 / 80.0, t3Ratio, 1e-6);
        assertTrue(t3Ratio <= OverloadCalculator.OVERLOAD_WARNING_RATIO);

        assertEquals(0.5, OverloadCalculator.computeDirectSignalRatio(32.0, 0.0), 1e-6);
    }
}
