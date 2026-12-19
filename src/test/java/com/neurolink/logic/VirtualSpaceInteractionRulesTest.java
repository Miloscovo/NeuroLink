package com.neurolink.logic;

import com.neurolink.logic.VirtualSpaceInteractionRules.BuildBounds;
import com.neurolink.logic.VirtualSpaceInteractionRules.EntryBuildAction;
import com.neurolink.logic.VirtualSpaceInteractionRules.PlacementCheck;
import com.neurolink.logic.VirtualSpaceInteractionRules.ResizeFace;
import com.neurolink.logic.VirtualSpaceInteractionRules.RightClickIntent;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VirtualSpaceInteractionRulesTest {
    @Test
    void placementBlocklistRejectsExcludedGridAndTntWhileAllowingNormalAndEmptyShellBlocks() {
        assertTrue(VirtualSpaceInteractionRules.isDisallowedPlacementBlockId(null));
        assertTrue(VirtualSpaceInteractionRules.isDisallowedPlacementBlockId(new Identifier("minecraft", "bedrock")));
        assertTrue(VirtualSpaceInteractionRules.isDisallowedPlacementBlockId(new Identifier("minecraft", "command_block")));
        assertTrue(VirtualSpaceInteractionRules.isDisallowedPlacementBlockId(new Identifier("minecraft", "nether_portal")));
        assertTrue(VirtualSpaceInteractionRules.isDisallowedPlacementBlockId(new Identifier("minecraft", "tnt")));
        assertTrue(VirtualSpaceInteractionRules.isDisallowedPlacementBlockId(new Identifier("neurolink", "sculk_grid_block")));
        assertTrue(VirtualSpaceInteractionRules.isDisallowedPlacementBlockId(new Identifier("neurolink", "sculk_grid_border")));

        assertFalse(VirtualSpaceInteractionRules.isDisallowedPlacementBlockId(new Identifier("minecraft", "stone")));
        assertFalse(VirtualSpaceInteractionRules.isDisallowedPlacementBlockId(new Identifier("minecraft", "redstone_torch")));
        assertFalse(VirtualSpaceInteractionRules.isDisallowedPlacementBlockId(new Identifier("minecraft", "chest")));
        assertFalse(VirtualSpaceInteractionRules.isDisallowedPlacementBlockId(new Identifier("minecraft", "shulker_box")));
        assertFalse(VirtualSpaceInteractionRules.isDisallowedPlacementBlockId(new Identifier("minecraft", "crafting_table")));
        assertFalse(VirtualSpaceInteractionRules.isDisallowedPlacementBlockId(new Identifier("minecraft", "oak_sign")));
    }

    @Test
    void interactionBlocklistCoversGuiItemHoldingAndHazardBlocksWithoutBlockingRedstone() {
        assertTrue(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("neurolink", "neural_charger")));
        assertTrue(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "chiseled_bookshelf")));
        assertTrue(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "jukebox")));
        assertTrue(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "decorated_pot")));
        assertTrue(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "campfire")));
        assertTrue(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "composter")));
        assertTrue(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "flower_pot")));
        assertTrue(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "water_cauldron")));
        assertTrue(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "cake")));
        assertTrue(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "beehive")));
        assertTrue(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "dragon_egg")));
        assertTrue(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "respawn_anchor")));
        assertTrue(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "ender_chest")));
        assertTrue(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "crafting_table")));
        assertTrue(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "anvil")));
        assertTrue(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "lectern")));
        assertTrue(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "command_block")));

        assertFalse(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "oak_door")));
        assertFalse(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "oak_trapdoor")));
        assertFalse(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "stone_button")));
        assertFalse(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "lever")));
        assertFalse(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "note_block")));
        assertFalse(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "repeater")));
        assertFalse(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "comparator")));
        assertFalse(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "bell")));
        assertFalse(VirtualSpaceInteractionRules.isBlockedInteractionBlockId(new Identifier("minecraft", "redstone_torch")));
    }

    @Test
    void buildBoundsEnforcePersonalSlotRadiusAndVerticalLimits() {
        assertTrue(VirtualSpaceInteractionRules.isWithinBuildBounds(new BlockPos(0, VirtualSpaceRules.SPAWN_Y, 0), 0));
        assertTrue(VirtualSpaceInteractionRules.isWithinBuildBounds(new BlockPos(96, (int) VirtualSpaceRules.MAX_ALLOWED_Y, -96), 0));
        assertFalse(VirtualSpaceInteractionRules.isWithinBuildBounds(new BlockPos(0, VirtualSpaceRules.SURFACE_Y, 0), 0));
        assertFalse(VirtualSpaceInteractionRules.isWithinBuildBounds(new BlockPos(0, (int) VirtualSpaceRules.MAX_ALLOWED_Y + 1, 0), 0));
        assertFalse(VirtualSpaceInteractionRules.isWithinBuildBounds(new BlockPos(97, VirtualSpaceRules.SPAWN_Y, 0), 0));

        assertTrue(VirtualSpaceInteractionRules.isWithinBuildBounds(new BlockPos(512, VirtualSpaceRules.SPAWN_Y, 0), 1));
        assertFalse(VirtualSpaceInteractionRules.isWithinBuildBounds(new BlockPos(0, VirtualSpaceRules.SPAWN_Y, 0), 1));
    }

    @Test
    void rightClickIntentResolvesScannerContainerBypassAndNormalInteraction() {
        assertEquals(RightClickIntent.BLOCK_SCANNER,
                VirtualSpaceInteractionRules.resolveRightClickIntent(true, false, false, true));
        assertEquals(RightClickIntent.BLOCK_SCANNER,
                VirtualSpaceInteractionRules.resolveRightClickIntent(true, true, true, true));

        assertEquals(RightClickIntent.BLOCK_CONTAINER_OR_GUI,
                VirtualSpaceInteractionRules.resolveRightClickIntent(false, true, false, true));
        assertEquals(RightClickIntent.BLOCK_CONTAINER_OR_GUI,
                VirtualSpaceInteractionRules.resolveRightClickIntent(false, true, true, false));

        assertEquals(RightClickIntent.SANDBOX_PLACE_ONLY,
                VirtualSpaceInteractionRules.resolveRightClickIntent(false, true, true, true));
        assertEquals(RightClickIntent.SANDBOX_PLACE_ONLY,
                VirtualSpaceInteractionRules.resolveRightClickIntent(false, false, true, true));

        assertEquals(RightClickIntent.ALLOW_USE_THEN_SANDBOX_PLACE,
                VirtualSpaceInteractionRules.resolveRightClickIntent(false, false, false, false));
        assertEquals(RightClickIntent.ALLOW_USE_THEN_SANDBOX_PLACE,
                VirtualSpaceInteractionRules.resolveRightClickIntent(false, false, false, true));
    }

    @Test
    void placementEvaluationChecksEmptyFluidDisallowedAndBoundsInOrder() {
        assertEquals(PlacementCheck.EMPTY_PASS,
                VirtualSpaceInteractionRules.evaluatePlacement(true, false, false, false, false));
        assertEquals(PlacementCheck.NOT_BLOCK_ITEM,
                VirtualSpaceInteractionRules.evaluatePlacement(false, false, false, false, true));
        assertEquals(PlacementCheck.NOT_BLOCK_ITEM,
                VirtualSpaceInteractionRules.evaluatePlacement(false, true, true, false, true));
        assertEquals(PlacementCheck.DISALLOWED_BLOCK,
                VirtualSpaceInteractionRules.evaluatePlacement(false, true, false, true, false));
        assertEquals(PlacementCheck.OUT_OF_BOUNDS,
                VirtualSpaceInteractionRules.evaluatePlacement(false, true, false, false, false));
        assertEquals(PlacementCheck.ALLOW,
                VirtualSpaceInteractionRules.evaluatePlacement(false, true, false, false, true));
    }

    @Test
    void stripUnsafePlacementNbtRemovesContainerAndEntityPayloadsWithoutMutatingSource() {
        assertNull(VirtualSpaceInteractionRules.stripUnsafePlacementNbt(null));
        assertNull(VirtualSpaceInteractionRules.stripUnsafePlacementNbt(new NbtCompound()));

        NbtCompound onlyUnsafe = new NbtCompound();
        onlyUnsafe.put(VirtualSpaceInteractionRules.NBT_BLOCK_ENTITY_TAG, new NbtCompound());
        onlyUnsafe.put(VirtualSpaceInteractionRules.NBT_ENTITY_TAG, new NbtCompound());
        assertNull(VirtualSpaceInteractionRules.stripUnsafePlacementNbt(onlyUnsafe));
        assertTrue(onlyUnsafe.contains(VirtualSpaceInteractionRules.NBT_BLOCK_ENTITY_TAG));

        NbtCompound mixed = new NbtCompound();
        mixed.put(VirtualSpaceInteractionRules.NBT_BLOCK_ENTITY_TAG, new NbtCompound());
        NbtCompound display = new NbtCompound();
        display.putString("Name", "{\"text\":\"Demo\"}");
        mixed.put("display", display);

        NbtCompound stripped = VirtualSpaceInteractionRules.stripUnsafePlacementNbt(mixed);
        assertNotNull(stripped);
        assertFalse(stripped.contains(VirtualSpaceInteractionRules.NBT_BLOCK_ENTITY_TAG));
        assertFalse(stripped.contains(VirtualSpaceInteractionRules.NBT_ENTITY_TAG));
        assertTrue(stripped.contains("display"));
        assertTrue(mixed.contains(VirtualSpaceInteractionRules.NBT_BLOCK_ENTITY_TAG));
    }

    @Test
    void activeBuildBoundsEnforceZoneContainmentAndRejectNullZone() {
        BuildBounds bounds = new BuildBounds(10, VirtualSpaceRules.SPAWN_Y, -5, 4, 3, 6);
        assertFalse(VirtualSpaceInteractionRules.isWithinActiveBuildBounds(null, new BlockPos(10, VirtualSpaceRules.SPAWN_Y, -5), 0));
        assertTrue(VirtualSpaceInteractionRules.isWithinActiveBuildBounds(bounds, new BlockPos(10, VirtualSpaceRules.SPAWN_Y, -5), 0));
        assertTrue(VirtualSpaceInteractionRules.isWithinActiveBuildBounds(bounds, new BlockPos(13, VirtualSpaceRules.SPAWN_Y + 2, 0), 0));
        assertFalse(VirtualSpaceInteractionRules.isWithinActiveBuildBounds(bounds, new BlockPos(14, VirtualSpaceRules.SPAWN_Y, -5), 0));
        assertFalse(VirtualSpaceInteractionRules.isWithinActiveBuildBounds(bounds, new BlockPos(10, VirtualSpaceRules.SPAWN_Y + 3, -5), 0));
        assertFalse(VirtualSpaceInteractionRules.isWithinActiveBuildBounds(bounds, new BlockPos(10, VirtualSpaceRules.SURFACE_Y, -5), 0));
        assertFalse(VirtualSpaceInteractionRules.isWithinActiveBuildBounds(bounds, new BlockPos(10, VirtualSpaceRules.SPAWN_Y, -5), 1));
    }

    @Test
    void resizeFaceResolutionMapsPitchAndCardinalYawCleanly() {
        assertEquals(ResizeFace.TOP, VirtualSpaceInteractionRules.resolveResizeFace(0.0f, -45.0f));
        assertEquals(ResizeFace.TOP, VirtualSpaceInteractionRules.resolveResizeFace(180.0f, -80.0f));
        assertEquals(ResizeFace.SOUTH, VirtualSpaceInteractionRules.resolveResizeFace(0.0f, -44.9f));
        assertEquals(ResizeFace.WEST, VirtualSpaceInteractionRules.resolveResizeFace(90.0f, 0.0f));
        assertEquals(ResizeFace.NORTH, VirtualSpaceInteractionRules.resolveResizeFace(180.0f, 10.0f));
        assertEquals(ResizeFace.NORTH, VirtualSpaceInteractionRules.resolveResizeFace(-180.0f, 0.0f));
        assertEquals(ResizeFace.EAST, VirtualSpaceInteractionRules.resolveResizeFace(-90.0f, 0.0f));
        assertEquals(ResizeFace.EAST, VirtualSpaceInteractionRules.resolveResizeFace(270.0f, 0.0f));
    }

    @Test
    void resizeSingleFaceClampsMinimumSizePersonalSlotBoundsAndTopHeight() {
        BuildBounds base = new BuildBounds(0, VirtualSpaceRules.SPAWN_Y, 0, 4, 3, 4);

        assertEquals(new BuildBounds(0, VirtualSpaceRules.SPAWN_Y, 0, 5, 3, 4),
                VirtualSpaceInteractionRules.resizeSingleFace(base, ResizeFace.EAST, 1, 0));
        assertEquals(new BuildBounds(-2, VirtualSpaceRules.SPAWN_Y, 0, 6, 3, 4),
                VirtualSpaceInteractionRules.resizeSingleFace(base, ResizeFace.WEST, 2, 0));
        assertEquals(new BuildBounds(0, VirtualSpaceRules.SPAWN_Y, 0, 4, 3, 7),
                VirtualSpaceInteractionRules.resizeSingleFace(base, ResizeFace.SOUTH, 3, 0));
        assertEquals(new BuildBounds(0, VirtualSpaceRules.SPAWN_Y, -1, 4, 3, 5),
                VirtualSpaceInteractionRules.resizeSingleFace(base, ResizeFace.NORTH, 1, 0));
        assertEquals(new BuildBounds(0, VirtualSpaceRules.SPAWN_Y, 0, 4, 5, 4),
                VirtualSpaceInteractionRules.resizeSingleFace(base, ResizeFace.TOP, 2, 0));

        // Minimum 1x1x1 shrink clamp
        BuildBounds shrunkX = VirtualSpaceInteractionRules.resizeSingleFace(base, ResizeFace.EAST, -10, 0);
        assertEquals(1, shrunkX.width());
        assertEquals(0, shrunkX.originX());
        BuildBounds shrunkWest = VirtualSpaceInteractionRules.resizeSingleFace(base, ResizeFace.WEST, -10, 0);
        assertEquals(1, shrunkWest.width());
        assertEquals(3, shrunkWest.originX());
        BuildBounds shrunkTop = VirtualSpaceInteractionRules.resizeSingleFace(base, ResizeFace.TOP, -10, 0);
        assertEquals(1, shrunkTop.height());

        // Personal slot radius (±96) and vertical cap (250)
        BuildBounds slot1Base = new BuildBounds(512, VirtualSpaceRules.SPAWN_Y, 0, 2, 2, 2);
        BuildBounds maxEast = VirtualSpaceInteractionRules.resizeSingleFace(slot1Base, ResizeFace.EAST, 500, 1);
        assertEquals(512 + 96, maxEast.maxX());
        assertTrue(VirtualSpaceInteractionRules.isValidResizedBounds(maxEast, 1));

        BuildBounds maxWest = VirtualSpaceInteractionRules.resizeSingleFace(slot1Base, ResizeFace.WEST, 500, 1);
        assertEquals(512 - 96, maxWest.originX());
        assertTrue(VirtualSpaceInteractionRules.isValidResizedBounds(maxWest, 1));

        BuildBounds maxTop = VirtualSpaceInteractionRules.resizeSingleFace(slot1Base, ResizeFace.TOP, 500, 1);
        assertEquals((int) VirtualSpaceRules.MAX_ALLOWED_Y, maxTop.maxY());
        assertTrue(VirtualSpaceInteractionRules.isValidResizedBounds(maxTop, 1));

        assertFalse(VirtualSpaceInteractionRules.isValidResizedBounds(
                new BuildBounds(512 + 95, VirtualSpaceRules.SPAWN_Y, 0, 5, 2, 2), 1
        ));
    }

    @Test
    void entryBuildActionPreservesExistingAndClearedZonesUntilNewImprintVersion() {
        // No imprint
        assertEquals(EntryBuildAction.KEEP_CLEARED,
                VirtualSpaceInteractionRules.resolveEntryBuildAction(false, 0, false, false, 0));
        assertEquals(EntryBuildAction.KEEP_EXISTING,
                VirtualSpaceInteractionRules.resolveEntryBuildAction(false, 0, true, true, 1));

        // First entry with imprint or newer imprint version reproduces
        assertEquals(EntryBuildAction.REPRODUCE_NEW_VERSION,
                VirtualSpaceInteractionRules.resolveEntryBuildAction(true, 1, false, false, 0));
        assertEquals(EntryBuildAction.REPRODUCE_NEW_VERSION,
                VirtualSpaceInteractionRules.resolveEntryBuildAction(true, 2, true, true, 1));
        assertEquals(EntryBuildAction.REPRODUCE_NEW_VERSION,
                VirtualSpaceInteractionRules.resolveEntryBuildAction(true, 2, true, false, 1));

        // Same version preserves active zone & edits, or stays cleared if player cleared it
        assertEquals(EntryBuildAction.KEEP_EXISTING,
                VirtualSpaceInteractionRules.resolveEntryBuildAction(true, 2, true, true, 2));
        assertEquals(EntryBuildAction.KEEP_CLEARED,
                VirtualSpaceInteractionRules.resolveEntryBuildAction(true, 2, true, false, 2));
    }
}
