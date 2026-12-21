package com.neurolink.logic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Pure, client-safe tactical danger detection, angular mapping, clustering, and sound-cue
 * gating logic for the T1 Danger Warning Chip.
 */
public final class DangerWarningRules {
    public static final double HOSTILE_SCAN_RADIUS = 16.0;
    public static final double WARNING_SIDE_REAR_MAX_DIST = 14.0;
    public static final double WARNING_MIN_ANGLE_DEG = 45.0;
    public static final double MELEE_CRITICAL_DIST = 5.0;
    public static final double CREEPER_CRITICAL_DIST = 6.0;
    public static final double CREEPER_PRIMED_CRITICAL_DIST = 10.0;
    public static final double WALL_OCCLUSION_IGNORE_DIST = 6.0;
    public static final double RANGED_AIM_MAX_ANGLE_DEG = 35.0;

    public static final double PROJECTILE_SCAN_RADIUS = 18.0;
    public static final double PROJECTILE_HIT_CORRIDOR_RADIUS = 2.2;
    public static final double PROJECTILE_MIN_SPEED_SQ = 0.01;

    public static final int HAZARD_LOOKAHEAD_MIN_BLOCKS = 1;
    public static final int HAZARD_LOOKAHEAD_MAX_BLOCKS = 2;
    public static final int CLIFF_DROP_MIN_DEPTH = 4;
    public static final double MOVING_VELOCITY_THRESHOLD_SQ = 0.0004;

    public static final double CLUSTER_MERGE_ANGLE_DEG = 30.0;
    public static final int MAX_THREAT_ARCS = 4;
    public static final double BOTTOM_PILL_SKIP_MIN_ABS_ANGLE_DEG = 155.0;
    public static final long SOUND_COOLDOWN_MS = 1500L;

    public enum ThreatLevel {
        WARNING(1),
        CRITICAL(2);

        private final int severity;

        ThreatLevel(int severity) {
            this.severity = severity;
        }

        public int severity() {
            return severity;
        }
    }

    public enum ThreatKind {
        HOSTILE,
        PROJECTILE
    }

    public enum EnvironmentalHazard {
        NONE(null),
        CLIFF(ThreatLevel.WARNING),
        LAVA(ThreatLevel.CRITICAL);

        private final ThreatLevel level;

        EnvironmentalHazard(ThreatLevel level) {
            this.level = level;
        }

        public ThreatLevel level() {
            return level;
        }

        public boolean isCritical() {
            return level == ThreatLevel.CRITICAL;
        }
    }

    public record DirectionalThreat(
            double relativeAngleDeg,
            ThreatLevel level,
            double distance,
            ThreatKind kind
    ) {
    }

    public record AggregatedArc(
            double relativeAngleDeg,
            ThreatLevel level,
            double nearestDistance,
            int count
    ) {
    }

    public record SoundCueResult(
            boolean playSound,
            boolean nextCriticalActive,
            long nextLastSoundMs
    ) {
    }

    private DangerWarningRules() {
    }

    public static boolean isActive(
            boolean hasInterface,
            boolean hasChip,
            int energy,
            boolean spectator,
            boolean projecting,
            boolean inVirtualSpace
    ) {
        return hasInterface && hasChip && energy > 0 && !spectator && !projecting && !inVirtualSpace;
    }

    /**
     * Wraps any finite angle in degrees into (-180.0, 180.0], avoiding -0.0.
     */
    public static double normalizeAngleDeg(double angleDeg) {
        if (!Double.isFinite(angleDeg)) {
            return 0.0;
        }
        double wrapped = angleDeg % 360.0;
        if (wrapped > 180.0) {
            wrapped -= 360.0;
        } else if (wrapped <= -180.0) {
            wrapped += 360.0;
        }
        return wrapped == 0.0 ? 0.0 : wrapped;
    }

    public static double absAngularDifferenceDeg(double aDeg, double bDeg) {
        return Math.abs(normalizeAngleDeg(aDeg - bDeg));
    }

    /**
     * Maps a world-space target onto a horizontal angle relative to the player's camera yaw
     * in Minecraft coordinates (+Z at 0 deg, -X at 90 deg, -Z at 180 deg, +X at -90 deg).
     * Returns 0 deg straight ahead, +90 deg right, -90 deg left, 180 deg straight behind.
     */
    public static double computeRelativeAngleDeg(
            double playerX,
            double playerZ,
            float playerYawDeg,
            double targetX,
            double targetZ
    ) {
        double dx = targetX - playerX;
        double dz = targetZ - playerZ;
        if (!Double.isFinite(dx) || !Double.isFinite(dz) || (dx * dx + dz * dz) < 1.0E-8) {
            return 0.0;
        }
        double yawRad = Math.toRadians(playerYawDeg);
        double fx = -Math.sin(yawRad);
        double fz = Math.cos(yawRad);
        // Right-hand screen vector when viewing from +Y downward: forward x (0, 1, 0) = (-fz, fx)
        double rx = -fz;
        double rz = fx;
        double forwardDot = dx * fx + dz * fz;
        double rightDot = dx * rx + dz * rz;
        return normalizeAngleDeg(Math.toDegrees(Math.atan2(rightDot, forwardDot)));
    }

    public static boolean isMobFacingPlayer(
            double mobX,
            double mobZ,
            float mobYawDeg,
            double playerX,
            double playerZ,
            double maxAngleDeg
    ) {
        double dx = playerX - mobX;
        double dz = playerZ - mobZ;
        double distSq = dx * dx + dz * dz;
        if (!Double.isFinite(distSq) || distSq < 1.0E-6) {
            return true;
        }
        double yawRad = Math.toRadians(mobYawDeg);
        double fx = -Math.sin(yawRad);
        double fz = Math.cos(yawRad);
        double invDist = 1.0 / Math.sqrt(distSq);
        double cosAngle = (dx * fx + dz * fz) * invDist;
        cosAngle = Math.max(-1.0, Math.min(1.0, cosAngle));
        return Math.toDegrees(Math.acos(cosAngle)) <= maxAngleDeg;
    }

    /**
     * Classifies a hostile/angered mob according to range, wall occlusion, special danger flags,
     * and relative screen angle. Returns {@code null} when the mob should remain silent.
     */
    public static ThreatLevel classifyMobThreat(
            boolean isWarden,
            boolean isCreeper,
            boolean creeperPrimed,
            boolean rangedChargingAtPlayer,
            double distance,
            double relativeAngleDeg,
            boolean lineOfSightClear
    ) {
        if (!Double.isFinite(distance) || distance < 0.0 || distance > HOSTILE_SCAN_RADIUS) {
            return null;
        }
        if (isWarden) {
            return ThreatLevel.CRITICAL;
        }
        if (isCreeper && creeperPrimed && distance <= CREEPER_PRIMED_CRITICAL_DIST) {
            return ThreatLevel.CRITICAL;
        }
        if (!lineOfSightClear && distance > WALL_OCCLUSION_IGNORE_DIST) {
            return null;
        }
        if (isCreeper && distance <= CREEPER_CRITICAL_DIST) {
            return ThreatLevel.CRITICAL;
        }
        if (distance <= MELEE_CRITICAL_DIST) {
            return ThreatLevel.CRITICAL;
        }
        if (rangedChargingAtPlayer) {
            return ThreatLevel.CRITICAL;
        }
        if (distance <= WARNING_SIDE_REAR_MAX_DIST && Math.abs(normalizeAngleDeg(relativeAngleDeg)) > WARNING_MIN_ANGLE_DEG) {
            return ThreatLevel.WARNING;
        }
        return null;
    }

    /**
     * Tests whether a moving projectile is approaching the player center within the hit corridor.
     */
    public static boolean isIncomingProjectile(
            double projX,
            double projY,
            double projZ,
            double velX,
            double velY,
            double velZ,
            double targetX,
            double targetY,
            double targetZ,
            boolean isOwnedByPlayer
    ) {
        if (isOwnedByPlayer) {
            return false;
        }
        double dx = targetX - projX;
        double dy = targetY - projY;
        double dz = targetZ - projZ;
        double distSq = dx * dx + dy * dy + dz * dz;
        if (!Double.isFinite(distSq) || distSq > PROJECTILE_SCAN_RADIUS * PROJECTILE_SCAN_RADIUS) {
            return false;
        }
        double speedSq = velX * velX + velY * velY + velZ * velZ;
        if (!Double.isFinite(speedSq) || speedSq < PROJECTILE_MIN_SPEED_SQ) {
            return false;
        }
        double dot = dx * velX + dy * velY + dz * velZ;
        if (dot <= 0.0) {
            return false;
        }
        double perpSq = Math.max(0.0, distSq - (dot * dot) / speedSq);
        return perpSq <= PROJECTILE_HIT_CORRIDOR_RADIUS * PROJECTILE_HIT_CORRIDOR_RADIUS;
    }

    public static double[] resolveHazardCheckDirection(double velX, double velZ, float yawDeg) {
        double speedSq = velX * velX + velZ * velZ;
        if (Double.isFinite(speedSq) && speedSq >= MOVING_VELOCITY_THRESHOLD_SQ) {
            double invLen = 1.0 / Math.sqrt(speedSq);
            return new double[]{velX * invLen, velZ * invLen};
        }
        double yawRad = Math.toRadians(yawDeg);
        return new double[]{-Math.sin(yawRad), Math.cos(yawRad)};
    }

    public static boolean shouldCheckEnvironmentalHazards(boolean isFlying, boolean isSneaking) {
        return !isFlying && !isSneaking;
    }

    public static EnvironmentalHazard classifyEnvironmentalHazard(
            boolean isFlying,
            boolean isSneaking,
            boolean hasFireResistance,
            boolean hasSlowFalling,
            boolean lavaAhead,
            int maxDropDepthAhead
    ) {
        if (!shouldCheckEnvironmentalHazards(isFlying, isSneaking)) {
            return EnvironmentalHazard.NONE;
        }
        if (lavaAhead && !hasFireResistance) {
            return EnvironmentalHazard.LAVA;
        }
        if (maxDropDepthAhead >= CLIFF_DROP_MIN_DEPTH && !hasSlowFalling) {
            return EnvironmentalHazard.CLIFF;
        }
        return EnvironmentalHazard.NONE;
    }

    /**
     * Merges nearby directional threats within {@link #CLUSTER_MERGE_ANGLE_DEG} (preserving the
     * highest severity and nearest anchor angle) and caps the output at {@link #MAX_THREAT_ARCS}.
     */
    public static List<AggregatedArc> aggregateThreats(List<DirectionalThreat> rawThreats) {
        if (rawThreats == null || rawThreats.isEmpty()) {
            return List.of();
        }
        List<DirectionalThreat> filtered = new ArrayList<>(rawThreats.size());
        for (DirectionalThreat t : rawThreats) {
            if (t == null || t.level() == null
                    || !Double.isFinite(t.relativeAngleDeg())
                    || !Double.isFinite(t.distance())) {
                continue;
            }
            filtered.add(new DirectionalThreat(
                    normalizeAngleDeg(t.relativeAngleDeg()),
                    t.level(),
                    Math.max(0.0, t.distance()),
                    t.kind()
            ));
        }
        if (filtered.isEmpty()) {
            return List.of();
        }
        filtered.sort(Comparator
                .comparingInt((DirectionalThreat t) -> t.level().severity()).reversed()
                .thenComparingDouble(DirectionalThreat::distance));

        List<MutableCluster> clusters = new ArrayList<>();
        for (DirectionalThreat threat : filtered) {
            MutableCluster matched = null;
            for (MutableCluster cluster : clusters) {
                if (absAngularDifferenceDeg(cluster.anchorAngleDeg, threat.relativeAngleDeg()) <= CLUSTER_MERGE_ANGLE_DEG) {
                    matched = cluster;
                    break;
                }
            }
            if (matched == null) {
                clusters.add(new MutableCluster(threat.relativeAngleDeg(), threat.level(), threat.distance()));
            } else {
                if (threat.level().severity() > matched.level.severity()) {
                    matched.level = threat.level();
                }
                if (threat.distance() < matched.nearestDistance) {
                    matched.nearestDistance = threat.distance();
                }
                matched.count++;
            }
        }

        clusters.sort(Comparator
                .comparingInt((MutableCluster c) -> c.level.severity()).reversed()
                .thenComparingDouble(c -> c.nearestDistance));

        int limit = Math.min(clusters.size(), MAX_THREAT_ARCS);
        List<AggregatedArc> result = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            MutableCluster c = clusters.get(i);
            result.add(new AggregatedArc(c.anchorAngleDeg, c.level, c.nearestDistance, c.count));
        }
        return result;
    }

    public static boolean shouldSkipArcForBottomPill(double relativeAngleDeg, boolean bottomPillVisible) {
        return bottomPillVisible
                && Math.abs(normalizeAngleDeg(relativeAngleDeg)) >= BOTTOM_PILL_SKIP_MIN_ABS_ANGLE_DEG;
    }

    public static SoundCueResult evaluateSoundCue(
            boolean anyCriticalNow,
            boolean wasCriticalPrev,
            long nowMs,
            long lastSoundMs
    ) {
        boolean cooldownReady = lastSoundMs <= 0L || (nowMs - lastSoundMs) >= SOUND_COOLDOWN_MS;
        if (anyCriticalNow && !wasCriticalPrev && cooldownReady) {
            return new SoundCueResult(true, true, nowMs);
        }
        return new SoundCueResult(false, anyCriticalNow, lastSoundMs);
    }

    private static final class MutableCluster {
        final double anchorAngleDeg;
        ThreatLevel level;
        double nearestDistance;
        int count;

        MutableCluster(double anchorAngleDeg, ThreatLevel level, double nearestDistance) {
            this.anchorAngleDeg = anchorAngleDeg;
            this.level = level;
            this.nearestDistance = nearestDistance;
            this.count = 1;
        }
    }
}
