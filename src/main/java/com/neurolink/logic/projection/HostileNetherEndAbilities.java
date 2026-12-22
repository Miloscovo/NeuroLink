package com.neurolink.logic.projection;

import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.MobControlExecutor.ControlInput;
import com.neurolink.logic.ProjectionMobRegistry.MobProfile;
import com.neurolink.mixin.BlazeEntityAccessor;
import com.neurolink.mixin.ShulkerEntityAccessor;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.BlazeEntity;
import net.minecraft.entity.mob.GhastEntity;
import net.minecraft.entity.mob.ShulkerEntity;
import net.minecraft.entity.mob.WitherSkeletonEntity;
import net.minecraft.entity.projectile.FireballEntity;
import net.minecraft.entity.projectile.ShulkerBulletEntity;
import net.minecraft.entity.projectile.SmallFireballEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/**
 * Active abilities for Nether and End hostile mobs (Blaze, Ghast, Wither Skeleton, and Shulker).
 */
public final class HostileNetherEndAbilities {
    private HostileNetherEndAbilities() {
    }

    public static void handleBlazeAbility(
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            BlazeEntity blaze,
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
            LivingEntity hit = MobCombatHelper.performMeleeStrikeAndReturn(player, blaze, 2.2, 1.3, 0.40, SoundEvents.ENTITY_BLAZE_SHOOT);
            if (hit != null) {
                hit.setOnFireFor(4);
            }
        }
    }

    private static void spawnBlazeFireball(BlazeEntity blaze, ControlInput input) {
        if (!(blaze.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        Vec3d look = Vec3d.fromPolar(input.pitch(), input.yaw()).normalize();
        SmallFireballEntity fireball = new SmallFireballEntity(sw, blaze, look.x, look.y, look.z);
        fireball.setPosition(
                blaze.getX() + look.x * 0.75,
                blaze.getEyeY() - 0.1,
                blaze.getZ() + look.z * 0.75
        );
        fireball.powerX = look.x * 0.1;
        fireball.powerY = look.y * 0.1;
        fireball.powerZ = look.z * 0.1;
        fireball.setVelocity(look.multiply(1.15));
        sw.spawnEntity(fireball);
        sw.playSound(null, blaze.getBlockPos(), SoundEvents.ENTITY_BLAZE_SHOOT,
                SoundCategory.HOSTILE, 1.0f, 0.9f + sw.random.nextFloat() * 0.2f);
    }

    public static void handleGhastAbility(
            PlayerNeuralComponent comp,
            GhastEntity ghast,
            MobProfile profile,
            ControlInput input
    ) {
        int remaining = comp.getAbilityStateTicks();
        if (remaining > 0) {
            int next = remaining - 1;
            comp.setAbilityStateTicks(next);
            ghast.setShooting(next > 0);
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
            ghast.setShooting(true);
            if (ghast.getWorld() instanceof ServerWorld sw) {
                sw.playSound(null, ghast.getBlockPos(), SoundEvents.ENTITY_GHAST_WARN,
                        SoundCategory.HOSTILE, 1.4f, 1.0f);
            }
        } else if (input.attackPressed()) {
            comp.setAbilityCooldownTicks(30);
            spawnGhastFireball(ghast, input, 1.05, 1.0);
        }
    }

    private static void spawnGhastFireball(GhastEntity ghast, ControlInput input, double speed, double accelScale) {
        if (!(ghast.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        Vec3d look = Vec3d.fromPolar(input.pitch(), input.yaw()).normalize();
        Vec3d center = new Vec3d(ghast.getX(), ghast.getBodyY(0.5), ghast.getZ());
        Vec3d desired = center.add(look.multiply(3.6));
        BlockHitResult hit = sw.raycast(new RaycastContext(
                center, desired, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, ghast
        ));
        Vec3d spawnPos = hit.getType() == HitResult.Type.MISS ? desired : hit.getPos().subtract(look.multiply(0.35));

        FireballEntity fireball = new FireballEntity(sw, ghast, look.x, look.y, look.z, 1);
        fireball.setPosition(spawnPos.x, spawnPos.y, spawnPos.z);
        fireball.powerX = look.x * 0.1 * accelScale;
        fireball.powerY = look.y * 0.1 * accelScale;
        fireball.powerZ = look.z * 0.1 * accelScale;
        fireball.setVelocity(look.multiply(speed));
        sw.spawnEntity(fireball);
        sw.playSound(null, ghast.getBlockPos(), SoundEvents.ENTITY_GHAST_SHOOT,
                SoundCategory.HOSTILE, 1.5f, 1.0f);
    }

    public static void performWitherCleave(
            ServerPlayerEntity player,
            WitherSkeletonEntity witherSkeleton,
            ControlInput input
    ) {
        witherSkeleton.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        witherSkeleton.setVelocity(look.x * 0.80, witherSkeleton.isOnGround() ? 0.24 : witherSkeleton.getVelocity().y, look.z * 0.80);
        witherSkeleton.velocityDirty = true;

        if (!(witherSkeleton.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        Vec3d sweepCenter = witherSkeleton.getEyePos().add(look.multiply(1.8));
        Box cleaveBox = new Box(sweepCenter, sweepCenter).expand(1.65);
        for (LivingEntity target : sw.getEntitiesByClass(LivingEntity.class, cleaveBox,
                e -> MobCombatHelper.isValidCombatTarget(player, witherSkeleton, e))) {
            witherSkeleton.tryAttack(target);
            target.addVelocity(look.x * 0.52, 0.22, look.z * 0.52);
            target.velocityDirty = true;
        }
        sw.spawnParticles(ParticleTypes.SMOKE, sweepCenter.x, sweepCenter.y - 0.3, sweepCenter.z,
                14, 0.55, 0.35, 0.55, 0.04);
        sw.playSound(null, witherSkeleton.getBlockPos(), SoundEvents.ENTITY_WITHER_SKELETON_AMBIENT,
                SoundCategory.HOSTILE, 1.0f, 0.9f);
    }

    public static void handleShulkerAbility(
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            ShulkerEntity shulker,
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
                player.requestTeleport(shulker.getX(), shulker.getY(), shulker.getZ());
                if (shulker.getWorld() instanceof ServerWorld sw) {
                    sw.spawnParticles(ParticleTypes.PORTAL, shulker.getX(), shulker.getBodyY(0.5), shulker.getZ(),
                            18, 0.45, 0.45, 0.45, 0.1);
                    sw.playSound(null, shulker.getBlockPos(), SoundEvents.ENTITY_SHULKER_TELEPORT, SoundCategory.HOSTILE, 1.0f, 1.0f);
                }
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            } else {
                comp.setAbilityCooldownTicks(8);
            }
        }
    }

    private static void fireShulkerBullet(ServerPlayerEntity player, ShulkerEntity shulker, ControlInput input) {
        if (!(shulker.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        Vec3d look = Vec3d.fromPolar(input.pitch(), input.yaw()).normalize();
        LivingEntity locked = MobCombatHelper.findTargetAlongSight(player, shulker, 22.0, 2.4);
        Direction.Axis axis = shulker.getAttachedFace() != null ? shulker.getAttachedFace().getAxis() : Direction.Axis.Y;
        ShulkerBulletEntity bullet = new ShulkerBulletEntity(sw, shulker, locked, axis);
        bullet.setPosition(
                shulker.getX() + look.x * 0.85,
                shulker.getBodyY(0.5) + look.y * 0.85,
                shulker.getZ() + look.z * 0.85
        );
        if (locked == null) {
            bullet.setNoGravity(true);
            bullet.setVelocity(look.multiply(0.58));
        }
        sw.spawnEntity(bullet);
        sw.playSound(null, shulker.getBlockPos(), SoundEvents.ENTITY_SHULKER_SHOOT, SoundCategory.HOSTILE, 1.1f, 1.0f);
    }
}
