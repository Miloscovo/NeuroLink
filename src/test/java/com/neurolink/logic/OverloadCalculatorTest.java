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
}
