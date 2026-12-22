package com.neurolink.logic;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class NeuralEnergyRulesTest {
    @Test
    void tierCapacitiesAndBarMath() {
        assertEquals(1_000, NeuralEnergyRules.getMaxEnergyForTier(1));
        assertEquals(2_500, NeuralEnergyRules.getMaxEnergyForTier(2));
        assertEquals(6_000, NeuralEnergyRules.getMaxEnergyForTier(3));
        assertEquals(10, NeuralEnergyRules.REMOTE_INTERACT_COST);

        assertEquals(0, NeuralEnergyRules.computeItemBarStep(0, 1_000));
        assertEquals(1, NeuralEnergyRules.computeItemBarStep(1, 2_500));
        assertEquals(1, NeuralEnergyRules.computeItemBarStep(1, 6_000));
        assertEquals(13, NeuralEnergyRules.computeItemBarStep(1_000, 1_000));

        assertEquals(NeuralEnergyRules.COLOR_NORMAL & 0xFFFFFF, NeuralEnergyRules.computeEnergyColorRgb(500, 1_000));
        assertEquals(NeuralEnergyRules.COLOR_LOW & 0xFFFFFF, NeuralEnergyRules.computeEnergyColorRgb(150, 1_000));
        assertEquals(NeuralEnergyRules.COLOR_CRITICAL & 0xFFFFFF, NeuralEnergyRules.computeEnergyColorRgb(40, 1_000));
    }

    @Test
    void fuelAbsorptionPreventsWaste() {
        assertTrue(NeuralEnergyRules.canAbsorbFuel(0, 2_000, NeuralEnergyRules.FUEL_REDSTONE_BLOCK_VALUE));
        assertTrue(NeuralEnergyRules.canAbsorbFuel(1_100, 2_000, NeuralEnergyRules.FUEL_REDSTONE_BLOCK_VALUE));
        assertFalse(NeuralEnergyRules.canAbsorbFuel(1_200, 2_000, NeuralEnergyRules.FUEL_REDSTONE_BLOCK_VALUE));
        assertTrue(NeuralEnergyRules.canAbsorbFuel(1_850, 2_000, NeuralEnergyRules.FUEL_AMETHYST_VALUE));
        assertFalse(NeuralEnergyRules.canAbsorbFuel(0, 2_000, 0));
    }

    @Test
    void comparatorPrioritizesInterfaceThenBuffer() {
        assertEquals(0, NeuralEnergyRules.computeComparatorOutput(false, 0, 0, 0, 2_000));
        assertEquals(1, NeuralEnergyRules.computeComparatorOutput(false, 0, 0, 1, 2_000));
        assertEquals(15, NeuralEnergyRules.computeComparatorOutput(false, 0, 0, 2_000, 2_000));

        // Slotted half-charged interface overrides full buffer
        assertEquals(8, NeuralEnergyRules.computeComparatorOutput(true, 500, 1_000, 2_000, 2_000));
        assertEquals(0, NeuralEnergyRules.computeComparatorOutput(true, 0, 1_000, 2_000, 2_000));
        assertEquals(15, NeuralEnergyRules.computeComparatorOutput(true, 4_000, 4_000, 0, 2_000));
    }

    @Test
    void upgradeEnergyPreservesChargeWithoutFreeRefill() {
        assertEquals(1_000, NeuralEnergyRules.computeUpgradedEnergy(1_000, 1_000, 2_500));
        assertEquals(420, NeuralEnergyRules.computeUpgradedEnergy(420, 1_000, 2_500));
        assertEquals(0, NeuralEnergyRules.computeUpgradedEnergy(0, 1_000, 2_500));
        assertEquals(1_000, NeuralEnergyRules.computeUpgradedEnergy(3_000, 2_500, 1_000));
        assertEquals(0, NeuralEnergyRules.computeUpgradedEnergy(-5, 1_000, 2_500));
    }

    @Test
    void chargerRateMatchesSlowedChargeDurationsAndBufferUnaffected() {
        assertEquals(1, NeuralEnergyRules.CHARGER_CHARGE_RATE_PER_TICK);
        assertEquals(2_000, NeuralEnergyRules.CHARGER_MAX_BUFFER);
        assertEquals(1_000, NeuralEnergyRules.computeChargeDurationTicks(NeuralEnergyRules.T1_MAX_ENERGY,
                NeuralEnergyRules.CHARGER_CHARGE_RATE_PER_TICK));
        assertEquals(2_500, NeuralEnergyRules.computeChargeDurationTicks(NeuralEnergyRules.T2_MAX_ENERGY,
                NeuralEnergyRules.CHARGER_CHARGE_RATE_PER_TICK));
        assertEquals(6_000, NeuralEnergyRules.computeChargeDurationTicks(NeuralEnergyRules.T3_MAX_ENERGY,
                NeuralEnergyRules.CHARGER_CHARGE_RATE_PER_TICK));
        assertEquals(0, NeuralEnergyRules.computeChargeDurationTicks(0, NeuralEnergyRules.CHARGER_CHARGE_RATE_PER_TICK));
    }

    @Test
    void customFuelMapLookupHandlesValidMissingAndEdgeValues() {
        Map<String, Integer> fuels = Map.of(
                "minecraft:redstone", 100,
                "custom:battery", 450,
                "custom:zero_entry", 0
        );
        assertEquals(100, NeuralEnergyRules.getFuelEnergyValue("minecraft:redstone", fuels));
        assertEquals(450, NeuralEnergyRules.getFuelEnergyValue("custom:battery", fuels));
        assertEquals(0, NeuralEnergyRules.getFuelEnergyValue("minecraft:diamond", fuels));
        assertEquals(0, NeuralEnergyRules.getFuelEnergyValue("custom:zero_entry", fuels));
        assertEquals(0, NeuralEnergyRules.getFuelEnergyValue(null, fuels));
        assertEquals(0, NeuralEnergyRules.getFuelEnergyValue("", fuels));
        assertEquals(0, NeuralEnergyRules.getFuelEnergyValue("minecraft:redstone", null));
        assertEquals(0, NeuralEnergyRules.getFuelEnergyValue("minecraft:redstone", Map.of()));
    }
}
