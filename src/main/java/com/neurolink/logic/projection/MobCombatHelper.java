package com.neurolink.logic.projection;

import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.logic.DatapackProjectionProfile.AbilitySpec;
import com.neurolink.logic.MobControlExecutor.ControlInput;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/**
 * Shared combat targeting, melee strikes, dashes, charges, and teleport helpers for possessed mobs.
 */
public final class MobCombatHelper {
    private MobCombatHelper() {
    }

    public static void performMeleeStrike(
            ServerPlayerEntity player,
            MobEntity mob,
            double reach,
            double boxHalf,
            double knockback,
            SoundEvent sound
    ) {
        performMeleeStrikeAndReturn(player, mob, reach, boxHalf, knockback, sound);
    }

    public static LivingEntity performMeleeStrikeAndReturn(
            ServerPlayerEntity player,
            MobEntity mob,
            double reach,
            double boxHalf,
            double knockback,
            SoundEvent sound
    ) {
        mob.swingHand(Hand.MAIN_HAND);
        LivingEntity target = findClosestTargetInReach(player, mob, reach, boxHalf);
        if (target != null) {
            mob.tryAttack(target);
            Vec3d look = Vec3d.fromPolar(mob.getPitch(), mob.getYaw()).normalize();
            target.addVelocity(look.x * knockback, 0.18, look.z * knockback);
            target.velocityDirty = true;
        }
        if (mob.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, mob.getBlockPos(), sound, SoundCategory.HOSTILE, 0.85f, 1.0f);
        }
        return target;
    }

    public static void performGenericFallbackMeleeStrike(ServerPlayerEntity player, MobEntity mob) {
        mob.swingHand(Hand.MAIN_HAND);
        LivingEntity target = findClosestTargetInReach(player, mob, 2.2, 1.25);
        if (target != null) {
            boolean hasAtkAttr = mob.getAttributes().hasAttribute(EntityAttributes.GENERIC_ATTACK_DAMAGE)
                    && mob.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) > 0.0;
            if (hasAtkAttr) {
                mob.tryAttack(target);
            } else {
                target.damage(mob.getDamageSources().mobAttack(mob), 2.0f);
            }
            Vec3d look = Vec3d.fromPolar(mob.getPitch(), mob.getYaw()).normalize();
            target.addVelocity(look.x * 0.36, 0.18, look.z * 0.36);
            target.velocityDirty = true;
        }
        if (mob.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, mob.getBlockPos(), SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP,
                    SoundCategory.NEUTRAL, 0.65f, 1.0f);
        }
    }

    public static void performLungeAttack(
            ServerPlayerEntity player,
            MobEntity mob,
            ControlInput input,
            double horizSpeed,
            double vertLift,
            double reach,
            SoundEvent sound
    ) {
        mob.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        Vec3d vel = mob.getVelocity();
        double nextY = mob.isOnGround() ? vertLift : Math.max(vel.y, vertLift * 0.6);
        mob.setVelocity(look.x * horizSpeed, nextY, look.z * horizSpeed);
        mob.velocityDirty = true;

        LivingEntity target = findClosestTargetInReach(player, mob, reach, 1.35);
        if (target != null) {
            mob.tryAttack(target);
            target.addVelocity(look.x * 0.48, 0.24, look.z * 0.48);
            target.velocityDirty = true;
        }
        if (mob.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, mob.getBlockPos(), sound, SoundCategory.HOSTILE, 0.95f, 1.0f);
            sw.spawnParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 0.3, mob.getZ(),
                    6, 0.25, 0.12, 0.25, 0.03);
        }
    }

    public static void performAxeBreakerDash(
            ServerPlayerEntity player,
            MobEntity mob,
            ControlInput input,
            SoundEvent sound
    ) {
        mob.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        mob.setVelocity(look.x * 0.86, mob.isOnGround() ? 0.26 : mob.getVelocity().y, look.z * 0.86);
        mob.velocityDirty = true;

        if (!(mob.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        Vec3d impactCenter = mob.getEyePos().add(look.multiply(1.65));
        Box slamBox = new Box(impactCenter, impactCenter).expand(1.6);
        for (LivingEntity target : sw.getEntitiesByClass(LivingEntity.class, slamBox,
                e -> isValidCombatTarget(player, mob, e))) {
            if (target instanceof PlayerEntity playerTarget && playerTarget.isBlocking()) {
                playerTarget.disableShield(true);
            }
            mob.tryAttack(target);
            target.addVelocity(look.x * 0.72, 0.30, look.z * 0.72);
            target.velocityDirty = true;
        }
        sw.spawnParticles(ParticleTypes.CRIT, impactCenter.x, impactCenter.y - 0.2, impactCenter.z,
                12, 0.5, 0.35, 0.5, 0.08);
        sw.playSound(null, mob.getBlockPos(), sound, SoundCategory.HOSTILE, 1.0f, 0.95f);
    }

    public static void performTuskCharge(
            ServerPlayerEntity player,
            MobEntity mob,
            ControlInput input,
            double speed,
            double reach,
            double knockup,
            double aoeExpand,
            SoundEvent sound
    ) {
        mob.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        mob.setVelocity(look.x * speed, mob.isOnGround() ? 0.25 : mob.getVelocity().y, look.z * speed);
        mob.velocityDirty = true;

        if (!(mob.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        Vec3d impactCenter = mob.getPos().add(look.multiply(reach * 0.65)).add(0.0, 0.8, 0.0);
        Box rushBox = new Box(impactCenter, impactCenter).expand(aoeExpand);
        for (LivingEntity target : sw.getEntitiesByClass(LivingEntity.class, rushBox,
                e -> isValidCombatTarget(player, mob, e))) {
            mob.tryAttack(target);
            target.addVelocity(look.x * 0.85, knockup, look.z * 0.85);
            target.velocityDirty = true;
        }
        sw.spawnParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 0.4, mob.getZ(),
                8, 0.35, 0.2, 0.35, 0.04);
        sw.playSound(null, mob.getBlockPos(), sound, SoundCategory.HOSTILE, 1.0f, 0.95f);
    }

    public static boolean performTeleportBlink(
            ServerPlayerEntity player,
            MobEntity mob,
            ControlInput input,
            double maxDistance,
            SoundEvent sound
    ) {
        if (!(mob.getWorld() instanceof ServerWorld sw)) {
            return false;
        }
        Vec3d start = mob.getEyePos();
        Vec3d look = Vec3d.fromPolar(input.pitch(), input.yaw()).normalize();
        Vec3d end = start.add(look.multiply(maxDistance));
        BlockHitResult hit = sw.raycast(new RaycastContext(
                start, end, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.ANY, mob
        ));
        Vec3d base = hit.getType() == HitResult.Type.MISS ? end : hit.getPos().subtract(look.multiply(0.65));

        int[] verticalOffsets = {0, 1, -1, 2, -2};
        for (int dy : verticalOffsets) {
            double tx = base.x;
            double ty = Math.floor(base.y) + dy;
            double tz = base.z;
            Box destBox = mob.getType().createSimpleBoundingBox(tx, ty, tz);
            if (sw.isSpaceEmpty(mob, destBox) && !sw.containsFluid(destBox)) {
                sw.spawnParticles(ParticleTypes.PORTAL, mob.getX(), mob.getY() + 0.6, mob.getZ(),
                        16, 0.35, 0.5, 0.35, 0.12);
                sw.playSound(null, mob.getBlockPos(), sound, SoundCategory.HOSTILE, 1.0f, 1.0f);

                mob.teleport(tx, ty, tz, false);
                player.requestTeleport(tx, ty, tz);
                mob.fallDistance = 0.0f;
                mob.swingHand(Hand.MAIN_HAND);

                sw.spawnParticles(ParticleTypes.PORTAL, tx, ty + 0.6, tz,
                        20, 0.4, 0.55, 0.4, 0.12);
                sw.playSound(null, BlockPos.ofFloored(tx, ty, tz), sound, SoundCategory.HOSTILE, 1.0f, 1.05f);
                return true;
            }
        }
        return false;
    }

    public static LivingEntity findTargetAlongSight(
            ServerPlayerEntity player,
            MobEntity mob,
            double maxRange,
            double coneRadius
    ) {
        if (!(mob.getWorld() instanceof ServerWorld sw)) {
            return null;
        }
        Vec3d start = mob.getEyePos();
        Vec3d look = Vec3d.fromPolar(mob.getPitch(), mob.getYaw()).normalize();
        Box searchBox = new Box(start, start.add(look.multiply(maxRange))).expand(coneRadius);
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity candidate : sw.getEntitiesByClass(LivingEntity.class, searchBox,
                e -> isValidCombatTarget(player, mob, e))) {
            Vec3d bodyCenter = new Vec3d(candidate.getX(), candidate.getBodyY(0.5), candidate.getZ());
            Vec3d delta = bodyCenter.subtract(start);
            double forward = delta.dotProduct(look);
            if (forward <= 0.5 || forward > maxRange) {
                continue;
            }
            double perpSq = delta.subtract(look.multiply(forward)).lengthSquared();
            if (perpSq <= coneRadius * coneRadius) {
                double score = perpSq * 4.0 + forward * 0.2;
                if (score < bestScore) {
                    bestScore = score;
                    best = candidate;
                }
            }
        }
        return best;
    }

    public static boolean isValidCombatTarget(ServerPlayerEntity player, MobEntity mob, LivingEntity candidate) {
        if (!candidate.isAlive() || candidate == mob || candidate == player) {
            return false;
        }
        return !(candidate instanceof NeuralBodyEntity body
                && body.getOwnerUuid().map(u -> u.equals(player.getUuid())).orElse(false));
    }

    public static LivingEntity findClosestTargetInReach(
            ServerPlayerEntity player,
            MobEntity mob,
            double reachDistance,
            double boxHalfExtent
    ) {
        if (!(mob.getWorld() instanceof ServerWorld serverWorld)) {
            return null;
        }
        Vec3d look = Vec3d.fromPolar(mob.getPitch(), mob.getYaw()).normalize();
        Vec3d reachCenter = mob.getEyePos().add(look.multiply(reachDistance));
        Box hitBox = new Box(
                reachCenter.subtract(boxHalfExtent, boxHalfExtent, boxHalfExtent),
                reachCenter.add(boxHalfExtent, boxHalfExtent, boxHalfExtent)
        );
        LivingEntity bestTarget = null;
        double bestDistSq = Double.MAX_VALUE;
        for (LivingEntity candidate : serverWorld.getEntitiesByClass(LivingEntity.class, hitBox,
                e -> isValidCombatTarget(player, mob, e))) {
            double distSq = candidate.squaredDistanceTo(reachCenter);
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                bestTarget = candidate;
            }
        }
        return bestTarget;
    }

    public static void performDatapackMelee(ServerPlayerEntity player, MobEntity mob, AbilitySpec spec) {
        mob.swingHand(Hand.MAIN_HAND);
        LivingEntity target = findClosestTargetInReach(player, mob, spec.reach(), 1.25);
        if (target != null) {
            float damage = resolveDatapackAttackDamage(mob, spec.damageMultiplier());
            target.damage(mob.getDamageSources().mobAttack(mob), damage);
            Vec3d look = Vec3d.fromPolar(mob.getPitch(), mob.getYaw()).normalize();
            target.addVelocity(look.x * spec.knockback(), 0.18, look.z * spec.knockback());
            target.velocityDirty = true;
        }
        if (mob.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, mob.getBlockPos(), SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP,
                    SoundCategory.NEUTRAL, 0.7f, 1.0f);
        }
    }

    public static void performDatapackLunge(ServerPlayerEntity player, MobEntity mob, ControlInput input, AbilitySpec spec) {
        mob.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        Vec3d vel = mob.getVelocity();
        double nextY = mob.isOnGround() ? spec.dashLift() : Math.max(vel.y, spec.dashLift() * 0.6);
        mob.setVelocity(look.x * spec.dashSpeed(), nextY, look.z * spec.dashSpeed());
        mob.velocityDirty = true;

        LivingEntity target = findClosestTargetInReach(player, mob, spec.reach(), 1.35);
        if (target != null) {
            float damage = resolveDatapackAttackDamage(mob, spec.damageMultiplier());
            target.damage(mob.getDamageSources().mobAttack(mob), damage);
            target.addVelocity(look.x * spec.knockback(), 0.24, look.z * spec.knockback());
            target.velocityDirty = true;
        }
        if (mob.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, mob.getBlockPos(), SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP,
                    SoundCategory.NEUTRAL, 0.85f, 0.95f);
            sw.spawnParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 0.3, mob.getZ(),
                    6, 0.25, 0.12, 0.25, 0.03);
        }
    }

    public static void performDatapackDash(MobEntity mob, ControlInput input, AbilitySpec spec) {
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        Vec3d vel = mob.getVelocity();
        double nextY = mob.isOnGround() ? spec.dashLift() : Math.max(vel.y, spec.dashLift() * 0.6);
        mob.setVelocity(look.x * spec.dashSpeed(), nextY, look.z * spec.dashSpeed());
        mob.velocityDirty = true;
        if (mob.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, mob.getBlockPos(), SoundEvents.ENTITY_PHANTOM_FLAP,
                    SoundCategory.NEUTRAL, 0.7f, 1.25f);
            sw.spawnParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 0.3, mob.getZ(),
                    8, 0.3, 0.15, 0.3, 0.04);
        }
    }

    private static float resolveDatapackAttackDamage(MobEntity mob, double damageMultiplier) {
        double base = (mob.getAttributes().hasAttribute(EntityAttributes.GENERIC_ATTACK_DAMAGE)
                && mob.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) > 0.0)
                ? mob.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE)
                : 4.0;
        return (float) Math.max(0.5, base * damageMultiplier);
    }
}
