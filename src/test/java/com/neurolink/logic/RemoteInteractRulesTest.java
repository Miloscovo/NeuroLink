package com.neurolink.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RemoteInteractRulesTest {
    @Test
    void tier2ChipUsesTwoBandwidthAndTenEnergyWithin24Blocks() {
        assertEquals(2, NeuralChipType.REMOTE_INTERACT.tier());
        assertEquals(2, NeuralChipType.REMOTE_INTERACT.bandwidthCost());
        assertEquals(24.0, RemoteInteractRules.MAX_INTERACT_RANGE, 1e-6);
        assertEquals(10, RemoteInteractRules.INTERACT_ENERGY_COST);

        assertTrue(RemoteInteractRules.isWithinInteractRangeSq(0.0));
        assertTrue(RemoteInteractRules.isWithinInteractRangeSq(24.0 * 24.0));
        assertFalse(RemoteInteractRules.isWithinInteractRangeSq(24.01 * 24.01));
        assertFalse(RemoteInteractRules.isWithinInteractRangeSq(-1.0));
        assertFalse(RemoteInteractRules.isWithinInteractRangeSq(Double.NaN));

        assertTrue(RemoteInteractRules.isWithinRangeSq(48.0 * 48.0, 48.0));
        assertFalse(RemoteInteractRules.isWithinRangeSq(48.01 * 48.01, 48.0));
        assertTrue(RemoteInteractRules.isWithinRangeSq(80.0 * 80.0, 80.0));
        assertFalse(RemoteInteractRules.isWithinRangeSq(10.0, 0.0));
    }

    @Test
    void targetCategoryRulesExcludeHazardsAndPoweredButtonsAndCoverRedstoneGuiAndUtility() {
        assertFalse(RemoteInteractRules.isTargetCategoryAllowed(true, false, false, true, true, true, true));
        assertFalse(RemoteInteractRules.isTargetCategoryAllowed(false, true, true, false, false, false, false));
        assertTrue(RemoteInteractRules.isTargetCategoryAllowed(false, true, false, false, false, false, false));

        assertTrue(RemoteInteractRules.isTargetCategoryAllowed(false, false, false, true, false, false, false));
        assertTrue(RemoteInteractRules.isTargetCategoryAllowed(false, false, false, false, true, false, false));
        assertTrue(RemoteInteractRules.isTargetCategoryAllowed(false, false, false, false, false, true, false));
        assertTrue(RemoteInteractRules.isTargetCategoryAllowed(false, false, false, false, false, false, true));
        assertFalse(RemoteInteractRules.isTargetCategoryAllowed(false, false, false, false, false, false, false));
    }

    @Test
    void energyDeductionChecksGuiOpeningVsActionAcceptance() {
        assertFalse(RemoteInteractRules.shouldConsumeEnergy(true, false, true));
        assertTrue(RemoteInteractRules.shouldConsumeEnergy(true, true, true));
        assertTrue(RemoteInteractRules.shouldConsumeEnergy(true, true, false));

        assertFalse(RemoteInteractRules.shouldConsumeEnergy(false, false, false));
        assertTrue(RemoteInteractRules.shouldConsumeEnergy(false, false, true));
    }

    @Test
    void connectorUseRequiresSneakingChipAndBindableBlock() {
        assertEquals(
                RemoteInteractRules.ConnectorAction.PASS_NOT_SNEAKING,
                RemoteInteractRules.evaluateConnectorUse(false, false, false, true, true)
        );
        assertEquals(
                RemoteInteractRules.ConnectorAction.FAIL_UNAVAILABLE,
                RemoteInteractRules.evaluateConnectorUse(true, true, false, true, true)
        );
        assertEquals(
                RemoteInteractRules.ConnectorAction.FAIL_UNAVAILABLE,
                RemoteInteractRules.evaluateConnectorUse(true, false, true, true, true)
        );
        assertEquals(
                RemoteInteractRules.ConnectorAction.FAIL_MISSING_CHIP,
                RemoteInteractRules.evaluateConnectorUse(true, false, false, false, true)
        );
        assertEquals(
                RemoteInteractRules.ConnectorAction.FAIL_INVALID_BLOCK,
                RemoteInteractRules.evaluateConnectorUse(true, false, false, true, false)
        );
        assertEquals(
                RemoteInteractRules.ConnectorAction.BIND_OR_UNBIND,
                RemoteInteractRules.evaluateConnectorUse(true, false, false, true, true)
        );
    }
}
