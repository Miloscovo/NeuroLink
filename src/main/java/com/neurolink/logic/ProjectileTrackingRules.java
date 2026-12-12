package com.neurolink.logic;

import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.config.NeuroLinkConfigManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.Tameable;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.player.PlayerEntity;
import com.neurolink.registry.ModTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Pure targeting, cone lock-on scoring, and agile anti-gravity steering math for the
 * T3 Projectile Tracking Chip.
 */
public final class ProjectileTrackingRules {
    public static final double MAX_LOCK_RANGE = 48.0;
    public static final double MAX_FLIGHT_TRACK_RANGE = 64.0;
    public static final double LOCK_CONE_HALF_ANGLE_DEG = 45.0;
    public static final double LOCK_CONE_COS_THRESHOLD = Math.cos(Math.toRadians(LOCK_CONE_HALF_ANGLE_DEG));
    public static final double MIN_LOCK_DISTANCE = 0.35;

    public static final int MAX_TRACK_TICKS = 120; // 6s max guided flight
    public static final double MIN_STEER_SPEED = 0.70;
    public static final double MAX_TURN_RADIANS_PER_TICK = Math.toRadians(22.0);
    public static final double LEAD_VELOCITY_WEIGHT = 0.45;
    public static final double MAX_LEAD_TICKS = 6.0;

    public static final int OUTLINE_COLOR = 0xFF6B3D;

    private ProjectileTrackingRules() {
    }

    public static double getMaxLockRange() {
        return NeuroLinkConfigManager.getActive().abilities().projectileTrackingMaxRange();
    }

    public static double getMaxFlightTrackRange() {
        return NeuroLinkConfigManager.getActive().abilities().projectileFlightMaxRange();
    }

    public static double getLockConeHalfAngleDeg() {
        return NeuroLinkConfigManager.getActive().abilities().projectileTrackingConeHalfAngle();
    }

    public static double getLockConeCosThreshold() {
        return Math.cos(Math.toRadians(getLockConeHalfAngleDeg()));
    }

    /**
     * Scores a candidate target within the player's forward lock-on cone.
     *
     * @return smaller score for candidates closer to the crosshair axis;
     * {@link Double#POSITIVE_INFINITY} when out of range or outside the configured cone.
     */
    public static double scoreLockCandidate(Vec3d eyePos, Vec3d lookDir, Vec3d candidatePos) {
        return scoreLockCandidate(eyePos, lookDir, candidatePos, getMaxLockRange(), getLockConeCosThreshold());
    }

    public static double scoreLockCandidate(
            Vec3d eyePos,
            Vec3d lookDir,
            Vec3d candidatePos,
            double maxLockRange,
            double coneCosThreshold
    ) {
        if (eyePos == null || lookDir == null || candidatePos == null || lookDir.lengthSquared() < 1.0E-8) {
            return Double.POSITIVE_INFINITY;
        }
        Vec3d toTarget = candidatePos.subtract(eyePos);
        double distSq = toTarget.lengthSquared();
        if (distSq < MIN_LOCK_DISTANCE * MIN_LOCK_DISTANCE || distSq > maxLockRange * maxLockRange) {
            return Double.POSITIVE_INFINITY;
        }
        double dist = Math.sqrt(distSq);
        Vec3d dir = toTarget.multiply(1.0 / dist);
        Vec3d normLook = lookDir.normalize();
        double dot = Math.max(-1.0, Math.min(1.0, dir.dotProduct(normLook)));
        if (dot < coneCosThreshold) {
            return Double.POSITIVE_INFINITY;
        }
        return (1.0 - dot) + dist * 1.0E-4;
    }

    /**
     * Pure friendly-fire, PvP, and entity eligibility filter shared by unit tests and world checks.
     */
    public static boolean isTargetAllowedByPvpAndTeam(
            boolean sameEntity,
            boolean isSpectator,
            boolean isAlive,
            boolean isUnsupportedSpecialEntity,
            boolean isOwnedTameable,
            boolean isTeammate,
            boolean targetIsPlayer,
            boolean pvpEnabled,
            boolean targetInvulnerableOrCreative
    ) {
        return isTargetAllowedByPvpAndTeam(
                sameEntity,
                isSpectator,
                isAlive,
                isUnsupportedSpecialEntity,
                isOwnedTameable,
                isTeammate,
                targetIsPlayer,
                pvpEnabled,
                targetInvulnerableOrCreative,
                false
        );
    }

    public static boolean isTargetAllowedByPvpAndTeam(
            boolean sameEntity,
            boolean isSpectator,
            boolean isAlive,
            boolean isUnsupportedSpecialEntity,
            boolean isOwnedTameable,
            boolean isTeammate,
            boolean targetIsPlayer,
            boolean pvpEnabled,
            boolean targetInvulnerableOrCreative,
            boolean blacklistedByTag
    ) {
        if (!isAlive
                || isSpectator
                || sameEntity
                || isUnsupportedSpecialEntity
                || isOwnedTameable
                || isTeammate
                || targetInvulnerableOrCreative
                || blacklistedByTag) {
            return false;
        }
        return !targetIsPlayer || pvpEnabled;
    }

    public static boolean isValidTargetForShooter(Entity shooter, LivingEntity candidate) {
        boolean pvpEnabled = true;
        if (shooter != null && shooter.getWorld() instanceof ServerWorld sw) {
            pvpEnabled = sw.getServer().isPvpEnabled();
        }
        return isValidTargetForShooter(shooter, candidate, pvpEnabled);
    }

    public static boolean isValidTargetForShooter(Entity shooter, LivingEntity candidate, boolean pvpEnabled) {
        if (candidate == null) {
            return false;
        }
        boolean ownedPet = false;
        if (shooter != null && candidate instanceof Tameable tameable) {
            UUID petOwner = tameable.getOwnerUuid();
            ownedPet = petOwner != null && petOwner.equals(shooter.getUuid());
        }
        boolean isTeammate = shooter != null && shooter.isTeammate(candidate);
        boolean targetIsPlayer = candidate instanceof PlayerEntity;
        boolean invulnerableOrCreative = candidate.isInvulnerable()
                || (candidate instanceof PlayerEntity targetPlayer && targetPlayer.isCreative());

        return isTargetAllowedByPvpAndTeam(
                candidate == shooter,
                candidate.isSpectator(),
                candidate.isAlive(),
                candidate instanceof ArmorStandEntity || candidate instanceof NeuralBodyEntity,
                ownedPet,
                isTeammate,
                targetIsPlayer,
                pvpEnabled,
                invulnerableOrCreative,
                candidate.getType().isIn(ModTags.EntityTypes.PROJECTILE_TRACKING_BLACKLIST)
        );
    }

    /**
     * Scans for all unobstructed living targets inside the shooter's forward cone and configured lock range,
     * ordered deterministically by angular proximity to the crosshair then entity ID.
     */
    public static List<LivingEntity> findConeTargets(World world, Entity shooter, float tickDelta) {
        boolean pvpEnabled = world instanceof ServerWorld sw ? sw.getServer().isPvpEnabled() : true;
        return findConeTargets(world, shooter, tickDelta, pvpEnabled);
    }

    public static List<LivingEntity> findConeTargets(World world, Entity shooter, float tickDelta, boolean pvpEnabled) {
        if (world == null || shooter == null) {
            return List.of();
        }
        double maxRange = getMaxLockRange();
        double cosThreshold = getLockConeCosThreshold();
        Vec3d eyePos = shooter.getCameraPosVec(tickDelta);
        Vec3d lookDir = shooter.getRotationVec(tickDelta).normalize();
        Box searchBox = shooter.getBoundingBox().stretch(lookDir.multiply(maxRange)).expand(maxRange);

        List<LivingEntity> candidates = world.getEntitiesByClass(
                LivingEntity.class,
                searchBox,
                e -> isValidTargetForShooter(shooter, e, pvpEnabled)
        );

        record ScoredCandidate(LivingEntity entity, double score) {
        }
        List<ScoredCandidate> valid = new ArrayList<>();
        for (LivingEntity candidate : candidates) {
            double score = scoreLockCandidate(eyePos, lookDir, candidate.getBoundingBox().getCenter(), maxRange, cosThreshold);
            if (!Double.isFinite(score)) {
                continue;
            }
            if (!hasLineOfSight(world, shooter, eyePos, candidate)) {
                continue;
            }
            valid.add(new ScoredCandidate(candidate, score));
        }
        valid.sort(Comparator.comparingDouble(ScoredCandidate::score)
                .thenComparingInt(c -> c.entity().getId()));

        List<LivingEntity> result = new ArrayList<>(valid.size());
        for (ScoredCandidate entry : valid) {
            result.add(entry.entity());
        }
        return result;
    }

    /**
     * Scans for the best unobstructed living entity within the shooter's forward cone and lock range.
     */
    public static LivingEntity findConeTarget(World world, Entity shooter, float tickDelta) {
        List<LivingEntity> targets = findConeTargets(world, shooter, tickDelta);
        return targets.isEmpty() ? null : targets.get(0);
    }

    public static LivingEntity findConeTarget(World world, Entity shooter, float tickDelta, boolean pvpEnabled) {
        List<LivingEntity> targets = findConeTargets(world, shooter, tickDelta, pvpEnabled);
        return targets.isEmpty() ? null : targets.get(0);
    }

    /**
     * Checks whether a manually pinned target remains valid, within configured range, and unobstructed by solid terrain.
     */
    public static boolean isPinnedTargetStillValid(World world, Entity shooter, LivingEntity target, float tickDelta) {
        boolean pvpEnabled = world instanceof ServerWorld sw ? sw.getServer().isPvpEnabled() : true;
        return isPinnedTargetStillValid(world, shooter, target, tickDelta, pvpEnabled);
    }

    public static boolean isPinnedTargetStillValid(
            World world,
            Entity shooter,
            LivingEntity target,
            float tickDelta,
            boolean pvpEnabled
    ) {
        if (world == null || shooter == null || !isValidTargetForShooter(shooter, target, pvpEnabled)) {
            return false;
        }
        double maxRange = getMaxLockRange();
        Vec3d eyePos = shooter.getCameraPosVec(tickDelta);
        double distSq = eyePos.squaredDistanceTo(target.getBoundingBox().getCenter());
        if (distSq < MIN_LOCK_DISTANCE * MIN_LOCK_DISTANCE || distSq > maxRange * maxRange) {
            return false;
        }
        return hasLineOfSight(world, shooter, eyePos, target);
    }

    /**
     * Pure cycling rule for switching locked targets with [R]:
     * advances through the sorted cone candidates and wraps around, falling back to the current
     * pinned ID only if no cone candidates exist.
     */
    public static int selectNextCycledTargetId(List<Integer> orderedCandidateIds, int currentTargetId, boolean currentlyPinned) {
        if (orderedCandidateIds == null || orderedCandidateIds.isEmpty()) {
            return currentlyPinned ? currentTargetId : -1;
        }
        int idx = orderedCandidateIds.indexOf(currentTargetId);
        if (idx >= 0) {
            return orderedCandidateIds.get((idx + 1) % orderedCandidateIds.size());
        }
        return orderedCandidateIds.get(0);
    }

    private static boolean hasLineOfSight(World world, Entity shooter, Vec3d eyePos, LivingEntity target) {
        BlockHitResult centerHit = world.raycast(new RaycastContext(
                eyePos,
                target.getBoundingBox().getCenter(),
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,
                shooter
        ));
        if (centerHit.getType() == HitResult.Type.MISS) {
            return true;
        }
        BlockHitResult eyeHit = world.raycast(new RaycastContext(
                eyePos,
                target.getEyePos(),
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,
                shooter
        ));
        return eyeHit.getType() == HitResult.Type.MISS;
    }

    /**
     * Computes an anti-gravity guided velocity vector smoothly turning toward a predicted
     * intercept point on the target while preserving projectile speed.
     */
    public static Vec3d steerVelocity(
            Vec3d currentVel,
            Vec3d projectilePos,
            Vec3d targetAimPos,
            Vec3d targetVelocity,
            double cruiseSpeed
    ) {
        double speed = Math.max(MIN_STEER_SPEED, cruiseSpeed);
        Vec3d safeTargetVel = targetVelocity != null ? targetVelocity : Vec3d.ZERO;
        double dist = projectilePos.distanceTo(targetAimPos);
        double leadTicks = Math.min(MAX_LEAD_TICKS, dist / speed) * LEAD_VELOCITY_WEIGHT;
        Vec3d intercept = targetAimPos.add(safeTargetVel.multiply(leadTicks));

        Vec3d toIntercept = intercept.subtract(projectilePos);
        if (toIntercept.lengthSquared() < 1.0E-8) {
            toIntercept = targetAimPos.subtract(projectilePos);
        }
        if (toIntercept.lengthSquared() < 1.0E-8) {
            return currentVel.lengthSquared() > 1.0E-8 ? currentVel.normalize().multiply(speed) : Vec3d.ZERO;
        }
        Vec3d desiredDir = toIntercept.normalize();
        if (currentVel == null || currentVel.lengthSquared() < 1.0E-8) {
            return desiredDir.multiply(speed);
        }

        Vec3d currDir = currentVel.normalize();
        double cosAngle = Math.max(-1.0, Math.min(1.0, currDir.dotProduct(desiredDir)));
        double angle = Math.acos(cosAngle);
        if (angle <= MAX_TURN_RADIANS_PER_TICK) {
            return desiredDir.multiply(speed);
        }

        Vec3d ortho = desiredDir.subtract(currDir.multiply(cosAngle));
        if (ortho.lengthSquared() < 1.0E-10) {
            // Nearly antiparallel: pick an arbitrary perpendicular axis
            Vec3d fallbackAxis = Math.abs(currDir.y) < 0.9 ? new Vec3d(0.0, 1.0, 0.0) : new Vec3d(1.0, 0.0, 0.0);
            ortho = currDir.crossProduct(fallbackAxis);
        }
        Vec3d perpDir = ortho.normalize();
        Vec3d rotated = currDir.multiply(Math.cos(MAX_TURN_RADIANS_PER_TICK))
                .add(perpDir.multiply(Math.sin(MAX_TURN_RADIANS_PER_TICK)))
                .normalize();
        return rotated.multiply(speed);
    }
}
