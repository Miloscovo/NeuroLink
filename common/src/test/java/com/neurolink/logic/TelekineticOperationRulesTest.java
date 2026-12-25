package com.neurolink.logic;

import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TelekineticOperationRulesTest {
    @Test
    void chipFitsTier1WithRemotePullIn3Bandwidth() {
        assertEquals(1, NeuralChipType.REMOTE_WORK.tier());
        assertEquals(2, NeuralChipType.REMOTE_WORK.bandwidthCost());

        List<NeuralChipType> rackWithPull = Arrays.asList(
                NeuralChipType.REMOTE_PULL,
                null, null, null, null, null
        );
        assertTrue(NeuralInterfaceSpec.canInstallChip(1, 3, rackWithPull, 1, NeuralChipType.REMOTE_WORK));

        List<NeuralChipType> rackWithTwoChips = Arrays.asList(
                NeuralChipType.REMOTE_PULL,
                NeuralChipType.REMOTE_INTERACT,
                null, null, null, null
        );
        assertFalse(NeuralInterfaceSpec.canInstallChip(1, 3, rackWithTwoChips, 2, NeuralChipType.REMOTE_WORK));
        assertTrue(NeuralInterfaceSpec.canInstallChip(2, 5, rackWithTwoChips, 2, NeuralChipType.REMOTE_WORK));
        assertTrue(NeuralInterfaceSpec.canInstallChip(3, 8, rackWithTwoChips, 2, NeuralChipType.REMOTE_WORK));
    }

    @Test
    void singleBlockOperationAndTierRangesMatchSpec() {
        assertEquals(1, TelekineticOperationConstants.MAX_BLOCKS_PER_COMMAND);
        assertEquals(16.0, TelekineticOperationConstants.getMaxRange(1));
        assertEquals(22.0, TelekineticOperationConstants.getMaxRange(2));
        assertEquals(28.0, TelekineticOperationConstants.getMaxRange(3));
    }

    @Test
    void supportedToolsExcludeWeaponsAndDetectDurabilityFuseAt2() {
        assertTrue(TelekineticOperationConstants.isSupportedToolClass(PickaxeItem.class));
        assertTrue(TelekineticOperationConstants.isSupportedToolClass(AxeItem.class));
        assertTrue(TelekineticOperationConstants.isSupportedToolClass(ShovelItem.class));
        assertTrue(TelekineticOperationConstants.isSupportedToolClass(HoeItem.class));
        assertTrue(TelekineticOperationConstants.isSupportedToolClass(ShearsItem.class));
        assertTrue(TelekineticOperationConstants.isSupportedToolClass(FlintAndSteelItem.class));

        assertFalse(TelekineticOperationConstants.isSupportedToolClass(SwordItem.class));
        assertFalse(TelekineticOperationConstants.isSupportedToolClass(TridentItem.class));
        assertFalse(TelekineticOperationConstants.isSupportedToolClass(BowItem.class));
        assertFalse(TelekineticOperationConstants.isSupportedToolClass(CrossbowItem.class));
        assertFalse(TelekineticOperationConstants.isSupportedToolClass(Item.class));

        assertFalse(TelekineticOperationConstants.isDurabilityCritical(true, 250, 247));
        assertTrue(TelekineticOperationConstants.isDurabilityCritical(true, 250, 248));
        assertFalse(TelekineticOperationConstants.isDurabilityCritical(false, 0, 0));
    }

    @Test
    void toolOutlineColorReflectsStandbyWorkingAndOverloadThresholds() {
        assertEquals(
                TelekineticOperationConstants.HIGHLIGHT_OPTIMAL_COLOR,
                TelekineticOperationConstants.resolveToolOutlineColor(false, 0.0f)
        );
        assertEquals(
                TelekineticOperationConstants.HIGHLIGHT_OPTIMAL_COLOR,
                TelekineticOperationConstants.resolveToolOutlineColor(false, 74.9f)
        );
        assertEquals(
                TelekineticOperationConstants.HIGHLIGHT_WORKING_COLOR,
                TelekineticOperationConstants.resolveToolOutlineColor(true, 40.0f)
        );
        assertEquals(
                TelekineticOperationConstants.HIGHLIGHT_WARN_COLOR,
                TelekineticOperationConstants.resolveToolOutlineColor(true, 75.0f)
        );
        assertEquals(
                TelekineticOperationConstants.HIGHLIGHT_WARN_COLOR,
                TelekineticOperationConstants.resolveToolOutlineColor(false, 89.9f)
        );
        assertEquals(
                TelekineticOperationConstants.HIGHLIGHT_CRITICAL_COLOR,
                TelekineticOperationConstants.resolveToolOutlineColor(false, 90.0f)
        );
        assertEquals(
                TelekineticOperationConstants.HIGHLIGHT_CRITICAL_COLOR,
                TelekineticOperationConstants.resolveToolOutlineColor(true, 100.0f)
        );
    }

    @Test
    void gameModeActionPermissionsRespectSpectatorAndAdventureTags() {
        assertFalse(TelekineticOperationConstants.isGameModeActionAllowed(true, true, true, true, true, true));
        assertTrue(TelekineticOperationConstants.isGameModeActionAllowed(false, false, false, true, false, false));

        assertFalse(TelekineticOperationConstants.isGameModeActionAllowed(false, true, false, true, false, false));
        assertFalse(TelekineticOperationConstants.isGameModeActionAllowed(false, true, false, false, false, false));

        assertTrue(TelekineticOperationConstants.isGameModeActionAllowed(false, true, false, true, true, false));
        assertFalse(TelekineticOperationConstants.isGameModeActionAllowed(false, true, false, false, true, false));

        assertTrue(TelekineticOperationConstants.isGameModeActionAllowed(false, true, false, false, false, true));
        assertFalse(TelekineticOperationConstants.isGameModeActionAllowed(false, true, false, true, false, true));
        assertTrue(TelekineticOperationConstants.isGameModeActionAllowed(false, true, true, true, false, false));
    }
}
