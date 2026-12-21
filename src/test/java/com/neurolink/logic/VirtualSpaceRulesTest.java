package com.neurolink.logic;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.neurolink.logic.VirtualSpaceRules.DiveEntryCheck;
import com.neurolink.logic.VirtualSpaceRules.SpawnCoord;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class VirtualSpaceRulesTest {
    @Test
    void personalSlotsSeparateAt512BlocksAndCenterAtSurface() {
        BlockPos s0 = VirtualSpaceRules.computeSlotCenter(0);
        BlockPos s1 = VirtualSpaceRules.computeSlotCenter(1);
        BlockPos s3 = VirtualSpaceRules.computeSlotCenter(3);

        assertEquals(new BlockPos(0, VirtualSpaceRules.SURFACE_Y, 0), s0);
        assertEquals(new BlockPos(512, VirtualSpaceRules.SURFACE_Y, 0), s1);
        assertEquals(new BlockPos(1536, VirtualSpaceRules.SURFACE_Y, 0), s3);

        assertEquals(s0, VirtualSpaceRules.computeSlotCenter(-4));

        SpawnCoord spawn1 = VirtualSpaceRules.computeSpawnCoord(1);
        assertEquals(512.5, spawn1.x(), 1e-6);
        assertEquals(VirtualSpaceRules.SPAWN_Y, spawn1.y(), 1e-6);
        assertEquals(0.5, spawn1.z(), 1e-6);

        SpawnCoord local = VirtualSpaceRules.computeLocalAlignedAnchor(534.7, -18.2, -350.35, 412.80);
        assertEquals(VirtualSpaceRules.SPAWN_Y, local.y(), 1e-6);
        assertEquals(0.65, local.x() - Math.floor(local.x()), 1e-6);
        assertEquals(0.80, local.z() - Math.floor(local.z()), 1e-6);
        assertTrue(Math.abs(local.x() - 534.7) <= 0.500001);
        assertTrue(Math.abs(local.z() - (-18.2)) <= 0.500001);
    }

    @Test
    void personalBoundaryDetectionAndClampingIsolateSlots() {
        assertTrue(VirtualSpaceRules.isWithinPersonalBounds(512.5, 0.5, 1));
        assertTrue(VirtualSpaceRules.isWithinPersonalBounds(512.5 + 96.0, 0.5, 1));
        assertFalse(VirtualSpaceRules.isWithinPersonalBounds(512.5 + 96.1, 0.5, 1));
        assertFalse(VirtualSpaceRules.isWithinPersonalBounds(0.5, 0.5, 1));

        Vec3d clamped = VirtualSpaceRules.clampToPersonalBounds(800.0, 300.0, -250.0, 1);
        assertTrue(VirtualSpaceRules.isWithinPersonalBounds(clamped.x, clamped.z, 1));
        assertTrue(VirtualSpaceRules.isWithinVerticalBounds(clamped.y));
        assertEquals(VirtualSpaceRules.MAX_ALLOWED_Y, clamped.y, 1e-6);

        Vec3d lowClamped = VirtualSpaceRules.clampToPersonalBounds(512.5, 10.0, 0.5, 1);
        assertEquals(VirtualSpaceRules.SPAWN_Y, lowClamped.y, 1e-6);
    }

    @Test
    void diveEntryValidationEnforcesTierChipEnergyAndMutualExclusion() {
        assertEquals(DiveEntryCheck.MISSING_INTERFACE_OR_TIER,
                VirtualSpaceRules.evaluateDiveEntry(1, true, 1000, false, false, false, false));
        assertEquals(DiveEntryCheck.MISSING_CHIP,
                VirtualSpaceRules.evaluateDiveEntry(2, false, 2500, false, false, false, false));
        assertEquals(DiveEntryCheck.VALID,
                VirtualSpaceRules.evaluateDiveEntry(2, true, 2500, false, false, false, false));
        assertEquals(DiveEntryCheck.PROJECTING_MOB,
                VirtualSpaceRules.evaluateDiveEntry(2, true, 2500, true, false, false, false));
        assertEquals(DiveEntryCheck.ALREADY_DIVING,
                VirtualSpaceRules.evaluateDiveEntry(2, true, 2500, false, false, true, false));
        assertEquals(DiveEntryCheck.SPECTATOR,
                VirtualSpaceRules.evaluateDiveEntry(2, true, 2500, false, true, false, false));
        assertEquals(DiveEntryCheck.NO_ENERGY,
                VirtualSpaceRules.evaluateDiveEntry(2, true, 0, false, false, false, false));
        assertEquals(DiveEntryCheck.VALID,
                VirtualSpaceRules.evaluateDiveEntry(2, true, 0, false, false, false, true));

        // Verify both T2 chips fit cleanly inside T2 5-bandwidth budget
        assertEquals(2, NeuralChipType.NEURAL_DIVE.tier());
        assertEquals(2, NeuralChipType.NEURAL_DIVE.bandwidthCost());
        assertEquals(2, NeuralChipType.SPATIAL_IMPRINT.tier());
        assertEquals(2, NeuralChipType.SPATIAL_IMPRINT.bandwidthCost());
        assertTrue(NeuralInterfaceSpec.canInstallChip(
                2, 5, java.util.List.of(NeuralChipType.NEURAL_DIVE), 1, NeuralChipType.SPATIAL_IMPRINT
        ));
    }

    @Test
    void airborneStateBlocksEntryWithoutBlockingExitOrMaskingEquipmentErrors() {
        assertFalse(VirtualSpaceRules.isAirborne(true, false, false));
        assertTrue(VirtualSpaceRules.isAirborne(false, false, false));
        assertTrue(VirtualSpaceRules.isAirborne(true, true, false));
        assertTrue(VirtualSpaceRules.isAirborne(true, false, true));

        // Airborne blocks both survival and creative when equipped validly
        assertEquals(DiveEntryCheck.AIRBORNE,
                VirtualSpaceRules.evaluateDiveEntry(2, true, 2500, false, false, false, false, true));
        assertEquals(DiveEntryCheck.AIRBORNE,
                VirtualSpaceRules.evaluateDiveEntry(2, true, 0, false, false, false, true, true));

        // Missing equipment/chip errors take priority over airborne warning
        assertEquals(DiveEntryCheck.MISSING_CHIP,
                VirtualSpaceRules.evaluateDiveEntry(2, false, 2500, false, false, false, false, true));
        assertEquals(DiveEntryCheck.MISSING_INTERFACE_OR_TIER,
                VirtualSpaceRules.evaluateDiveEntry(1, true, 1000, false, false, false, false, true));

        // Exiting while flying in Neural Network Space still returns ALREADY_DIVING
        assertEquals(DiveEntryCheck.ALREADY_DIVING,
                VirtualSpaceRules.evaluateDiveEntry(2, true, 2500, false, false, true, false, true));
    }

    @Test
    void dimensionAndDimensionTypeJsonsUseValid1201SchemaKeys() throws Exception {
        JsonObject dimType = loadJson("/data/neurolink/dimension_type/neural_network_space.json");
        assertTrue(dimType.has("monster_spawn_light_level"), "Must use MC 1.20.1 key monster_spawn_light_level");
        assertFalse(dimType.has("monster_spawn_light_test"));
        assertTrue(dimType.has("monster_spawn_block_light_limit"));
        assertEquals(0, dimType.get("min_y").getAsInt());
        assertEquals(256, dimType.get("height").getAsInt());
        assertEquals(18000, dimType.get("fixed_time").getAsInt());
        assertEquals("neurolink:neural_network_space", dimType.get("effects").getAsString());

        JsonObject dim = loadJson("/data/neurolink/dimension/neural_network_space.json");
        assertEquals("neurolink:neural_network_space", dim.get("type").getAsString());
        JsonObject gen = dim.getAsJsonObject("generator");
        assertEquals("minecraft:flat", gen.get("type").getAsString());
        JsonObject settings = gen.getAsJsonObject("settings");
        assertEquals("minecraft:the_void", settings.get("biome").getAsString());
        JsonArray layers = settings.getAsJsonArray("layers");
        assertEquals(3, layers.size());
        assertEquals("neurolink:sculk_grid_block", layers.get(2).getAsJsonObject().get("block").getAsString());
    }

    @Test
    void baseLifecycleRelaxationRequiresVirtualSpaceAndVanillaCore() {
        assertTrue(VirtualSpaceRules.shouldRelaxBaseLifecycle(true, true, true, true));
        assertFalse(VirtualSpaceRules.shouldRelaxBaseLifecycle(false, true, true, true));
        assertFalse(VirtualSpaceRules.shouldRelaxBaseLifecycle(true, false, true, true));
        assertFalse(VirtualSpaceRules.shouldRelaxBaseLifecycle(true, true, false, true));
        assertFalse(VirtualSpaceRules.shouldRelaxBaseLifecycle(true, true, true, false));
    }

    private static JsonObject loadJson(String resourcePath) throws Exception {
        try (InputStream is = VirtualSpaceRulesTest.class.getResourceAsStream(resourcePath)) {
            assertNotNull(is, "Missing resource: " + resourcePath);
            return JsonParser.parseReader(new InputStreamReader(is, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
