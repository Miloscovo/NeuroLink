package com.neurolink.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VirtualSpaceExitSyncRulesTest {
    @Test
    void interpolationAndShortestArcAngleLerpSmoothly() {
        assertEquals(0.0f, VirtualSpaceExitSyncRules.computeInterpolationAlpha(-5L, 100L), 1e-6f);
        assertEquals(0.5f, VirtualSpaceExitSyncRules.computeInterpolationAlpha(50L, 100L), 1e-6f);
        assertEquals(1.0f, VirtualSpaceExitSyncRules.computeInterpolationAlpha(140L, 100L), 1e-6f);

        assertEquals(15.0, VirtualSpaceExitSyncRules.lerpCoord(10.0, 20.0, 0.5f), 1e-6);

        // Shortest-arc wrap across +-180 should turn +20 deg via 180, not -340 deg through 0
        float midWrap = VirtualSpaceExitSyncRules.lerpAngleDegrees(170.0f, -170.0f, 0.5f);
        assertEquals(180.0f, midWrap, 1e-4f);

        float reverseWrap = VirtualSpaceExitSyncRules.lerpAngleDegrees(-175.0f, 175.0f, 0.5f);
        assertEquals(-180.0f, reverseWrap, 1e-4f);
    }

    @Test
    void proxyElevationScaleAndMetadataRoundtripCleanly() {
        assertEquals(0.04f, VirtualSpaceExitSyncRules.computeSafeScaleY(0.0f), 1e-6f);
        assertEquals(0.75f, VirtualSpaceExitSyncRules.computeSafeScaleY(0.75f), 1e-6f);
        assertEquals(1.0f, VirtualSpaceExitSyncRules.computeSafeScaleY(1.4f), 1e-6f);

        // Valley entity below anchor (relY < 0) stays flush with floor (0), elevated entity rises with heightScale
        assertEquals(0.0, VirtualSpaceExitSyncRules.computeProxyLiftRelY(-3.5, 0.6f), 1e-6);
        assertEquals(2.4, VirtualSpaceExitSyncRules.computeProxyLiftRelY(4.0, 0.6f), 1e-6);

        int packedSheep = VirtualSpaceExitSyncRules.packSheepMeta(11, true);
        assertEquals(11, VirtualSpaceExitSyncRules.unpackSheepWoolId(packedSheep));
        assertTrue(VirtualSpaceExitSyncRules.unpackSheepSheared(packedSheep));

        int packedUnsheared = VirtualSpaceExitSyncRules.packSheepMeta(0, false);
        assertEquals(0, VirtualSpaceExitSyncRules.unpackSheepWoolId(packedUnsheared));
        assertFalse(VirtualSpaceExitSyncRules.unpackSheepSheared(packedUnsheared));

        int packedVillager = VirtualSpaceExitSyncRules.packVillagerMeta(3, 9, 4);
        assertEquals(3, VirtualSpaceExitSyncRules.unpackVillagerTypeId(packedVillager));
        assertEquals(9, VirtualSpaceExitSyncRules.unpackVillagerProfId(packedVillager));
        assertEquals(4, VirtualSpaceExitSyncRules.unpackVillagerLevel(packedVillager));
    }

    @Test
    void entitySelectionSortsNearestFirstAndRespectsSyncRadius() {
        double[] distSq = {100.0, 4.0, 400.0, 1.0, 25.0};
        int[] selected = VirtualSpaceExitSyncRules.selectNearestIndices(distSq, 3);
        assertArrayEquals(new int[]{3, 1, 4}, selected);

        assertTrue(VirtualSpaceExitSyncRules.isWithinSyncRadius(30.0, 30.0));
        assertFalse(VirtualSpaceExitSyncRules.isWithinSyncRadius(40.0, 35.0));
    }
}
