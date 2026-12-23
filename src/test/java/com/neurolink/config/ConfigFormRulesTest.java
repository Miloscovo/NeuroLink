package com.neurolink.config;

import com.neurolink.config.ConfigFormRules.FuelDraftEntry;
import com.neurolink.config.ConfigFormRules.FuelRowError;
import com.neurolink.config.ConfigFormRules.FuelValidationResult;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigFormRulesTest {
    @Test
    void ticksAndSecondsConvertAndSnapCleanly() {
        assertEquals(30.0, ConfigFormRules.ticksToSeconds(600), 1e-6);
        assertEquals(6.25, ConfigFormRules.ticksToSeconds(125), 1e-6);
        assertEquals(600, ConfigFormRules.secondsToTicks(30.0, 40, 1200));
        assertEquals(40, ConfigFormRules.secondsToTicks(0.5, 40, 1200));
        assertEquals(1200, ConfigFormRules.secondsToTicks(99.0, 40, 1200));
        assertEquals(40, ConfigFormRules.secondsToTicks(Double.NaN, 40, 1200));
        assertEquals(15.5, ConfigFormRules.snapToStep(15.3, 1.0, 60.0, 0.5), 1e-6);
    }

    @Test
    void validateFuelEntriesAllowsEmptyAndPreservesInsertionOrder() {
        FuelValidationResult empty = ConfigFormRules.validateFuelEntries(List.of());
        assertTrue(empty.allValid());
        assertTrue(empty.validFuels().isEmpty());
        assertTrue(ConfigFormRules.toOrderedFuelMap(List.of()).isEmpty());

        List<FuelDraftEntry> validEntries = List.of(
                new FuelDraftEntry("minecraft:amethyst_shard", "250"),
                new FuelDraftEntry(" minecraft:coal ", " 80 "),
                new FuelDraftEntry("thermal:redstone_servo", "500")
        );
        FuelValidationResult valid = ConfigFormRules.validateFuelEntries(validEntries);
        assertTrue(valid.allValid());
        Map<String, Integer> ordered = ConfigFormRules.toOrderedFuelMap(validEntries);
        assertEquals(List.of("minecraft:amethyst_shard", "minecraft:coal", "thermal:redstone_servo"), List.copyOf(ordered.keySet()));
        assertEquals(250, ordered.get("minecraft:amethyst_shard"));
        assertEquals(80, ordered.get("minecraft:coal"));
        assertEquals(500, ordered.get("thermal:redstone_servo"));
    }

    @Test
    void validateFuelEntriesFlagsEveryErrorKind() {
        List<FuelDraftEntry> dirty = List.of(
                new FuelDraftEntry("", "100"),
                new FuelDraftEntry("BadUpper:coal", "100"),
                new FuelDraftEntry("minecraft:redstone", "100"),
                new FuelDraftEntry("minecraft:redstone", "200"),
                new FuelDraftEntry("minecraft:stick", "abc"),
                new FuelDraftEntry("minecraft:diamond", "0"),
                new FuelDraftEntry("minecraft:emerald", "100001")
        );
        FuelValidationResult result = ConfigFormRules.validateFuelEntries(dirty);
        assertFalse(result.allValid());
        assertEquals(List.of(
                FuelRowError.EMPTY_ID,
                FuelRowError.INVALID_ID,
                FuelRowError.NONE,
                FuelRowError.DUPLICATE_ID,
                FuelRowError.INVALID_VALUE,
                FuelRowError.OUT_OF_RANGE,
                FuelRowError.OUT_OF_RANGE
        ), result.rowErrors());
        assertThrows(IllegalStateException.class, () -> ConfigFormRules.toOrderedFuelMap(dirty));
    }
}
