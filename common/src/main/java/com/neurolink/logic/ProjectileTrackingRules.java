package com.neurolink.logic;

import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.registry.ModTags;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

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
    public static double scoreLockCandidate(Vec3 eyePos, Vec3 lookDir, Vec3 candidatePos) {
        return scoreLockCandidate(eyePos, lookDir, candidatePos, getMaxLockRange(), getLockConeCosThreshold());
    }

    public static double scoreLockCandidate(
            Vec3 eyePos,
            Vec3 lookDir,
            Vec3 candidatePos,
            double maxLockRange,
            double coneCosThreshold
    ) {
        if (eyePos == null || lookDir == null || candidatePos == null || lookDir.lengthSqr() < 1.0E-8) {
            return Double.POSITIVE_INFINITY;
        }
        Vec3 toTarget = candidatePos.subtract(eyePos);
        double distSq = toTarget.lengthSqr();
        if (distSq < MIN_LOCK_DISTANCE * MIN_LOCK_DISTANCE || distSq > maxLockRange * maxLockRange) {
            return Double.POSITIVE_INFINITY;
        }
        double dist = Math.sqrt(distSq);
        Vec3 dir = toTarget.scale(1.0 / dist);
        Vec3 normLook = lookDir.normalize();
        double dot = Math.max(-1.0, Math.min(1.0, dir.dot(normLook)));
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
        if (shooter != null && shooter.level() instanceof ServerLevel sw) {
            pvpEnabled = sw.getServer().isPvpAllowed();
        }
        return isValidTargetForShooter(shooter, candidate, pvpEnabled);
    }

    public static boolean isValidTargetForShooter(Entity shooter, LivingEntity candidate, boolean pvpEnabled) {
        if (candidate == null) {
            return false;
        }
        boolean ownedPet = false;
        if (shooter != null && candidate instanceof OwnableEntity tameable) {
            UUID petOwner = tameable.getOwnerUUID();
            ownedPet = petOwner != null && petOwner.equals(shooter.getUUID());
        }
        boolean isTeammate = shooter != null && shooter.isAlliedTo(candidate);
        boolean targetIsPlayer = candidate instanceof Player;
        boolean invulnerableOrCreative = candidate.isInvulnerable()
                || (candidate instanceof Player targetPlayer && targetPlayer.isCreative());

        return isTargetAllowedByPvpAndTeam(
                candidate == shooter,
                candidate.isSpectator(),
                candidate.isAlive(),
                candidate instanceof ArmorStand || candidate instanceof NeuralBodyEntity,
                ownedPet,
                isTeammate,
                targetIsPlayer,
                pvpEnabled,
                invulnerableOrCreative,
                candidate.getType().is(ModTags.EntityTypes.PROJECTILE_TRACKING_BLACKLIST)
        );
    }

    /**
     * Scans for all unobstructed living targets inside the shooter's forward cone and configured lock range,
     * ordered deterministically by angular proximity to the crosshair then entity ID.
     */
    public static List<LivingEntity> findConeTargets(Level world, Entity shooter, float tickDelta) {
        boolean pvpEnabled = world instanceof ServerLevel sw ? sw.getServer().isPvpAllowed() : true;
        return findConeTargets(world, shooter, tickDelta, pvpEnabled);
    }

    public static List<LivingEntity> findConeTargets(Level world, Entity shooter, float tickDelta, boolean pvpEnabled) {
        if (world == null || shooter == null) {
            return List.of();
        }
        double maxRange = getMaxLockRange();
        double cosThreshold = getLockConeCosThreshold();
        Vec3 eyePos = shooter.getEyePosition(tickDelta);
        Vec3 lookDir = shooter.getViewVector(tickDelta).normalize();
        AABB searchBox = shooter.getBoundingBox().expandTowards(lookDir.scale(maxRange)).inflate(maxRange);

        List<LivingEntity> candidates = world.getEntitiesOfClass(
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
    public static LivingEntity findConeTarget(Level world, Entity shooter, float tickDelta) {
        List<LivingEntity> targets = findConeTargets(world, shooter, tickDelta);
        return targets.isEmpty() ? null : targets.get(0);
    }

    public static LivingEntity findConeTarget(Level world, Entity shooter, float tickDelta, boolean pvpEnabled) {
        List<LivingEntity> targets = findConeTargets(world, shooter, tickDelta, pvpEnabled);
        return targets.isEmpty() ? null : targets.get(0);
    }

    /**
     * Checks whether a manually pinned target remains valid, within configured range, and unobstructed by solid terrain.
     */
    public static boolean isPinnedTargetStillValid(Level world, Entity shooter, LivingEntity target, float tickDelta) {
        boolean pvpEnabled = world instanceof ServerLevel sw ? sw.getServer().isPvpAllowed() : true;
        return isPinnedTargetStillValid(world, shooter, target, tickDelta, pvpEnabled);
    }

    public static boolean isPinnedTargetStillValid(
            Level world,
            Entity shooter,
            LivingEntity target,
            float tickDelta,
            boolean pvpEnabled
    ) {
        if (world == null || shooter == null || !isValidTargetForShooter(shooter, target, pvpEnabled)) {
            return false;
        }
        double maxRange = getMaxLockRange();
        Vec3 eyePos = shooter.getEyePosition(tickDelta);
        double distSq = eyePos.distanceToSqr(target.getBoundingBox().getCenter());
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

    private static boolean hasLineOfSight(Level world, Entity shooter, Vec3 eyePos, LivingEntity target) {
        BlockHitResult centerHit = world.clip(new ClipContext(
                eyePos,
                target.getBoundingBox().getCenter(),
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                shooter
        ));
        if (centerHit.getType() == HitResult.Type.MISS) {
            return true;
        }
        BlockHitResult eyeHit = world.clip(new ClipContext(
                eyePos,
                target.getEyePosition(),
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                shooter
        ));
        return eyeHit.getType() == HitResult.Type.MISS;
    }

    /**
     * Computes an anti-gravity guided velocity vector smoothly turning toward a predicted
     * intercept point on the target while preserving projectile speed.
     */
    public static Vec3 steerVelocity(
            Vec3 currentVel,
            Vec3 projectilePos,
            Vec3 targetAimPos,
            Vec3 targetVelocity,
            double cruiseSpeed
    ) {
        double speed = Math.max(MIN_STEER_SPEED, cruiseSpeed);
        Vec3 safeTargetVel = targetVelocity != null ? targetVelocity : Vec3.ZERO;
        double dist = projectilePos.distanceTo(targetAimPos);
        double leadTicks = Math.min(MAX_LEAD_TICKS, dist / speed) * LEAD_VELOCITY_WEIGHT;
        Vec3 intercept = targetAimPos.add(safeTargetVel.scale(leadTicks));

        Vec3 toIntercept = intercept.subtract(projectilePos);
        if (toIntercept.lengthSqr() < 1.0E-8) {
            toIntercept = targetAimPos.subtract(projectilePos);
        }
        if (toIntercept.lengthSqr() < 1.0E-8) {
            return currentVel.lengthSqr() > 1.0E-8 ? currentVel.normalize().scale(speed) : Vec3.ZERO;
        }
        Vec3 desiredDir = toIntercept.normalize();
        if (currentVel == null || currentVel.lengthSqr() < 1.0E-8) {
            return desiredDir.scale(speed);
        }

        Vec3 currDir = currentVel.normalize();
        double cosAngle = Math.max(-1.0, Math.min(1.0, currDir.dot(desiredDir)));
        double angle = Math.acos(cosAngle);
        if (angle <= MAX_TURN_RADIANS_PER_TICK) {
            return desiredDir.scale(speed);
        }

        Vec3 ortho = desiredDir.subtract(currDir.scale(cosAngle));
        if (ortho.lengthSqr() < 1.0E-10) {
            // Nearly antiparallel: pick an arbitrary perpendicular axis
            Vec3 fallbackAxis = Math.abs(currDir.y) < 0.9 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0);
            ortho = currDir.cross(fallbackAxis);
        }
        Vec3 perpDir = ortho.normalize();
        Vec3 rotated = currDir.scale(Math.cos(MAX_TURN_RADIANS_PER_TICK))
                .add(perpDir.scale(Math.sin(MAX_TURN_RADIANS_PER_TICK)))
                .normalize();
        return rotated.scale(speed);
    }
}
