package com.neurolink.logic.projection;

import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.MobControlExecutor.ControlInput;
import com.neurolink.logic.ProjectionMobRegistry.MobProfile;
import com.neurolink.mixin.BlazeEntityAccessor;
import com.neurolink.mixin.ShulkerEntityAccessor;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.WitherSkeleton;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Active abilities for Nether and End hostile mobs (Blaze, Ghast, Wither Skeleton, and Shulker).
 */
public final class HostileNetherEndAbilities {
    private HostileNetherEndAbilities() {
    }

    public static void handleBlazeAbility(
            ServerPlayer player,
            PlayerNeuralComponent comp,
            Blaze blaze,
            MobProfile profile,
            ControlInput input
    ) {
        int remaining = comp.getAbilityStateTicks();
        if (remaining > 0) {
            int next = remaining - 1;
            comp.setAbilityStateTicks(next);
            ((BlazeEntityAccessor) blaze).neurolink$setFireActive(next > 0);
            if (remaining == 7 || remaining == 2) {
                spawnBlazeFireball(blaze, input);
            }
            return;
        }

        if (comp.getAbilityCooldownTicks() > 0) {
            return;
        }
        if (input.abilityHeld()) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            comp.setAbilityStateTicks(11);
            ((BlazeEntityAccessor) blaze).neurolink$setFireActive(true);
            spawnBlazeFireball(blaze, input);
        } else if (input.attackPressed()) {
            comp.setAbilityCooldownTicks(14);
            LivingEntity hit = MobCombatHelper.performMeleeStrikeAndReturn(player, blaze, 2.2, 1.3, 0.40, SoundEvents.BLAZE_SHOOT);
            if (hit != null) {
                hit.setSecondsOnFire(4);
            }
        }
    }

    private static void spawnBlazeFireball(Blaze blaze, ControlInput input) {
        if (!(blaze.level() instanceof ServerLevel sw)) {
            return;
        }
        Vec3 look = Vec3.directionFromRotation(input.pitch(), input.yaw()).normalize();
        SmallFireball fireball = new SmallFireball(sw, blaze, look.x, look.y, look.z);
        fireball.setPos(
                blaze.getX() + look.x * 0.75,
                blaze.getEyeY() - 0.1,
                blaze.getZ() + look.z * 0.75
        );
        fireball.xPower = look.x * 0.1;
        fireball.yPower = look.y * 0.1;
        fireball.zPower = look.z * 0.1;
        fireball.setDeltaMovement(look.scale(1.15));
        sw.addFreshEntity(fireball);
        sw.playSound(null, blaze.blockPosition(), SoundEvents.BLAZE_SHOOT,
                SoundSource.HOSTILE, 1.0f, 0.9f + sw.random.nextFloat() * 0.2f);
    }

    public static void handleGhastAbility(
            PlayerNeuralComponent comp,
            Ghast ghast,
            MobProfile profile,
            ControlInput input
    ) {
        int remaining = comp.getAbilityStateTicks();
        if (remaining > 0) {
            int next = remaining - 1;
            comp.setAbilityStateTicks(next);
            ghast.setCharging(next > 0);
            if (next == 0) {
                spawnGhastFireball(ghast, input, 1.55, 1.6);
            }
            return;
        }

        if (comp.getAbilityCooldownTicks() > 0) {
            return;
        }
        if (input.abilityHeld()) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            comp.setAbilityStateTicks(14);
            ghast.setCharging(true);
            if (ghast.level() instanceof ServerLevel sw) {
                sw.playSound(null, ghast.blockPosition(), SoundEvents.GHAST_WARN,
                        SoundSource.HOSTILE, 1.4f, 1.0f);
            }
        } else if (input.attackPressed()) {
            comp.setAbilityCooldownTicks(30);
            spawnGhastFireball(ghast, input, 1.05, 1.0);
        }
    }

    private static void spawnGhastFireball(Ghast ghast, ControlInput input, double speed, double accelScale) {
        if (!(ghast.level() instanceof ServerLevel sw)) {
            return;
        }
        Vec3 look = Vec3.directionFromRotation(input.pitch(), input.yaw()).normalize();
        Vec3 center = new Vec3(ghast.getX(), ghast.getY(0.5), ghast.getZ());
        Vec3 desired = center.add(look.scale(3.6));
        BlockHitResult hit = sw.clip(new ClipContext(
                center, desired, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ghast
        ));
        Vec3 spawnPos = hit.getType() == HitResult.Type.MISS ? desired : hit.getLocation().subtract(look.scale(0.35));

        LargeFireball fireball = new LargeFireball(sw, ghast, look.x, look.y, look.z, 1);
        fireball.setPos(spawnPos.x, spawnPos.y, spawnPos.z);
        fireball.xPower = look.x * 0.1 * accelScale;
        fireball.yPower = look.y * 0.1 * accelScale;
        fireball.zPower = look.z * 0.1 * accelScale;
        fireball.setDeltaMovement(look.scale(speed));
        sw.addFreshEntity(fireball);
        sw.playSound(null, ghast.blockPosition(), SoundEvents.GHAST_SHOOT,
                SoundSource.HOSTILE, 1.5f, 1.0f);
    }

    public static void performWitherCleave(
            ServerPlayer player,
            WitherSkeleton witherSkeleton,
            ControlInput input
    ) {
        witherSkeleton.swing(InteractionHand.MAIN_HAND);
        Vec3 look = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        witherSkeleton.setDeltaMovement(look.x * 0.80, witherSkeleton.onGround() ? 0.24 : witherSkeleton.getDeltaMovement().y, look.z * 0.80);
        witherSkeleton.hasImpulse = true;

        if (!(witherSkeleton.level() instanceof ServerLevel sw)) {
            return;
        }
        Vec3 sweepCenter = witherSkeleton.getEyePosition().add(look.scale(1.8));
        AABB cleaveBox = new AABB(sweepCenter, sweepCenter).inflate(1.65);
        for (LivingEntity target : sw.getEntitiesOfClass(LivingEntity.class, cleaveBox,
                e -> MobCombatHelper.isValidCombatTarget(player, witherSkeleton, e))) {
            witherSkeleton.doHurtTarget(target);
            target.push(look.x * 0.52, 0.22, look.z * 0.52);
            target.hasImpulse = true;
        }
        sw.sendParticles(ParticleTypes.SMOKE, sweepCenter.x, sweepCenter.y - 0.3, sweepCenter.z,
                14, 0.55, 0.35, 0.55, 0.04);
        sw.playSound(null, witherSkeleton.blockPosition(), SoundEvents.WITHER_SKELETON_AMBIENT,
                SoundSource.HOSTILE, 1.0f, 0.9f);
    }

    public static void handleShulkerAbility(
            ServerPlayer player,
            PlayerNeuralComponent comp,
            Shulker shulker,
            MobProfile profile,
            ControlInput input
    ) {
        ShulkerEntityAccessor acc = (ShulkerEntityAccessor) shulker;
        int remaining = comp.getAbilityStateTicks();
        if (remaining > 0) {
            int next = remaining - 1;
            comp.setAbilityStateTicks(next);
            acc.neurolink$setPeekAmount(next > 0 ? 100 : 0);
        }

        if (comp.getAbilityCooldownTicks() > 0) {
            return;
        }
        if (input.attackPressed()) {
            comp.setAbilityCooldownTicks(24);
            comp.setAbilityStateTicks(14);
            acc.neurolink$setPeekAmount(100);
            fireShulkerBullet(player, shulker, input);
        } else if (input.abilityHeld()) {
            boolean teleported = acc.neurolink$tryTeleport();
            if (teleported) {
                player.teleportTo(shulker.getX(), shulker.getY(), shulker.getZ());
                if (shulker.level() instanceof ServerLevel sw) {
                    sw.sendParticles(ParticleTypes.PORTAL, shulker.getX(), shulker.getY(0.5), shulker.getZ(),
                            18, 0.45, 0.45, 0.45, 0.1);
                    sw.playSound(null, shulker.blockPosition(), SoundEvents.SHULKER_TELEPORT, SoundSource.HOSTILE, 1.0f, 1.0f);
                }
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            } else {
                comp.setAbilityCooldownTicks(8);
            }
        }
    }

    private static void fireShulkerBullet(ServerPlayer player, Shulker shulker, ControlInput input) {
        if (!(shulker.level() instanceof ServerLevel sw)) {
            return;
        }
        Vec3 look = Vec3.directionFromRotation(input.pitch(), input.yaw()).normalize();
        LivingEntity locked = MobCombatHelper.findTargetAlongSight(player, shulker, 22.0, 2.4);
        Direction.Axis axis = shulker.getAttachFace() != null ? shulker.getAttachFace().getAxis() : Direction.Axis.Y;
        ShulkerBullet bullet = new ShulkerBullet(sw, shulker, locked, axis);
        bullet.setPos(
                shulker.getX() + look.x * 0.85,
                shulker.getY(0.5) + look.y * 0.85,
                shulker.getZ() + look.z * 0.85
        );
        if (locked == null) {
            bullet.setNoGravity(true);
            bullet.setDeltaMovement(look.scale(0.58));
        }
        sw.addFreshEntity(bullet);
        sw.playSound(null, shulker.blockPosition(), SoundEvents.SHULKER_SHOOT, SoundSource.HOSTILE, 1.1f, 1.0f);
    }
}
