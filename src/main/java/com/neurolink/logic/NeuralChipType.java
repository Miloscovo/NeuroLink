package com.neurolink.logic;

/**
 * Defines the four neural chips supported in v0.1 MVP.
 */
public enum NeuralChipType {
    GAZE_REDSTONE("chip_gaze_redstone", 1, 1),
    VITAL_SCAN("chip_vital_scan", 1, 1),
    TELEKINETIC_PULL("chip_telekinetic_pull", 1, 1),
    TELEKINETIC_OPERATION("chip_telekinetic_operation", 1, 2),
    LIGHT_LINK("chip_light_link", 2, 2),
    ASSAULT_HIJACK("chip_assault_hijack", 2, 3);

    private final String id;
    private final int tier;
    private final int bandwidthCost;

    NeuralChipType(String id, int tier, int bandwidthCost) {
        this.id = id;
        this.tier = tier;
        this.bandwidthCost = bandwidthCost;
    }

    public String id() {
        return id;
    }

    public int tier() {
        return tier;
    }

    public int bandwidthCost() {
        return bandwidthCost;
    }
}
