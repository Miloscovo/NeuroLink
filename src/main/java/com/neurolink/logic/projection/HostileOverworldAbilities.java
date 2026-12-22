package com.neurolink.logic.projection;

import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.MobControlExecutor;
import com.neurolink.logic.MobControlExecutor.ControlInput;
import com.neurolink.logic.MobFirstPersonHandMath;
import com.neurolink.logic.NeuralProjectionManager;
import com.neurolink.mixin.CreeperEntityAccessor;
import net.minecraft.entity.CrossbowUser;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.AbstractSkeletonEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.MagmaCubeEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.mob.StrayEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.item.BowItem;
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Active abilities for creeper detonation, ranged bow/crossbow users, and slime/magma cube crushes.
 */
public final class HostileOverworldAbilities {
    private HostileOverworldAbilities() {
    }

    public static void handleSkeletonBowControl(
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            AbstractSkeletonEntity skeleton,
            ControlInput input
    ) {
        Hand bowHand = skeleton.getMainHandStack().getItem() instanceof BowItem ? Hand.MAIN_HAND : Hand.OFF_HAND;

        if (input.attackPressed() && comp.getAbilityCooldownTicks() <= 0) {
            if (comp.getAbilityStateTicks() > 0) {
                skeleton.clearActiveItem();
                skeleton.setAttacking(false);
                comp.setAbilityStateTicks(0);
            }
            comp.setAbilityCooldownTicks(14);
            MobCombatHelper.performMeleeStrike(player, skeleton, 2.1, 1.25, 0.48, SoundEvents.ENTITY_SKELETON_HURT);
            return;
        }

        int drawTicks = comp.getAbilityStateTicks();
        if (input.abilityHeld()) {
            if (drawTicks == 0 && comp.getAbilityCooldownTicks() > 0) {
                return;
            }
            if (!skeleton.isUsingItem() || skeleton.getActiveHand() != bowHand) {
                skeleton.setCurrentHand(bowHand);
            }
            skeleton.setAttacking(true);
            comp.setAbilityStateTicks(Math.min(200, drawTicks + 1));
            return;
        }

        if (drawTicks > 0) {
            float pull = MobFirstPersonHandMath.computeBowPullProgress(drawTicks, 0.0f);
            skeleton.clearActiveItem();
            skeleton.setAttacking(false);
            comp.setAbilityStateTicks(0);
            if (pull >= MobFirstPersonHandMath.BOW_MIN_RELEASE_PROGRESS) {
                performSkeletonBowShot(skeleton, input, pull);
                comp.setAbilityCooldownTicks(7);
            }
        }
    }

    private static void performSkeletonBowShot(
            AbstractSkeletonEntity skeleton,
            ControlInput input,
            float pullProgress
    ) {
        if (!(skeleton.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        skeleton.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(input.pitch(), input.yaw()).normalize();
        ArrowEntity arrow = new ArrowEntity(sw, skeleton);
        arrow.pickupType = PersistentProjectileEntity.PickupPermission.DISALLOWED;
        arrow.setDamage(MobFirstPersonHandMath.computeBowArrowDamage(pullProgress));
        arrow.setCritical(pullProgress >= 1.0f);
        if (skeleton instanceof StrayEntity) {
            arrow.addEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 600, 0));
        }
        arrow.setPosition(
                skeleton.getX() + look.x * 0.6,
                skeleton.getEyeY() - 0.1,
                skeleton.getZ() + look.z * 0.6
        );
        float speed = MobFirstPersonHandMath.computeBowArrowSpeed(pullProgress);
        arrow.setVelocity(look.x, look.y + 0.03, look.z, speed, 1.0f);
        sw.spawnEntity(arrow);
        float pitch = 1.0f / (sw.getRandom().nextFloat() * 0.4f + 1.2f) + pullProgress * 0.5f;
        sw.playSound(null, skeleton.getBlockPos(), SoundEvents.ENTITY_SKELETON_SHOOT,
                SoundCategory.HOSTILE, 1.0f, pitch);
    }

    public static void handleCrossbowUserControl(
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            MobEntity mob,
            CrossbowUser shooter,
            SoundEvent meleeHurtSound,
            ControlInput input
    ) {
        Hand crossbowHand = mob.getMainHandStack().getItem() instanceof CrossbowItem
                ? Hand.MAIN_HAND
                : Hand.OFF_HAND;
        ItemStack crossbowStack = mob.getStackInHand(crossbowHand);
        int pullTime = Math.max(10, CrossbowItem.getPullTime(crossbowStack));

        if (input.attackPressed() && comp.getAbilityCooldownTicks() <= 0) {
            if (comp.getAbilityStateTicks() > 0) {
                mob.clearActiveItem();
                shooter.setCharging(false);
                comp.setAbilityStateTicks(0);
            }
            comp.setAbilityCooldownTicks(14);
            MobCombatHelper.performMeleeStrike(player, mob, 2.1, 1.25, 0.42, meleeHurtSound);
            return;
        }

        int drawTicks = comp.getAbilityStateTicks();
        if (input.abilityHeld()) {
            if (drawTicks == 0 && comp.getAbilityCooldownTicks() > 0) {
                return;
            }
            if (!mob.isUsingItem() || mob.getActiveHand() != crossbowHand) {
                mob.setCurrentHand(crossbowHand);
            }
            shooter.setCharging(true);
            if (mob.getWorld() instanceof ServerWorld sw) {
                if (drawTicks == 0) {
                    sw.playSound(null, mob.getBlockPos(), SoundEvents.ITEM_CROSSBOW_LOADING_START,
                            SoundCategory.HOSTILE, 0.9f, 1.0f);
                } else if (drawTicks == pullTime / 2) {
                    sw.playSound(null, mob.getBlockPos(), SoundEvents.ITEM_CROSSBOW_LOADING_MIDDLE,
                            SoundCategory.HOSTILE, 0.9f, 1.0f);
                } else if (drawTicks == pullTime) {
                    sw.playSound(null, mob.getBlockPos(), SoundEvents.ITEM_CROSSBOW_LOADING_END,
                            SoundCategory.HOSTILE, 1.0f, 1.0f);
                }
            }
            comp.setAbilityStateTicks(Math.min(200, drawTicks + 1));
            return;
        }

        if (drawTicks > 0) {
            float pull = MobFirstPersonHandMath.computeCrossbowPullProgress(drawTicks, 0.0f, pullTime);
            mob.clearActiveItem();
            shooter.setCharging(false);
            comp.setAbilityStateTicks(0);
            if (pull >= MobFirstPersonHandMath.CROSSBOW_MIN_RELEASE_PROGRESS) {
                performCrossbowBoltShot(mob, input, pull);
                comp.setAbilityCooldownTicks(8);
            }
        }
    }

    private static void performCrossbowBoltShot(
            MobEntity mob,
            ControlInput input,
            float pullProgress
    ) {
        if (!(mob.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        mob.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(input.pitch(), input.yaw()).normalize();
        ArrowEntity bolt = new ArrowEntity(sw, mob);
        bolt.pickupType = PersistentProjectileEntity.PickupPermission.DISALLOWED;
        bolt.setDamage(MobFirstPersonHandMath.computeCrossbowArrowDamage(pullProgress));
        bolt.setCritical(pullProgress >= 1.0f);
        bolt.setPosition(
                mob.getX() + look.x * 0.65,
                mob.getEyeY() - 0.1,
                mob.getZ() + look.z * 0.65
        );
        bolt.setVelocity(look.x, look.y + 0.02, look.z, MobFirstPersonHandMath.computeCrossbowArrowSpeed(pullProgress), 0.75f);
        sw.spawnEntity(bolt);
        sw.playSound(null, mob.getBlockPos(), SoundEvents.ITEM_CROSSBOW_SHOOT,
                SoundCategory.HOSTILE, 1.0f, 1.0f);
    }

    public static void performSlimeCrush(
            ServerPlayerEntity player,
            SlimeEntity slime,
            double reach,
            double boxHalf,
            boolean heavyAoe
    ) {
        if (!(slime.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        int size = MathHelper.clamp(slime.getSize(), 1, 4);
        float dmg = (slime instanceof MagmaCubeEntity ? (size + 2.0f) : Math.max(1.5f, size + 1.0f)) * (heavyAoe ? 1.35f : 1.0f);
        Vec3d look = Vec3d.fromPolar(0.0f, slime.getYaw()).normalize();

        if (heavyAoe) {
            Box aoeBox = slime.getBoundingBox().expand(0.9 + size * 0.35);
            for (LivingEntity target : sw.getEntitiesByClass(LivingEntity.class, aoeBox,
                    e -> MobCombatHelper.isValidCombatTarget(player, slime, e))) {
                target.damage(slime.getDamageSources().mobAttack(slime), dmg);
                Vec3d push = target.getPos().subtract(slime.getPos());
                Vec3d dir = push.lengthSquared() > 1.0E-4 ? push.normalize() : look;
                target.addVelocity(dir.x * (0.42 + size * 0.08), 0.28 + size * 0.04, dir.z * (0.42 + size * 0.08));
                target.velocityDirty = true;
            }
        } else {
            LivingEntity target = MobCombatHelper.findClosestTargetInReach(player, slime, reach, boxHalf);
            if (target != null) {
                target.damage(slime.getDamageSources().mobAttack(slime), dmg);
                target.addVelocity(look.x * (0.35 + size * 0.06), 0.22, look.z * (0.35 + size * 0.06));
                target.velocityDirty = true;
            }
        }

        boolean magma = slime instanceof MagmaCubeEntity;
        SoundEvent sound = magma ? SoundEvents.ENTITY_MAGMA_CUBE_SQUISH : SoundEvents.ENTITY_SLIME_ATTACK;
        ParticleEffect particle = magma ? ParticleTypes.FLAME : ParticleTypes.ITEM_SLIME;
        sw.playSound(null, slime.getBlockPos(), sound, SoundCategory.HOSTILE, 0.95f, 1.0f);
        sw.spawnParticles(particle, slime.getX(), slime.getY() + 0.25, slime.getZ(),
                heavyAoe ? 12 : 6, 0.35 + size * 0.1, 0.15, 0.35 + size * 0.1, 0.04);
    }

    public static void performSlimeHeavyStomp(ServerPlayerEntity player, SlimeEntity slime, ControlInput input) {
        int size = MathHelper.clamp(slime.getSize(), 1, 4);
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        double boost = 0.56 + size * 0.08;
        slime.setVelocity(look.x * boost, slime.isOnGround() || slime.isInLava() ? 0.52 + size * 0.06 : slime.getVelocity().y, look.z * boost);
        slime.targetStretch = 1.0f;
        slime.velocityDirty = true;
        performSlimeCrush(player, slime, 2.0, 1.2, true);
    }

    public static void tickCreeper(ServerPlayerEntity player, PlayerNeuralComponent comp, CreeperEntity creeper, ControlInput input) {
        CreeperEntityAccessor accessor = (CreeperEntityAccessor) creeper;
        if (input.abilityHeld()) {
            int charge = comp.getCreeperChargeTicks() + 1;
            comp.setCreeperChargeTicks(charge);
            creeper.setFuseSpeed(1);
            accessor.neurolink$setCurrentFuseTime(Math.min(charge, MobControlExecutor.CREEPER_CHARGE_MAX_TICKS - 1));
            accessor.neurolink$setLastFuseTime(Math.max(0, charge - 1));
            if (charge == 1) {
                creeper.playSound(SoundEvents.ENTITY_CREEPER_PRIMED, 1.0f, 0.5f);
            }
            if (charge >= MobControlExecutor.CREEPER_CHARGE_MAX_TICKS) {
                comp.setCreeperChargeTicks(0);
                accessor.neurolink$explode();
                NeuralProjectionManager.disconnectProjection(player, true);
            }
        } else {
            if (comp.getCreeperChargeTicks() > 0) {
                comp.setCreeperChargeTicks(0);
            }
            creeper.setFuseSpeed(-1);
            accessor.neurolink$setCurrentFuseTime(0);
            accessor.neurolink$setLastFuseTime(0);
        }
    }
}
