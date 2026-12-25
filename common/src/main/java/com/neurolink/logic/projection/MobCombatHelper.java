package com.neurolink.logic.projection;

import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.logic.DatapackProjectionProfile.AbilitySpec;
import com.neurolink.logic.MobControlExecutor.ControlInput;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Shared combat targeting, melee strikes, dashes, charges, and teleport helpers for possessed mobs.
 */
public final class MobCombatHelper {
    private MobCombatHelper() {
    }

    public static void performMeleeStrike(
            ServerPlayer player,
            Mob mob,
            double reach,
            double boxHalf,
            double knockback,
            SoundEvent sound
    ) {
        performMeleeStrikeAndReturn(player, mob, reach, boxHalf, knockback, sound);
    }

    public static LivingEntity performMeleeStrikeAndReturn(
            ServerPlayer player,
            Mob mob,
            double reach,
            double boxHalf,
            double knockback,
            SoundEvent sound
    ) {
        mob.swing(InteractionHand.MAIN_HAND);
        LivingEntity target = findClosestTargetInReach(player, mob, reach, boxHalf);
        if (target != null) {
            mob.doHurtTarget(target);
            Vec3 look = Vec3.directionFromRotation(mob.getXRot(), mob.getYRot()).normalize();
            target.push(look.x * knockback, 0.18, look.z * knockback);
            target.hasImpulse = true;
        }
        if (mob.level() instanceof ServerLevel sw) {
            sw.playSound(null, mob.blockPosition(), sound, SoundSource.HOSTILE, 0.85f, 1.0f);
        }
        return target;
    }

    public static void performGenericFallbackMeleeStrike(ServerPlayer player, Mob mob) {
        mob.swing(InteractionHand.MAIN_HAND);
        LivingEntity target = findClosestTargetInReach(player, mob, 2.2, 1.25);
        if (target != null) {
            boolean hasAtkAttr = mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)
                    && mob.getAttributeValue(Attributes.ATTACK_DAMAGE) > 0.0;
            if (hasAtkAttr) {
                mob.doHurtTarget(target);
            } else {
                target.hurt(mob.damageSources().mobAttack(mob), 2.0f);
            }
            Vec3 look = Vec3.directionFromRotation(mob.getXRot(), mob.getYRot()).normalize();
            target.push(look.x * 0.36, 0.18, look.z * 0.36);
            target.hasImpulse = true;
        }
        if (mob.level() instanceof ServerLevel sw) {
            sw.playSound(null, mob.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP,
                    SoundSource.NEUTRAL, 0.65f, 1.0f);
        }
    }

    public static void performLungeAttack(
            ServerPlayer player,
            Mob mob,
            ControlInput input,
            double horizSpeed,
            double vertLift,
            double reach,
            SoundEvent sound
    ) {
        mob.swing(InteractionHand.MAIN_HAND);
        Vec3 look = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        Vec3 vel = mob.getDeltaMovement();
        double nextY = mob.onGround() ? vertLift : Math.max(vel.y, vertLift * 0.6);
        mob.setDeltaMovement(look.x * horizSpeed, nextY, look.z * horizSpeed);
        mob.hasImpulse = true;

        LivingEntity target = findClosestTargetInReach(player, mob, reach, 1.35);
        if (target != null) {
            mob.doHurtTarget(target);
            target.push(look.x * 0.48, 0.24, look.z * 0.48);
            target.hasImpulse = true;
        }
        if (mob.level() instanceof ServerLevel sw) {
            sw.playSound(null, mob.blockPosition(), sound, SoundSource.HOSTILE, 0.95f, 1.0f);
            sw.sendParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 0.3, mob.getZ(),
                    6, 0.25, 0.12, 0.25, 0.03);
        }
    }

    public static void performAxeBreakerDash(
            ServerPlayer player,
            Mob mob,
            ControlInput input,
            SoundEvent sound
    ) {
        mob.swing(InteractionHand.MAIN_HAND);
        Vec3 look = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        mob.setDeltaMovement(look.x * 0.86, mob.onGround() ? 0.26 : mob.getDeltaMovement().y, look.z * 0.86);
        mob.hasImpulse = true;

        if (!(mob.level() instanceof ServerLevel sw)) {
            return;
        }
        Vec3 impactCenter = mob.getEyePosition().add(look.scale(1.65));
        AABB slamBox = new AABB(impactCenter, impactCenter).inflate(1.6);
        for (LivingEntity target : sw.getEntitiesOfClass(LivingEntity.class, slamBox,
                e -> isValidCombatTarget(player, mob, e))) {
            if (target instanceof Player playerTarget && playerTarget.isBlocking()) {
                playerTarget.disableShield(true);
            }
            mob.doHurtTarget(target);
            target.push(look.x * 0.72, 0.30, look.z * 0.72);
            target.hasImpulse = true;
        }
        sw.sendParticles(ParticleTypes.CRIT, impactCenter.x, impactCenter.y - 0.2, impactCenter.z,
                12, 0.5, 0.35, 0.5, 0.08);
        sw.playSound(null, mob.blockPosition(), sound, SoundSource.HOSTILE, 1.0f, 0.95f);
    }

    public static void performTuskCharge(
            ServerPlayer player,
            Mob mob,
            ControlInput input,
            double speed,
            double reach,
            double knockup,
            double aoeExpand,
            SoundEvent sound
    ) {
        mob.swing(InteractionHand.MAIN_HAND);
        Vec3 look = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        mob.setDeltaMovement(look.x * speed, mob.onGround() ? 0.25 : mob.getDeltaMovement().y, look.z * speed);
        mob.hasImpulse = true;

        if (!(mob.level() instanceof ServerLevel sw)) {
            return;
        }
        Vec3 impactCenter = mob.position().add(look.scale(reach * 0.65)).add(0.0, 0.8, 0.0);
        AABB rushBox = new AABB(impactCenter, impactCenter).inflate(aoeExpand);
        for (LivingEntity target : sw.getEntitiesOfClass(LivingEntity.class, rushBox,
                e -> isValidCombatTarget(player, mob, e))) {
            mob.doHurtTarget(target);
            target.push(look.x * 0.85, knockup, look.z * 0.85);
            target.hasImpulse = true;
        }
        sw.sendParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 0.4, mob.getZ(),
                8, 0.35, 0.2, 0.35, 0.04);
        sw.playSound(null, mob.blockPosition(), sound, SoundSource.HOSTILE, 1.0f, 0.95f);
    }

    public static boolean performTeleportBlink(
            ServerPlayer player,
            Mob mob,
            ControlInput input,
            double maxDistance,
            SoundEvent sound
    ) {
        if (!(mob.level() instanceof ServerLevel sw)) {
            return false;
        }
        Vec3 start = mob.getEyePosition();
        Vec3 look = Vec3.directionFromRotation(input.pitch(), input.yaw()).normalize();
        Vec3 end = start.add(look.scale(maxDistance));
        BlockHitResult hit = sw.clip(new ClipContext(
                start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, mob
        ));
        Vec3 base = hit.getType() == HitResult.Type.MISS ? end : hit.getLocation().subtract(look.scale(0.65));

        int[] verticalOffsets = {0, 1, -1, 2, -2};
        for (int dy : verticalOffsets) {
            double tx = base.x;
            double ty = Math.floor(base.y) + dy;
            double tz = base.z;
            AABB destBox = mob.getType().getAABB(tx, ty, tz);
            if (sw.noCollision(mob, destBox) && !sw.containsAnyLiquid(destBox)) {
                sw.sendParticles(ParticleTypes.PORTAL, mob.getX(), mob.getY() + 0.6, mob.getZ(),
                        16, 0.35, 0.5, 0.35, 0.12);
                sw.playSound(null, mob.blockPosition(), sound, SoundSource.HOSTILE, 1.0f, 1.0f);

                mob.randomTeleport(tx, ty, tz, false);
                player.teleportTo(tx, ty, tz);
                mob.fallDistance = 0.0f;
                mob.swing(InteractionHand.MAIN_HAND);

                sw.sendParticles(ParticleTypes.PORTAL, tx, ty + 0.6, tz,
                        20, 0.4, 0.55, 0.4, 0.12);
                sw.playSound(null, BlockPos.containing(tx, ty, tz), sound, SoundSource.HOSTILE, 1.0f, 1.05f);
                return true;
            }
        }
        return false;
    }

    public static LivingEntity findTargetAlongSight(
            ServerPlayer player,
            Mob mob,
            double maxRange,
            double coneRadius
    ) {
        if (!(mob.level() instanceof ServerLevel sw)) {
            return null;
        }
        Vec3 start = mob.getEyePosition();
        Vec3 look = Vec3.directionFromRotation(mob.getXRot(), mob.getYRot()).normalize();
        AABB searchBox = new AABB(start, start.add(look.scale(maxRange))).inflate(coneRadius);
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity candidate : sw.getEntitiesOfClass(LivingEntity.class, searchBox,
                e -> isValidCombatTarget(player, mob, e))) {
            Vec3 bodyCenter = new Vec3(candidate.getX(), candidate.getY(0.5), candidate.getZ());
            Vec3 delta = bodyCenter.subtract(start);
            double forward = delta.dot(look);
            if (forward <= 0.5 || forward > maxRange) {
                continue;
            }
            double perpSq = delta.subtract(look.scale(forward)).lengthSqr();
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

    public static boolean isValidCombatTarget(ServerPlayer player, Mob mob, LivingEntity candidate) {
        if (!candidate.isAlive() || candidate == mob || candidate == player) {
            return false;
        }
        return !(candidate instanceof NeuralBodyEntity body
                && body.getOwnerUuid().map(u -> u.equals(player.getUUID())).orElse(false));
    }

    public static LivingEntity findClosestTargetInReach(
            ServerPlayer player,
            Mob mob,
            double reachDistance,
            double boxHalfExtent
    ) {
        if (!(mob.level() instanceof ServerLevel serverWorld)) {
            return null;
        }
        Vec3 look = Vec3.directionFromRotation(mob.getXRot(), mob.getYRot()).normalize();
        Vec3 reachCenter = mob.getEyePosition().add(look.scale(reachDistance));
        AABB hitBox = new AABB(
                reachCenter.subtract(boxHalfExtent, boxHalfExtent, boxHalfExtent),
                reachCenter.add(boxHalfExtent, boxHalfExtent, boxHalfExtent)
        );
        LivingEntity bestTarget = null;
        double bestDistSq = Double.MAX_VALUE;
        for (LivingEntity candidate : serverWorld.getEntitiesOfClass(LivingEntity.class, hitBox,
                e -> isValidCombatTarget(player, mob, e))) {
            double distSq = candidate.distanceToSqr(reachCenter);
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                bestTarget = candidate;
            }
        }
        return bestTarget;
    }

    public static void performDatapackMelee(ServerPlayer player, Mob mob, AbilitySpec spec) {
        mob.swing(InteractionHand.MAIN_HAND);
        LivingEntity target = findClosestTargetInReach(player, mob, spec.reach(), 1.25);
        if (target != null) {
            float damage = resolveDatapackAttackDamage(mob, spec.damageMultiplier());
            target.hurt(mob.damageSources().mobAttack(mob), damage);
            Vec3 look = Vec3.directionFromRotation(mob.getXRot(), mob.getYRot()).normalize();
            target.push(look.x * spec.knockback(), 0.18, look.z * spec.knockback());
            target.hasImpulse = true;
        }
        if (mob.level() instanceof ServerLevel sw) {
            sw.playSound(null, mob.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP,
                    SoundSource.NEUTRAL, 0.7f, 1.0f);
        }
    }

    public static void performDatapackLunge(ServerPlayer player, Mob mob, ControlInput input, AbilitySpec spec) {
        mob.swing(InteractionHand.MAIN_HAND);
        Vec3 look = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        Vec3 vel = mob.getDeltaMovement();
        double nextY = mob.onGround() ? spec.dashLift() : Math.max(vel.y, spec.dashLift() * 0.6);
        mob.setDeltaMovement(look.x * spec.dashSpeed(), nextY, look.z * spec.dashSpeed());
        mob.hasImpulse = true;

        LivingEntity target = findClosestTargetInReach(player, mob, spec.reach(), 1.35);
        if (target != null) {
            float damage = resolveDatapackAttackDamage(mob, spec.damageMultiplier());
            target.hurt(mob.damageSources().mobAttack(mob), damage);
            target.push(look.x * spec.knockback(), 0.24, look.z * spec.knockback());
            target.hasImpulse = true;
        }
        if (mob.level() instanceof ServerLevel sw) {
            sw.playSound(null, mob.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP,
                    SoundSource.NEUTRAL, 0.85f, 0.95f);
            sw.sendParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 0.3, mob.getZ(),
                    6, 0.25, 0.12, 0.25, 0.03);
        }
    }

    public static void performDatapackDash(Mob mob, ControlInput input, AbilitySpec spec) {
        Vec3 look = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        Vec3 vel = mob.getDeltaMovement();
        double nextY = mob.onGround() ? spec.dashLift() : Math.max(vel.y, spec.dashLift() * 0.6);
        mob.setDeltaMovement(look.x * spec.dashSpeed(), nextY, look.z * spec.dashSpeed());
        mob.hasImpulse = true;
        if (mob.level() instanceof ServerLevel sw) {
            sw.playSound(null, mob.blockPosition(), SoundEvents.PHANTOM_FLAP,
                    SoundSource.NEUTRAL, 0.7f, 1.25f);
            sw.sendParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 0.3, mob.getZ(),
                    8, 0.3, 0.15, 0.3, 0.04);
        }
    }

    private static float resolveDatapackAttackDamage(Mob mob, double damageMultiplier) {
        double base = (mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)
                && mob.getAttributeValue(Attributes.ATTACK_DAMAGE) > 0.0)
                ? mob.getAttributeValue(Attributes.ATTACK_DAMAGE)
                : 4.0;
        return (float) Math.max(0.5, base * damageMultiplier);
    }
}
