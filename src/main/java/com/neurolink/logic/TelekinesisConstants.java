package com.neurolink.logic;

import com.neurolink.config.NeuroLinkConfigManager;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Centralized tuning constants and pure targeting/motion math for the Telekinetic Pull Chip.
 */
public final class TelekinesisConstants {
    public static final double MAX_PULL_RANGE = 20.0;
    public static final double SERVER_RANGE_TOLERANCE = 2.0;
    public static final double MAX_SERVER_PULL_RANGE = MAX_PULL_RANGE + SERVER_RANGE_TOLERANCE;
    public static final int ENERGY_COST = NeuralEnergyRules.TELEKINESIS_PULL_COST;
    public static final int COOLDOWN_TICKS = 6;
    public static final int MAX_PULL_TICKS = 30;
    public static final double ARRIVAL_DISTANCE = 1.2;
    public static final double RAY_EXPAND_MARGIN = 0.45;
    public static final double MIN_PULL_SPEED = 0.85;
    public static final double MAX_PULL_SPEED = 1.15;
    public static final double OBSTACLE_LIFT_VELOCITY = 0.28;
    public static final double ARRIVAL_VELOCITY_DAMPING = 0.2;
    public static final int OUTLINE_COLOR = 0x38D6C6;

    private TelekinesisConstants() {
    }

    public static double getMaxPullRange() {
        return NeuroLinkConfigManager.getActive().abilities().remotePullMaxRange();
    }

    public static double getMaxServerPullRange() {
        return getMaxPullRange() + SERVER_RANGE_TOLERANCE;
    }

    public static int getEnergyCost() {
        return NeuralEnergyRules.getRemotePullCost();
    }

    /**
     * Computes squared perpendicular distance from a point to the forward ray starting at {@code rayStart}.
     */
    public static double perpendicularDistanceSqToRay(Vec3d rayStart, Vec3d rayUnitDir, Vec3d point) {
        Vec3d offset = point.subtract(rayStart);
        double along = Math.max(0.0, offset.dotProduct(rayUnitDir));
        Vec3d closest = rayStart.add(rayUnitDir.multiply(along));
        return point.squaredDistanceTo(closest);
    }

    /**
     * Scales pull speed smoothly within [MIN_PULL_SPEED, MAX_PULL_SPEED] based on remaining distance.
     */
    public static double computePullSpeed(double distance) {
        double maxRange = getMaxPullRange();
        double denom = Math.max(0.1, maxRange - ARRIVAL_DISTANCE);
        double t = MathHelper.clamp((distance - ARRIVAL_DISTANCE) / denom, 0.0, 1.0);
        return MathHelper.lerp(t, MIN_PULL_SPEED, MAX_PULL_SPEED);
    }
}
