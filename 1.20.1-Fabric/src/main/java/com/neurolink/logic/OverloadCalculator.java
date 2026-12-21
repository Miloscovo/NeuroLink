package com.neurolink.logic;

import com.neurolink.config.NeuroLinkConfigManager;

/**
 * Pure calculation utilities for signal ratio, neural overload accumulation, and decay.
 */
public final class OverloadCalculator {
    public static final double BODY_SIGNAL_RADIUS = 64.0;
    public static final double OVERLOAD_WARNING_RATIO = 0.75;
    public static final double OVERLOAD_DISCONNECT_RATIO = 1.0;
    public static final double NATURAL_DECAY_PER_SECOND = 3.0;
    public static final double OUT_OF_RANGE_DISCONNECT_SECONDS = 3.0;
    public static final double MAX_OVERLOAD = 100.0;

    private OverloadCalculator() {
    }

    /**
     * Computes direct normalized distance ratio (distance / effectiveRadius) between body and target.
     */
    public static double computeDirectSignalRatio(double distance, double baseSignalRadius) {
        double effectiveRadius = Double.isFinite(baseSignalRadius) && baseSignalRadius > 0.0
                ? baseSignalRadius
                : BODY_SIGNAL_RADIUS;
        if (Double.isNaN(distance) || distance <= 0.0) {
            return 0.0;
        }
        return distance / effectiveRadius;
    }

    /**
     * Advances neural overload for one server tick (1/20 second).
     *
     * @param currentOverload current overload in [0, 100]
     * @param signalRatio     minimum normalized distance ratio from controlled mob to any reachable node
     * @param deltaSeconds    tick delta (0.05s)
     * @return updated overload clamped to [0, 100]
     */
    public static double stepOverload(double currentOverload, double signalRatio, double deltaSeconds) {
        return stepOverload(
                currentOverload,
                signalRatio,
                deltaSeconds,
                NeuroLinkConfigManager.getActive().overload().naturalDecayPerSecond()
        );
    }

    public static double stepOverload(
            double currentOverload,
            double signalRatio,
            double deltaSeconds,
            double naturalDecayPerSecond
    ) {
        double next = currentOverload;
        if (signalRatio > OVERLOAD_WARNING_RATIO) {
            double excess = signalRatio - OVERLOAD_WARNING_RATIO;
            // At 0.75 -> 0/s; at 1.00 -> +12.5/s; beyond 1.00 -> climbs sharply
            double gainPerSec = Math.min(45.0, excess * 50.0);
            next += gainPerSec * deltaSeconds;
        } else {
            double safeDecay = Double.isFinite(naturalDecayPerSecond) && naturalDecayPerSecond > 0.0
                    ? naturalDecayPerSecond
                    : NATURAL_DECAY_PER_SECOND;
            next -= safeDecay * deltaSeconds;
        }
        return clampOverload(next);
    }

    /**
     * Converts mob damage taken during projection into an instantaneous overload spike.
     */
    public static double applyDamageSpike(double currentOverload, float damageAmount) {
        return applyDamageSpike(
                currentOverload,
                damageAmount,
                NeuroLinkConfigManager.getActive().overload().damageOverloadMultiplier()
        );
    }

    public static double applyDamageSpike(double currentOverload, float damageAmount, double damageMultiplier) {
        if (damageAmount <= 0.0f) {
            return currentOverload;
        }
        double safeMult = Double.isFinite(damageMultiplier) && damageMultiplier >= 0.0 ? damageMultiplier : 4.0;
        return clampOverload(currentOverload + damageAmount * safeMult);
    }

    public static double clampOverload(double value) {
        if (Double.isNaN(value) || value < 0.0) {
            return 0.0;
        }
        return Math.min(MAX_OVERLOAD, value);
    }
}
