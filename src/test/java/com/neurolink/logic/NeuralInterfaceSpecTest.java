package com.neurolink.logic;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NeuralInterfaceSpecTest {
    @Test
    void tier1AllowsBasicChipsWithinBandwidth3AndBlocksTier2() {
        List<NeuralChipType> rack = Arrays.asList(null, null, null, null, null, null);
        assertTrue(NeuralInterfaceSpec.canInstallChip(1, 3, rack, 0, NeuralChipType.GAZE_REDSTONE));
        assertFalse(NeuralInterfaceSpec.canInstallChip(1, 3, rack, 0, NeuralChipType.LIGHT_LINK));

        rack = Arrays.asList(NeuralChipType.GAZE_REDSTONE, NeuralChipType.TELEKINETIC_PULL, null, null, null, null);
        assertEquals(2, NeuralInterfaceSpec.calculateUsedBandwidth(rack));
        // Duplicate chip type rejected
        assertFalse(NeuralInterfaceSpec.canInstallChip(1, 3, rack, 2, NeuralChipType.GAZE_REDSTONE));
    }

    @Test
    void tier2AllowsAllFourChipsExactlyAtBandwidthLimitAndRejectsOverBudget() {
        List<NeuralChipType> rack = Arrays.asList(
                NeuralChipType.GAZE_REDSTONE,   // 1
                NeuralChipType.TELEKINETIC_PULL,// 1
                NeuralChipType.LIGHT_LINK,      // 2
                null,
                null,
                null
        );
        assertEquals(4, NeuralInterfaceSpec.calculateUsedBandwidth(rack));
        // Assault Hijack costs 3 -> 4 + 3 = 7 > 6 -> rejected
        assertFalse(NeuralInterfaceSpec.canInstallChip(2, 6, rack, 3, NeuralChipType.ASSAULT_HIJACK));

        // Replacing Light Link (slot 2, cost 2) with Assault Hijack (cost 3) -> 1 + 1 + 3 = 5 <= 6 -> allowed!
        assertTrue(NeuralInterfaceSpec.canInstallChip(2, 6, rack, 2, NeuralChipType.ASSAULT_HIJACK));

        // Replacing Gaze Redstone (slot 0) removed -> 1 + 2 + 3 = 6 <= 6 -> allowed
        List<NeuralChipType> combo = Arrays.asList(
                NeuralChipType.TELEKINETIC_PULL,
                NeuralChipType.LIGHT_LINK,
                null,
                null,
                null,
                null
        );
        assertTrue(NeuralInterfaceSpec.canInstallChip(2, 6, combo, 2, NeuralChipType.ASSAULT_HIJACK));
    }
}
