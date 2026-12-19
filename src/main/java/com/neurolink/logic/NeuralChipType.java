package com.neurolink.logic;

/**
 * Defines the neural chips supported in NeuroLink.
 */
public enum NeuralChipType {
    REMOTE_PULL("chip_remote_pull", 1, 1),
    REMOTE_WORK("chip_remote_work", 1, 2),
    DANGER_WARNING("chip_danger_warning", 1, 1),
    LIGHT_LINK("chip_light_link", 2, 2),
    REMOTE_INTERACT("chip_remote_interact", 2, 2),
    NEURAL_DIVE("chip_neural_dive", 2, 2),
    SPATIAL_IMPRINT("chip_spatial_imprint", 2, 2),
    ASSAULT_HIJACK("chip_assault_hijack", 3, 3),
    PROJECTILE_TRACKING("chip_projectile_tracking", 3, 3);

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
