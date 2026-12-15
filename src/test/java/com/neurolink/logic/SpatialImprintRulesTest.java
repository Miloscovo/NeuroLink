package com.neurolink.logic;

import com.neurolink.logic.SpatialImprintRules.PlacementFootprint;
import com.neurolink.logic.SpatialImprintRules.SelectionBox;
import com.neurolink.logic.SpatialImprintRules.SelectionCheck;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class SpatialImprintRulesTest {
    @Test
    void selectionValidationRespectsTierEdgeVolumeAndDimensionBounds() {
        assertEquals(SelectionCheck.MISSING_INTERFACE_OR_TIER, SpatialImprintRules.validateSelection(
                1, true, new BlockPos(0, 64, 0), new BlockPos(2, 66, 2),
                "minecraft:overworld", "minecraft:overworld"
        ));
        assertEquals(SelectionCheck.MISSING_CHIP, SpatialImprintRules.validateSelection(
                2, false, new BlockPos(0, 64, 0), new BlockPos(2, 66, 2),
                "minecraft:overworld", "minecraft:overworld"
        ));

        // Exact 16x16x16 = 4096 passes T2
        assertEquals(SelectionCheck.VALID, SpatialImprintRules.validateSelection(
                2, true, new BlockPos(0, 64, 0), new BlockPos(15, 79, 15),
                "minecraft:overworld", "minecraft:overworld"
        ));

        // 17-block edge fails T2 but passes T3
        assertEquals(SelectionCheck.EDGE_TOO_LONG, SpatialImprintRules.validateSelection(
                2, true, new BlockPos(0, 64, 0), new BlockPos(16, 66, 2),
                "minecraft:overworld", "minecraft:overworld"
        ));
        assertEquals(SelectionCheck.VALID, SpatialImprintRules.validateSelection(
                3, true, new BlockPos(0, 64, 0), new BlockPos(16, 66, 2),
                "minecraft:overworld", "minecraft:overworld"
        ));

        // 24x24x24 = 13824 passes T3; 25-block edge fails T3
        assertEquals(SelectionCheck.VALID, SpatialImprintRules.validateSelection(
                3, true, new BlockPos(0, 0, 0), new BlockPos(23, 23, 23),
                "minecraft:overworld", "minecraft:overworld"
        ));
        assertEquals(SelectionCheck.EDGE_TOO_LONG, SpatialImprintRules.validateSelection(
                3, true, new BlockPos(0, 0, 0), new BlockPos(24, 2, 2),
                "minecraft:overworld", "minecraft:overworld"
        ));

        assertEquals(SelectionCheck.CROSS_DIMENSION, SpatialImprintRules.validateSelection(
                3, true, new BlockPos(0, 64, 0), new BlockPos(4, 68, 4),
                "minecraft:overworld", "minecraft:the_nether"
        ));
    }

    @Test
    void imprintEnergyCostAndExclusionsMatchSpecification() {
        assertEquals(0, SpatialImprintRules.computeImprintEnergyCost(0));
        assertEquals(55, SpatialImprintRules.computeImprintEnergyCost(1));
        assertEquals(55, SpatialImprintRules.computeImprintEnergyCost(64));
        assertEquals(60, SpatialImprintRules.computeImprintEnergyCost(65));
        assertEquals(50 + 64 * 5, SpatialImprintRules.computeImprintEnergyCost(4096));

        assertTrue(SpatialImprintRules.isExcludedBlockId(new Identifier("minecraft:bedrock")));
        assertTrue(SpatialImprintRules.isExcludedBlockId(new Identifier("minecraft:end_portal")));
        assertFalse(SpatialImprintRules.isExcludedBlockId(new Identifier("minecraft:oak_planks")));
        assertFalse(SpatialImprintRules.isExcludedBlockId(new Identifier("minecraft:chest")));
    }

    @Test
    void paletteRleEncodingRoundTripsLosslesslyAcrossSparseDenseAndLargePalettes() {
        int[] single = new int[4096];
        byte[] singleEnc = SpatialImprintRules.encodePaletteIndices(single);
        assertTrue(singleEnc.length <= 8, "Contiguous air run should compress tightly");
        assertArrayEquals(single, SpatialImprintRules.decodePaletteIndices(singleEnc, single.length));

        // Checkerboard with >300 distinct palette IDs (multi-byte VarInt values)
        Random rng = new Random(42L);
        int[] varied = new int[2744];
        for (int i = 0; i < varied.length; i++) {
            varied[i] = (i % 7 == 0) ? 0 : rng.nextInt(420);
        }
        byte[] variedEnc = SpatialImprintRules.encodePaletteIndices(varied);
        assertArrayEquals(varied, SpatialImprintRules.decodePaletteIndices(variedEnc, varied.length));

        // Corrupt/empty payload degrades cleanly to array of expected length
        int[] safe = SpatialImprintRules.decodePaletteIndices(new byte[]{(byte) 0xFF}, 10);
        assertEquals(10, safe.length);
    }

    @Test
    void centeredPlacementAndBorderPerimeterAlignAboveSurface() {
        BlockPos center = VirtualSpaceRules.computeSlotCenter(2); // (1024, 63, 0)
        SelectionBox box = SelectionBox.fromCorners(new BlockPos(10, 80, -4), new BlockPos(19, 85, 3));
        assertEquals(10, box.width());
        assertEquals(6, box.height());
        assertEquals(8, box.depth());

        PlacementFootprint fp = SpatialImprintRules.computeCenteredPlacement(
                center, box.width(), box.height(), box.depth()
        );
        assertEquals(1024 - 5, fp.originX());
        assertEquals(VirtualSpaceRules.SPAWN_Y, fp.originY());
        assertEquals(-4, fp.originZ());
        assertEquals(fp.originX() - 1, fp.borderMinX());
        assertEquals(fp.originX() + box.width(), fp.borderMaxX());
        assertEquals(fp.originZ() - 1, fp.borderMinZ());
        assertEquals(fp.originZ() + box.depth(), fp.borderMaxZ());
    }

    @Test
    void forwardPlacementPositionsBuildsAheadOfPlayerAndInsidePersonalRadius() {
        BlockPos center = VirtualSpaceRules.computeSlotCenter(1); // (512, 63, 0)
        PlacementFootprint small = SpatialImprintRules.computeForwardPlacement(center, 3, 4, 3);
        assertEquals(512 - 1, small.originX());
        assertEquals(VirtualSpaceRules.SPAWN_Y, small.originY());
        assertTrue(small.originZ() >= 6, "Small build should start cleanly in front of player spawn");
        assertTrue(small.borderMinZ() > 0, "Border should remain completely ahead of player z=0.5");

        PlacementFootprint maxT3 = SpatialImprintRules.computeForwardPlacement(center, 24, 24, 24);
        assertEquals(512 - 12, maxT3.originX());
        assertEquals(10, maxT3.originZ());
        assertTrue(VirtualSpaceRules.isWithinPersonalBounds(maxT3.borderMinX(), maxT3.borderMinZ(), 1));
        assertTrue(VirtualSpaceRules.isWithinPersonalBounds(maxT3.borderMaxX(), maxT3.borderMaxZ(), 1));
    }

    @Test
    void directionalPlacementAndRotationStepsMatchCardinalFacingAndSubBlockAlignment() {
        assertEquals(0, SpatialImprintRules.rotationStepsFromYaw(0.0f));
        assertEquals(1, SpatialImprintRules.rotationStepsFromYaw(90.0f));
        assertEquals(2, SpatialImprintRules.rotationStepsFromYaw(180.0f));
        assertEquals(2, SpatialImprintRules.rotationStepsFromYaw(-180.0f));
        assertEquals(3, SpatialImprintRules.rotationStepsFromYaw(-90.0f));
        assertEquals(3, SpatialImprintRules.rotationStepsFromYaw(270.0f));

        // Rotating asymmetric 4x8 footprint by 90° clockwise swaps W/D and moves front to West (-X)
        BlockPos center = VirtualSpaceRules.computeSlotCenter(1); // (512, 63, 0)
        PlacementFootprint west = SpatialImprintRules.computeDirectionalForwardPlacement(center, 4, 5, 8, 1);
        assertEquals(8, west.width());
        assertEquals(4, west.depth());
        int expectedGap = SpatialImprintRules.computeForwardViewDistance(4, 8);
        int westFrontEdgeX = west.originX() + west.width() - 1;
        assertEquals(512 - expectedGap, westFrontEdgeX);
        assertTrue(VirtualSpaceRules.isWithinPersonalBounds(west.borderMinX(), west.borderMinZ(), 1));

        // 4 rotations return local (dx, dz) to origin
        int dx = 1;
        int dz = 6;
        int[] r1 = SpatialImprintRules.rotateLocalXZ(dx, dz, 4, 8, 1);
        int[] r2 = SpatialImprintRules.rotateLocalXZ(r1[0], r1[1], 8, 4, 1);
        assertArrayEquals(SpatialImprintRules.rotateLocalXZ(dx, dz, 4, 8, 2), r2);

        // Sub-block alignment preserves fractional X/Z within target slot
        var aligned = VirtualSpaceRules.computeAlignedSpawnCoord(1, 123.75, -44.25);
        assertEquals(512.75, aligned.x(), 1e-6);
        assertEquals(VirtualSpaceRules.SPAWN_Y, aligned.y(), 1e-6);
        assertEquals(0.75, aligned.z(), 1e-6);
    }
}
