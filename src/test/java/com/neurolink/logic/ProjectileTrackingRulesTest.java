package com.neurolink.logic;

import com.neurolink.config.NeuroLinkConfig;
import com.neurolink.config.NeuroLinkConfigManager;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ProjectileTrackingRulesTest {
    @Test
    void chipSpecIsTier3With3BandwidthAnd20Cost() {
        assertEquals(3, NeuralChipType.PROJECTILE_TRACKING.tier());
        assertEquals(3, NeuralChipType.PROJECTILE_TRACKING.bandwidthCost());
        assertEquals("chip_projectile_tracking", NeuralChipType.PROJECTILE_TRACKING.id());
        assertEquals(20, NeuralEnergyRules.PROJECTILE_TRACKING_COST);
        assertEquals(45.0, ProjectileTrackingRules.LOCK_CONE_HALF_ANGLE_DEG, 1e-6);
    }

    @Test
    void coneScoringSupports45DegHalfAngleAndRejectsBeyond45DegOrRange() {
        Vec3d eye = new Vec3d(0, 64, 0);
        Vec3d look = new Vec3d(0, 0, 1);

        double centerScore = ProjectileTrackingRules.scoreLockCandidate(eye, look, new Vec3d(0.2, 64, 24));
        double wideConeScore = ProjectileTrackingRules.scoreLockCandidate(eye, look, new Vec3d(18.0, 64, 20)); // ~42.0 deg
        double outOfConeScore = ProjectileTrackingRules.scoreLockCandidate(eye, look, new Vec3d(25.0, 64, 20)); // ~51.3 deg
        double outOfRangeScore = ProjectileTrackingRules.scoreLockCandidate(eye, look, new Vec3d(0, 64, 52));
        double behindScore = ProjectileTrackingRules.scoreLockCandidate(eye, look, new Vec3d(0, 64, -8));

        assertTrue(Double.isFinite(centerScore));
        assertTrue(Double.isFinite(wideConeScore));
        assertTrue(centerScore < wideConeScore);
        assertTrue(Double.isInfinite(outOfConeScore));
        assertTrue(Double.isInfinite(outOfRangeScore));
        assertTrue(Double.isInfinite(behindScore));
    }

    @Test
    void selectNextCycledTargetIdCyclesThroughSortedCandidatesCleanly() {
        List<Integer> ordered = List.of(10, 20, 30);

        assertEquals(20, ProjectileTrackingRules.selectNextCycledTargetId(ordered, 10, false));
        assertEquals(30, ProjectileTrackingRules.selectNextCycledTargetId(ordered, 20, true));
        assertEquals(10, ProjectileTrackingRules.selectNextCycledTargetId(ordered, 30, true));
        assertEquals(10, ProjectileTrackingRules.selectNextCycledTargetId(ordered, 999, true));
        assertEquals(42, ProjectileTrackingRules.selectNextCycledTargetId(List.of(), 42, true));
        assertEquals(-1, ProjectileTrackingRules.selectNextCycledTargetId(List.of(), 42, false));
    }

    @Test
    void steerVelocityCurvesSmoothlyWithinTurnLimitAndMaintainsSpeed() {
        Vec3d vel = new Vec3d(0, 0, 2.0);
        Vec3d projPos = new Vec3d(0, 64, 0);
        Vec3d targetPos = new Vec3d(12, 64, 12); // 45 deg off-axis

        Vec3d steered = ProjectileTrackingRules.steerVelocity(vel, projPos, targetPos, Vec3d.ZERO, 2.0);
        assertEquals(2.0, steered.length(), 1e-4);

        double cosTurn = steered.normalize().dotProduct(vel.normalize());
        double turnRadians = Math.acos(Math.max(-1.0, Math.min(1.0, cosTurn)));
        assertEquals(ProjectileTrackingRules.MAX_TURN_RADIANS_PER_TICK, turnRadians, 1e-4);
        assertTrue(steered.x > 0.0);
        assertTrue(steered.z > 0.0);
    }

    @Test
    void steerVelocityConvergesAndInterceptsMovingTarget() {
        Vec3d pos = new Vec3d(0, 64, 0);
        Vec3d vel = new Vec3d(0, 0, 2.2);
        Vec3d targetPos = new Vec3d(8, 66, 18);
        Vec3d targetVel = new Vec3d(0.25, 0.0, 0.0);

        double minDist = pos.distanceTo(targetPos);
        for (int tick = 0; tick < 20; tick++) {
            vel = ProjectileTrackingRules.steerVelocity(vel, pos, targetPos, targetVel, 2.2);
            pos = pos.add(vel);
            targetPos = targetPos.add(targetVel);
            minDist = Math.min(minDist, pos.distanceTo(targetPos));
        }

        assertTrue(minDist < 1.15, "Guided projectile should intercept moving target, got minDist=" + minDist);
    }

    @Test
    void targetFilterExcludesTeammatesNoPvpPlayersAndInvulnerables() {
        assertTrue(ProjectileTrackingRules.isTargetAllowedByPvpAndTeam(false, false, true, false, false, false, false, false, false));
        assertTrue(ProjectileTrackingRules.isTargetAllowedByPvpAndTeam(false, false, true, false, false, false, true, true, false));

        assertFalse(ProjectileTrackingRules.isTargetAllowedByPvpAndTeam(false, false, true, false, false, true, false, true, false));
        assertFalse(ProjectileTrackingRules.isTargetAllowedByPvpAndTeam(false, false, true, false, false, false, true, false, false));
        assertFalse(ProjectileTrackingRules.isTargetAllowedByPvpAndTeam(false, false, true, false, false, false, true, true, true));
        assertFalse(ProjectileTrackingRules.isTargetAllowedByPvpAndTeam(false, false, true, false, true, false, false, true, false));
        assertFalse(ProjectileTrackingRules.isTargetAllowedByPvpAndTeam(false, false, true, true, false, false, false, true, false));
        assertFalse(ProjectileTrackingRules.isTargetAllowedByPvpAndTeam(true, false, true, false, false, false, true, true, false));
        assertFalse(ProjectileTrackingRules.isTargetAllowedByPvpAndTeam(false, true, true, false, false, false, false, true, false));
        assertFalse(ProjectileTrackingRules.isTargetAllowedByPvpAndTeam(false, false, false, false, false, false, false, true, false));
        assertFalse(ProjectileTrackingRules.isTargetAllowedByPvpAndTeam(false, false, true, false, false, false, false, true, false, true));
    }

    @Test
    void customConfigRangesScaleTrackingDistanceConeAndFlightCeiling() {
        try {
            NeuroLinkConfig custom = new NeuroLinkConfig(
                    NeuroLinkConfig.InterfacesConfig.DEFAULTS,
                    NeuroLinkConfig.EnergyConfig.DEFAULTS,
                    NeuroLinkConfig.OverloadConfig.DEFAULTS,
                    new NeuroLinkConfig.AbilitiesConfig(20.0, 16.0, 22.0, 28.0, 24.0, 6, 80.0, 15.0),
                    NeuroLinkConfig.ClientConfig.DEFAULTS
            );
            NeuroLinkConfigManager.setActiveForTesting(custom);
            assertEquals(80.0, ProjectileTrackingRules.getMaxLockRange(), 1e-6);
            assertEquals(96.0, ProjectileTrackingRules.getMaxFlightTrackRange(), 1e-6);

            Vec3d eye = new Vec3d(0, 64, 0);
            Vec3d look = new Vec3d(0, 0, 1);
            // 70 blocks straight ahead is now valid when maxRange = 80
            assertTrue(Double.isFinite(ProjectileTrackingRules.scoreLockCandidate(eye, look, new Vec3d(0, 64, 70))));
            // 20 deg off-axis (~atan(0.36)) is rejected when half-angle = 15 deg
            assertTrue(Double.isInfinite(ProjectileTrackingRules.scoreLockCandidate(eye, look, new Vec3d(10, 64, 25))));
        } finally {
            NeuroLinkConfigManager.setActiveForTesting(null);
        }
    }
}
