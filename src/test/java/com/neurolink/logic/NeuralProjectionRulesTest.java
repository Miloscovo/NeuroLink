package com.neurolink.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NeuralProjectionRulesTest {
    @Test
    void constantsMatchUnified24BlockScanAndAmethystOutline() {
        assertEquals(24.0, NeuralProjectionRules.LOCK_ON_RANGE, 1e-6);
        assertEquals(0xC594F5, NeuralProjectionRules.HIJACK_OUTLINE_COLOR);
    }

    @Test
    void creeperHijackRequiresHalfHealthOrWeakeningStatus() {
        assertFalse(NeuralProjectionRules.canHijackCreeper(20.0f, 20.0f, false));
        assertFalse(NeuralProjectionRules.canHijackCreeper(10.1f, 20.0f, false));
        assertTrue(NeuralProjectionRules.canHijackCreeper(10.0f, 20.0f, false));
        assertTrue(NeuralProjectionRules.canHijackCreeper(20.0f, 20.0f, true));
        assertFalse(NeuralProjectionRules.canHijackCreeper(0.0f, 0.0f, true));
    }

    @Test
    void targetEligibilityEnforcesPowerTierChipControlAndWeakenedCreeper() {
        assertEquals(
                NeuralProjectionRules.TargetCheckResult.NO_INTERFACE_OR_POWER,
                NeuralProjectionRules.evaluateEligibility(false, 3, 2, true, false, false, true)
        );
        assertEquals(
                NeuralProjectionRules.TargetCheckResult.NEED_HIGHER_TIER,
                NeuralProjectionRules.evaluateEligibility(true, 2, 3, false, false, false, true)
        );
        assertEquals(
                NeuralProjectionRules.TargetCheckResult.MISSING_CHIP,
                NeuralProjectionRules.evaluateEligibility(true, 3, 2, false, false, false, true)
        );
        assertEquals(
                NeuralProjectionRules.TargetCheckResult.ALREADY_CONTROLLED,
                NeuralProjectionRules.evaluateEligibility(true, 3, 2, true, true, false, true)
        );
        assertEquals(
                NeuralProjectionRules.TargetCheckResult.CREEPER_NOT_WEAKENED,
                NeuralProjectionRules.evaluateEligibility(true, 3, 3, true, false, true, false)
        );
        assertEquals(
                NeuralProjectionRules.TargetCheckResult.VALID,
                NeuralProjectionRules.evaluateEligibility(true, 3, 3, true, false, true, true)
        );
        assertEquals(
                NeuralProjectionRules.TargetCheckResult.VALID,
                NeuralProjectionRules.evaluateEligibility(true, 2, 2, true, false, false, false)
        );
    }
}
