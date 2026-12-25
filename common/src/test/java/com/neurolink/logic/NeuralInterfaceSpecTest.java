package com.neurolink.logic;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NeuralInterfaceSpecTest {
    @Test
    void tier1AllowsBasicChipsWithinBandwidth3AndBlocksTier2() {
        List<NeuralChipType> rack = Arrays.asList(null, null, null, null, null, null);
        assertTrue(NeuralInterfaceSpec.canInstallChip(1, 3, rack, 0, NeuralChipType.REMOTE_PULL));
        assertFalse(NeuralInterfaceSpec.canInstallChip(1, 3, rack, 0, NeuralChipType.REMOTE_INTERACT));
        assertFalse(NeuralInterfaceSpec.canInstallChip(1, 3, rack, 0, NeuralChipType.LIGHT_LINK));
        assertFalse(NeuralInterfaceSpec.canInstallChip(1, 3, rack, 0, NeuralChipType.PROJECTILE_TRACKING));

        rack = Arrays.asList(NeuralChipType.REMOTE_PULL, NeuralChipType.REMOTE_WORK, null, null, null, null);
        assertEquals(3, NeuralInterfaceSpec.calculateUsedBandwidth(rack));
        // Duplicate chip type rejected
        assertFalse(NeuralInterfaceSpec.canInstallChip(1, 3, rack, 2, NeuralChipType.REMOTE_PULL));
    }

    @Test
    void tier2AllowsRemoteInteractAndLightLinkWithinBandwidth5AndRejectsTier3Assault() {
        List<NeuralChipType> rack = Arrays.asList(
                NeuralChipType.REMOTE_INTERACT, // 2
                NeuralChipType.REMOTE_WORK,     // 2
                null,
                null,
                null,
                null
        );
        assertEquals(4, NeuralInterfaceSpec.calculateUsedBandwidth(rack));
        assertTrue(NeuralInterfaceSpec.canInstallChip(2, 5, rack, 2, NeuralChipType.REMOTE_PULL));
        assertFalse(NeuralInterfaceSpec.canInstallChip(2, 5, rack, 2, NeuralChipType.LIGHT_LINK));
        assertFalse(NeuralInterfaceSpec.canInstallChip(2, 5, rack, 2, NeuralChipType.ASSAULT_HIJACK));
        assertFalse(NeuralInterfaceSpec.canInstallChip(2, 5, rack, 2, NeuralChipType.PROJECTILE_TRACKING));
    }

    @Test
    void tier3AllowsAssaultAndComboWithinBandwidth8AndRejectsOverBudget() {
        List<NeuralChipType> rack = Arrays.asList(
                NeuralChipType.REMOTE_WORK,     // 2
                NeuralChipType.LIGHT_LINK,      // 2
                NeuralChipType.ASSAULT_HIJACK,  // 3
                null,
                null,
                null
        );
        assertEquals(7, NeuralInterfaceSpec.calculateUsedBandwidth(rack));
        assertTrue(NeuralInterfaceSpec.canInstallChip(3, 8, rack, 3, NeuralChipType.REMOTE_PULL));
        assertFalse(NeuralInterfaceSpec.canInstallChip(3, 8, rack, 3, NeuralChipType.REMOTE_INTERACT));
        assertFalse(NeuralInterfaceSpec.canInstallChip(3, 8, rack, 3, NeuralChipType.PROJECTILE_TRACKING));

        List<NeuralChipType> comboWithTracker = Arrays.asList(
                NeuralChipType.PROJECTILE_TRACKING, // 3
                NeuralChipType.REMOTE_WORK,         // 2
                NeuralChipType.REMOTE_PULL,         // 1
                null,
                null,
                null
        );
        assertTrue(NeuralInterfaceSpec.canInstallChip(3, 8, comboWithTracker, 3, NeuralChipType.REMOTE_INTERACT));

        List<NeuralChipType> fullEight = Arrays.asList(
                NeuralChipType.REMOTE_WORK,     // 2
                NeuralChipType.LIGHT_LINK,      // 2
                NeuralChipType.ASSAULT_HIJACK,  // 3
                NeuralChipType.REMOTE_PULL,     // 1
                null,
                null
        );
        assertFalse(NeuralInterfaceSpec.canInstallChip(3, 8, fullEight, 4, NeuralChipType.REMOTE_INTERACT));
    }
}
