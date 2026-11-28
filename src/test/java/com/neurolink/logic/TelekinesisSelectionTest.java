package com.neurolink.logic;

import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TelekinesisSelectionTest {
    @Test
    void telekineticPullChipFitsTier1WithinBandwidth3() {
        assertEquals(1, NeuralChipType.TELEKINETIC_PULL.tier());
        assertEquals(1, NeuralChipType.TELEKINETIC_PULL.bandwidthCost());

        List<NeuralChipType> rack = Arrays.asList(
                NeuralChipType.GAZE_REDSTONE,
                NeuralChipType.VITAL_SCAN,
                null, null, null, null
        );
        assertTrue(NeuralInterfaceSpec.canInstallChip(1, 3, rack, 2, NeuralChipType.TELEKINETIC_PULL));
        assertFalse(NeuralInterfaceSpec.canInstallChip(1, 3, Arrays.asList(
                NeuralChipType.GAZE_REDSTONE,
                NeuralChipType.VITAL_SCAN,
                NeuralChipType.TELEKINETIC_PULL,
                null, null, null
        ), 3, NeuralChipType.TELEKINETIC_PULL));
    }

    @Test
    void perpendicularDistanceAndPullSpeedStayWithinConfiguredBounds() {
        Vec3d start = new Vec3d(0, 64, 0);
        Vec3d dir = new Vec3d(0, 0, 1);

        double centerDistSq = TelekinesisConstants.perpendicularDistanceSqToRay(start, dir, new Vec3d(0.05, 64, 10));
        double offsetDistSq = TelekinesisConstants.perpendicularDistanceSqToRay(start, dir, new Vec3d(0.35, 64, 6));
        assertTrue(centerDistSq < offsetDistSq);

        double nearSpeed = TelekinesisConstants.computePullSpeed(TelekinesisConstants.ARRIVAL_DISTANCE);
        double midSpeed = TelekinesisConstants.computePullSpeed(10.0);
        double farSpeed = TelekinesisConstants.computePullSpeed(TelekinesisConstants.MAX_PULL_RANGE + 5.0);

        assertEquals(TelekinesisConstants.MIN_PULL_SPEED, nearSpeed, 1e-6);
        assertTrue(midSpeed >= TelekinesisConstants.MIN_PULL_SPEED && midSpeed <= TelekinesisConstants.MAX_PULL_SPEED);
        assertEquals(TelekinesisConstants.MAX_PULL_SPEED, farSpeed, 1e-6);
    }
}
