package com.neurolink.config;

import com.neurolink.config.NeuroLinkConfig.EnergyConfig;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure validation and unit-conversion helpers used by the NeuroLink configuration menu.
 */
public final class ConfigFormRules {
    public static final double TICKS_PER_SECOND = 20.0;

    public enum FuelRowError {
        NONE,
        EMPTY_ID,
        INVALID_ID,
        DUPLICATE_ID,
        INVALID_VALUE,
        OUT_OF_RANGE
    }

    public record FuelDraftEntry(String itemId, String valueText) {
    }

    public record FuelValidationResult(
            List<FuelRowError> rowErrors,
            Map<String, Integer> validFuels,
            boolean allValid
    ) {
    }

    private ConfigFormRules() {
    }

    public static double ticksToSeconds(int ticks) {
        return ticks / TICKS_PER_SECOND;
    }

    public static int secondsToTicks(double seconds, int minTicks, int maxTicks) {
        if (!Double.isFinite(seconds)) {
            return minTicks;
        }
        int ticks = (int) Math.round(seconds * TICKS_PER_SECOND);
        return Math.max(minTicks, Math.min(maxTicks, ticks));
    }

    public static double snapToStep(double raw, double min, double max, double step) {
        if (!Double.isFinite(raw) || !Double.isFinite(step) || step <= 0.0) {
            return min;
        }
        double snapped = Math.round(raw / step) * step;
        double rounded = Math.round(snapped * 100.0) / 100.0;
        return Math.max(min, Math.min(max, rounded));
    }

    public static FuelValidationResult validateFuelEntries(List<FuelDraftEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return new FuelValidationResult(List.of(), Map.of(), true);
        }

        List<FuelRowError> errors = new ArrayList<>(entries.size());
        Map<String, Integer> result = new LinkedHashMap<>();
        Set<String> seenIds = new HashSet<>();
        boolean allValid = true;

        for (FuelDraftEntry entry : entries) {
            String id = entry.itemId() == null ? "" : entry.itemId().trim();
            String valStr = entry.valueText() == null ? "" : entry.valueText().trim();

            FuelRowError err = FuelRowError.NONE;
            int parsedValue = 0;

            if (id.isEmpty()) {
                err = FuelRowError.EMPTY_ID;
            } else if (!EnergyConfig.isValidFuelItemId(id)) {
                err = FuelRowError.INVALID_ID;
            } else if (!seenIds.add(id)) {
                err = FuelRowError.DUPLICATE_ID;
            } else {
                try {
                    parsedValue = Integer.parseInt(valStr);
                    if (parsedValue < EnergyConfig.MIN_FUEL_VALUE || parsedValue > EnergyConfig.MAX_FUEL_VALUE) {
                        err = FuelRowError.OUT_OF_RANGE;
                    }
                } catch (NumberFormatException ex) {
                    err = FuelRowError.INVALID_VALUE;
                }
            }

            errors.add(err);
            if (err == FuelRowError.NONE) {
                result.put(id, parsedValue);
            } else {
                allValid = false;
            }
        }

        return new FuelValidationResult(
                List.copyOf(errors),
                allValid ? Map.copyOf(new LinkedHashMap<>(result)) : Map.of(),
                allValid
        );
    }

    public static Map<String, Integer> toOrderedFuelMap(List<FuelDraftEntry> entries) {
        FuelValidationResult validated = validateFuelEntries(entries);
        if (!validated.allValid()) {
            throw new IllegalStateException("Cannot build fuel map from invalid draft entries");
        }
        Map<String, Integer> ordered = new LinkedHashMap<>();
        for (FuelDraftEntry entry : entries) {
            String id = entry.itemId().trim();
            int val = Integer.parseInt(entry.valueText().trim());
            ordered.put(id, val);
        }
        return ordered;
    }
}
