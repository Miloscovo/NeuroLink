package com.neurolink.logic;

import com.neurolink.logic.SpatialImprintRules.PlacementFootprint;
import com.neurolink.logic.SpatialImprintRules.ScannerAction;
import com.neurolink.logic.SpatialImprintRules.ScannerCheck;
import com.neurolink.logic.SpatialImprintRules.SelectionBox;
import com.neurolink.logic.SpatialImprintRules.SelectionCheck;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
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

    @Test
    void airSecondCornerUsesDefaultReachClampsAlongRayAndRespectsBuildHeight() {
        BlockPos p1 = new BlockPos(0, 64, 0);
        Vec3d eye = new Vec3d(0.5, 65.5, 0.5);
        Vec3d forwardUp = new Vec3d(0.0, 0.5, 1.0);

        // Normal range within tier limits picks the 6-block endpoint along ray
        BlockPos resolved = SpatialImprintRules.resolveAirSecondCorner(
                2, true, p1, eye, forwardUp,
                SpatialImprintRules.DEFAULT_AIR_SELECTION_DISTANCE, -64, 319
        );
        assertNotNull(resolved);
        assertEquals(SelectionCheck.VALID, SpatialImprintRules.validateSelection(2, true, p1, resolved, "", ""));
        assertTrue(resolved.getZ() >= 5 && resolved.getY() >= 67);

        // Standing near edge limit (x = 13 from p1) looking further +X pulls inward along ray to keep <= 16 edge
        Vec3d edgeEye = new Vec3d(13.5, 65.5, 0.5);
        BlockPos clampedAlongRay = SpatialImprintRules.resolveAirSecondCorner(
                2, true, p1, edgeEye, new Vec3d(1.0, 0.0, 0.0),
                SpatialImprintRules.DEFAULT_AIR_SELECTION_DISTANCE, -64, 319
        );
        assertNotNull(clampedAlongRay);
        assertEquals(SelectionCheck.VALID, SpatialImprintRules.validateSelection(2, true, p1, clampedAlongRay, "", ""));
        assertEquals(15, clampedAlongRay.getX());

        // Far beyond tier edge limit (> 16 away even at eye) returns raw air endpoint so red warning renders
        Vec3d outOfRangeEye = new Vec3d(25.5, 65.5, 0.5);
        BlockPos tooFar = SpatialImprintRules.resolveAirSecondCorner(
                2, true, p1, outOfRangeEye, new Vec3d(1.0, 0.0, 0.0),
                SpatialImprintRules.DEFAULT_AIR_SELECTION_DISTANCE, -64, 319
        );
        assertEquals(SelectionCheck.EDGE_TOO_LONG, SpatialImprintRules.validateSelection(2, true, p1, tooFar, "", ""));

        // Clamps within world build height limits
        BlockPos topClamped = SpatialImprintRules.resolveAirSecondCorner(
                3, true, new BlockPos(0, 315, 0), new Vec3d(0.5, 318.5, 0.5),
                new Vec3d(0.0, 1.0, 0.0), 6.0, -64, 319
        );
        assertEquals(319, topClamped.getY());
    }

    @Test
    void freeAirDistanceScrollingPreservesOverlimitExtentAndInheritsDistance() {
        // Discrete 1-block scroll steps stay clamped within [1, 24]
        assertEquals(7.0, SpatialImprintRules.adjustAirSelectionDistance(6.0, 1), 1e-6);
        assertEquals(1.0, SpatialImprintRules.adjustAirSelectionDistance(2.0, -5), 1e-6);
        assertEquals(24.0, SpatialImprintRules.adjustAirSelectionDistance(20.0, 10), 1e-6);
        assertEquals(7.0, SpatialImprintRules.adjustAirSelectionDistance(Double.NaN, 1), 1e-6);

        // Free air projection does not jump inward when pushed beyond T2 edge limit (16);
        // instead validation reports EDGE_TOO_LONG so HUD/wireframe can show red feedback
        BlockPos p1 = new BlockPos(0, 64, 0);
        Vec3d eye = new Vec3d(0.5, 65.5, 0.5);
        BlockPos freeFar = SpatialImprintRules.resolveFreeAirSecondCorner(
                eye, new Vec3d(1.0, 0.0, 0.0), 20.0, -64, 319
        );
        assertEquals(new BlockPos(20, 65, 0), freeFar);
        assertEquals(SelectionCheck.EDGE_TOO_LONG, SpatialImprintRules.validateSelection(2, true, p1, freeFar, "", ""));
        assertEquals(SelectionCheck.VALID, SpatialImprintRules.validateSelection(3, true, p1, freeFar, "", ""));

        // Respects min/max free distance clamps and world build ceiling
        BlockPos clampedMin = SpatialImprintRules.resolveFreeAirSecondCorner(
                eye, new Vec3d(0.0, 0.0, 1.0), 0.1, -64, 319
        );
        assertEquals(new BlockPos(0, 65, 1), clampedMin);
        BlockPos clampedSky = SpatialImprintRules.resolveFreeAirSecondCorner(
                new Vec3d(0.5, 317.5, 0.5), new Vec3d(0.0, 1.0, 0.0), 12.0, -64, 319
        );
        assertEquals(319, clampedSky.getY());

        // Distance inheritance on P2 unlock recovers rounded distance clamped to [1, 24]
        assertEquals(14.0, SpatialImprintRules.inheritAirSelectionDistance(eye, new BlockPos(14, 65, 0)), 1e-6);
        assertEquals(24.0, SpatialImprintRules.inheritAirSelectionDistance(eye, new BlockPos(30, 65, 0)), 1e-6);
        assertEquals(1.0, SpatialImprintRules.inheritAirSelectionDistance(eye, new BlockPos(0, 65, 0)), 1e-6);
        assertEquals(5.0, SpatialImprintRules.computeSelectionDistanceMeters(eye, new BlockPos(3, 65, 4)), 1e-6);
    }

    @Test
    void scannerContextAndClickActionFollowHandheldSelectionWorkflow() {
        // Context prerequisites enforce main-hand scanner, availability, tier >= 2, and Spatial Imprint chip
        assertEquals(ScannerCheck.NOT_HOLDING_SCANNER,
                SpatialImprintRules.evaluateScannerContext(false, false, false, false, 2, true));
        assertEquals(ScannerCheck.UNAVAILABLE,
                SpatialImprintRules.evaluateScannerContext(true, true, false, false, 2, true));
        assertEquals(ScannerCheck.UNAVAILABLE,
                SpatialImprintRules.evaluateScannerContext(true, false, true, false, 2, true));
        assertEquals(ScannerCheck.UNAVAILABLE,
                SpatialImprintRules.evaluateScannerContext(true, false, false, true, 3, true));
        assertEquals(ScannerCheck.MISSING_INTERFACE_OR_TIER,
                SpatialImprintRules.evaluateScannerContext(true, false, false, false, 1, true));
        assertEquals(ScannerCheck.MISSING_CHIP,
                SpatialImprintRules.evaluateScannerContext(true, false, false, false, 2, false));
        assertEquals(ScannerCheck.READY,
                SpatialImprintRules.evaluateScannerContext(true, false, false, false, 2, true));

        // Left-click sets P1 on hit block (even if P2 already set), otherwise warns to aim at block
        assertEquals(ScannerAction.SET_P1, SpatialImprintRules.resolveScannerClick(false, false, false, false, true));
        assertEquals(ScannerAction.SET_P1, SpatialImprintRules.resolveScannerClick(false, false, true, true, true));
        assertEquals(ScannerAction.NEED_P1_TARGET, SpatialImprintRules.resolveScannerClick(false, false, false, false, false));

        // Right-click sets or moves P2 once P1 is defined; Shift+Right-click confirms imprint when P1+P2 exist
        assertEquals(ScannerAction.NEED_P1_FOR_RIGHT_CLICK, SpatialImprintRules.resolveScannerClick(true, false, false, false, true));
        assertEquals(ScannerAction.SET_P2, SpatialImprintRules.resolveScannerClick(true, false, true, false, false));
        assertEquals(ScannerAction.SET_P2, SpatialImprintRules.resolveScannerClick(true, false, true, true, true));
        assertEquals(ScannerAction.NEED_P2_BEFORE_IMPRINT, SpatialImprintRules.resolveScannerClick(true, true, true, false, false));
        assertEquals(ScannerAction.CONFIRM_IMPRINT, SpatialImprintRules.resolveScannerClick(true, true, true, true, true));
        assertEquals(ScannerAction.CONFIRM_IMPRINT, SpatialImprintRules.resolveScannerClick(true, true, true, true, false));

        // Shift+Left-click provides 2-stage undo (unlock P2 -> cancel selection -> silent pass)
        assertEquals(ScannerAction.UNLOCK_P2, SpatialImprintRules.resolveScannerClick(false, true, true, true, true));
        assertEquals(ScannerAction.CANCEL_SELECTION, SpatialImprintRules.resolveScannerClick(false, true, true, false, false));
        assertEquals(ScannerAction.PASS, SpatialImprintRules.resolveScannerClick(false, true, false, false, false));
    }

    @Test
    void clampedForwardPlacementFollowsPlayerAnchorAndKeepsBorderInsideSlotBounds() {
        BlockPos slot0 = new BlockPos(0, VirtualSpaceRules.SURFACE_Y, 0);
        BlockPos playerAway = new BlockPos(25, 80, -30);

        // Follows player's horizontal position while pinning originY to SURFACE_Y + 1 (64)
        PlacementFootprint fpSouth = SpatialImprintRules.computeClampedForwardPlacement(
                slot0, playerAway, 6, 4, 6, 0, 96
        );
        PlacementFootprint expectedSouth = SpatialImprintRules.computeDirectionalForwardPlacement(
                new BlockPos(25, VirtualSpaceRules.SURFACE_Y, -30), 6, 4, 6, 0
        );
        assertEquals(expectedSouth, fpSouth);
        assertEquals(VirtualSpaceRules.SPAWN_Y, fpSouth.originY());

        // Consistent across West (1), North (2), East (3)
        for (int rot = 1; rot <= 3; rot++) {
            PlacementFootprint fpRot = SpatialImprintRules.computeClampedForwardPlacement(
                    slot0, playerAway, 5, 3, 9, rot, 96
            );
            PlacementFootprint expectedRot = SpatialImprintRules.computeDirectionalForwardPlacement(
                    new BlockPos(25, VirtualSpaceRules.SURFACE_Y, -30), 5, 3, 9, rot
            );
            assertEquals(expectedRot, fpRot);
        }

        // Clamps build + 1-block border ring inside slot1 ± 96 when near boundary
        BlockPos slot1 = new BlockPos(512, VirtualSpaceRules.SURFACE_Y, 0);
        PlacementFootprint nearEast = SpatialImprintRules.computeClampedForwardPlacement(
                slot1, new BlockPos(512 + 95, VirtualSpaceRules.SPAWN_Y, 92), 10, 5, 10, 3, 96
        );
        assertEquals(512 + 96, nearEast.borderMaxX());
        assertEquals(96, nearEast.borderMaxZ());
        assertEquals(nearEast.originX() - 1, nearEast.borderMinX());
        assertEquals(nearEast.originX() + nearEast.width(), nearEast.borderMaxX());
        assertEquals(VirtualSpaceRules.SPAWN_Y, nearEast.originY());

        PlacementFootprint nearNorthWest = SpatialImprintRules.computeClampedForwardPlacement(
                slot1, new BlockPos(512 - 96, 120, -96), 8, 4, 8, 2, 96
        );
        assertEquals(512 - 96, nearNorthWest.borderMinX());
        assertEquals(-96, nearNorthWest.borderMinZ());
        assertEquals(VirtualSpaceRules.SPAWN_Y, nearNorthWest.originY());
    }
}
