package com.neurolink.logic;

import java.util.List;

/**
 * Pure validation logic for neural interface tier, bandwidth capacity, and duplicate-chip prevention.
 */
public final class NeuralInterfaceSpec {
    public static final int CHIP_RACK_SIZE = 6;
    public static final int MAX_BOUND_MOBS = 3;

    private NeuralInterfaceSpec() {
    }

    public static int calculateUsedBandwidth(List<NeuralChipType> installedChips) {
        int sum = 0;
        for (NeuralChipType chip : installedChips) {
            if (chip != null) {
                sum += chip.bandwidthCost();
            }
        }
        return sum;
    }

    public static boolean canInstallChip(
            int interfaceTier,
            int maxBandwidth,
            List<NeuralChipType> currentChips,
            int targetSlot,
            NeuralChipType candidate
    ) {
        if (candidate == null || targetSlot < 0 || targetSlot >= CHIP_RACK_SIZE) {
            return false;
        }
        if (candidate.tier() > interfaceTier) {
            return false;
        }
        int usedExcludingSlot = 0;
        for (int i = 0; i < currentChips.size(); i++) {
            if (i == targetSlot) {
                continue;
            }
            NeuralChipType existing = currentChips.get(i);
            if (existing == null) {
                continue;
            }
            if (existing == candidate) {
                return false;
            }
            usedExcludingSlot += existing.bandwidthCost();
        }
        return usedExcludingSlot + candidate.bandwidthCost() <= maxBandwidth;
    }
}
