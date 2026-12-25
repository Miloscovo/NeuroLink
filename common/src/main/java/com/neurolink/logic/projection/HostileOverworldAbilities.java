package com.neurolink.logic.projection;

import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.MobControlExecutor;
import com.neurolink.logic.MobControlExecutor.ControlInput;
import com.neurolink.logic.MobFirstPersonHandMath;
import com.neurolink.logic.NeuralProjectionManager;
import com.neurolink.mixin.CreeperEntityAccessor;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.CrossbowAttackMob;
import net.minecraft.world.entity.monster.MagmaCube;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.Stray;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Active abilities for creeper detonation, ranged bow/crossbow users, and slime/magma cube crushes.
 */
public final class HostileOverworldAbilities {
    private HostileOverworldAbilities() {
    }

    public static void handleSkeletonBowControl(
            ServerPlayer player,
            PlayerNeuralComponent comp,
            AbstractSkeleton skeleton,
            ControlInput input
    ) {
        InteractionHand bowHand = skeleton.getMainHandItem().getItem() instanceof BowItem ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;

        if (input.attackPressed() && comp.getAbilityCooldownTicks() <= 0) {
            if (comp.getAbilityStateTicks() > 0) {
                skeleton.stopUsingItem();
                skeleton.setAggressive(false);
                comp.setAbilityStateTicks(0);
            }
            comp.setAbilityCooldownTicks(14);
            MobCombatHelper.performMeleeStrike(player, skeleton, 2.1, 1.25, 0.48, SoundEvents.SKELETON_HURT);
            return;
        }

        int drawTicks = comp.getAbilityStateTicks();
        if (input.abilityHeld()) {
            if (drawTicks == 0 && comp.getAbilityCooldownTicks() > 0) {
                return;
            }
            if (!skeleton.isUsingItem() || skeleton.getUsedItemHand() != bowHand) {
                skeleton.startUsingItem(bowHand);
            }
            skeleton.setAggressive(true);
            comp.setAbilityStateTicks(Math.min(200, drawTicks + 1));
            return;
        }

        if (drawTicks > 0) {
            float pull = MobFirstPersonHandMath.computeBowPullProgress(drawTicks, 0.0f);
            skeleton.stopUsingItem();
            skeleton.setAggressive(false);
            comp.setAbilityStateTicks(0);
            if (pull >= MobFirstPersonHandMath.BOW_MIN_RELEASE_PROGRESS) {
                performSkeletonBowShot(skeleton, input, pull);
                comp.setAbilityCooldownTicks(7);
            }
        }
    }

    private static void performSkeletonBowShot(
            AbstractSkeleton skeleton,
            ControlInput input,
            float pullProgress
    ) {
        if (!(skeleton.level() instanceof ServerLevel sw)) {
            return;
        }
        skeleton.swing(InteractionHand.MAIN_HAND);
        Vec3 look = Vec3.directionFromRotation(input.pitch(), input.yaw()).normalize();
        Arrow arrow = new Arrow(sw, skeleton);
        arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
        arrow.setBaseDamage(MobFirstPersonHandMath.computeBowArrowDamage(pullProgress));
        arrow.setCritArrow(pullProgress >= 1.0f);
        if (skeleton instanceof Stray) {
            arrow.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 600, 0));
        }
        arrow.setPos(
                skeleton.getX() + look.x * 0.6,
                skeleton.getEyeY() - 0.1,
                skeleton.getZ() + look.z * 0.6
        );
        float speed = MobFirstPersonHandMath.computeBowArrowSpeed(pullProgress);
        arrow.shoot(look.x, look.y + 0.03, look.z, speed, 1.0f);
        sw.addFreshEntity(arrow);
        float pitch = 1.0f / (sw.getRandom().nextFloat() * 0.4f + 1.2f) + pullProgress * 0.5f;
        sw.playSound(null, skeleton.blockPosition(), SoundEvents.SKELETON_SHOOT,
                SoundSource.HOSTILE, 1.0f, pitch);
    }

    public static void handleCrossbowUserControl(
            ServerPlayer player,
            PlayerNeuralComponent comp,
            Mob mob,
            CrossbowAttackMob shooter,
            SoundEvent meleeHurtSound,
            ControlInput input
    ) {
        InteractionHand crossbowHand = mob.getMainHandItem().getItem() instanceof CrossbowItem
                ? InteractionHand.MAIN_HAND
                : InteractionHand.OFF_HAND;
        ItemStack crossbowStack = mob.getItemInHand(crossbowHand);
        int pullTime = Math.max(10, CrossbowItem.getChargeDuration(crossbowStack));

        if (input.attackPressed() && comp.getAbilityCooldownTicks() <= 0) {
            if (comp.getAbilityStateTicks() > 0) {
                mob.stopUsingItem();
                shooter.setChargingCrossbow(false);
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
            if (!mob.isUsingItem() || mob.getUsedItemHand() != crossbowHand) {
                mob.startUsingItem(crossbowHand);
            }
            shooter.setChargingCrossbow(true);
            if (mob.level() instanceof ServerLevel sw) {
                if (drawTicks == 0) {
                    sw.playSound(null, mob.blockPosition(), SoundEvents.CROSSBOW_LOADING_START,
                            SoundSource.HOSTILE, 0.9f, 1.0f);
                } else if (drawTicks == pullTime / 2) {
                    sw.playSound(null, mob.blockPosition(), SoundEvents.CROSSBOW_LOADING_MIDDLE,
                            SoundSource.HOSTILE, 0.9f, 1.0f);
                } else if (drawTicks == pullTime) {
                    sw.playSound(null, mob.blockPosition(), SoundEvents.CROSSBOW_LOADING_END,
                            SoundSource.HOSTILE, 1.0f, 1.0f);
                }
            }
            comp.setAbilityStateTicks(Math.min(200, drawTicks + 1));
            return;
        }

        if (drawTicks > 0) {
            float pull = MobFirstPersonHandMath.computeCrossbowPullProgress(drawTicks, 0.0f, pullTime);
            mob.stopUsingItem();
            shooter.setChargingCrossbow(false);
            comp.setAbilityStateTicks(0);
            if (pull >= MobFirstPersonHandMath.CROSSBOW_MIN_RELEASE_PROGRESS) {
                performCrossbowBoltShot(mob, input, pull);
                comp.setAbilityCooldownTicks(8);
            }
        }
    }

    private static void performCrossbowBoltShot(
            Mob mob,
            ControlInput input,
            float pullProgress
    ) {
        if (!(mob.level() instanceof ServerLevel sw)) {
            return;
        }
        mob.swing(InteractionHand.MAIN_HAND);
        Vec3 look = Vec3.directionFromRotation(input.pitch(), input.yaw()).normalize();
        Arrow bolt = new Arrow(sw, mob);
        bolt.pickup = AbstractArrow.Pickup.DISALLOWED;
        bolt.setBaseDamage(MobFirstPersonHandMath.computeCrossbowArrowDamage(pullProgress));
        bolt.setCritArrow(pullProgress >= 1.0f);
        bolt.setPos(
                mob.getX() + look.x * 0.65,
                mob.getEyeY() - 0.1,
                mob.getZ() + look.z * 0.65
        );
        bolt.shoot(look.x, look.y + 0.02, look.z, MobFirstPersonHandMath.computeCrossbowArrowSpeed(pullProgress), 0.75f);
        sw.addFreshEntity(bolt);
        sw.playSound(null, mob.blockPosition(), SoundEvents.CROSSBOW_SHOOT,
                SoundSource.HOSTILE, 1.0f, 1.0f);
    }

    public static void performSlimeCrush(
            ServerPlayer player,
            Slime slime,
            double reach,
            double boxHalf,
            boolean heavyAoe
    ) {
        if (!(slime.level() instanceof ServerLevel sw)) {
            return;
        }
        int size = Mth.clamp(slime.getSize(), 1, 4);
        float dmg = (slime instanceof MagmaCube ? (size + 2.0f) : Math.max(1.5f, size + 1.0f)) * (heavyAoe ? 1.35f : 1.0f);
        Vec3 look = Vec3.directionFromRotation(0.0f, slime.getYRot()).normalize();

        if (heavyAoe) {
            AABB aoeBox = slime.getBoundingBox().inflate(0.9 + size * 0.35);
            for (LivingEntity target : sw.getEntitiesOfClass(LivingEntity.class, aoeBox,
                    e -> MobCombatHelper.isValidCombatTarget(player, slime, e))) {
                target.hurt(slime.damageSources().mobAttack(slime), dmg);
                Vec3 push = target.position().subtract(slime.position());
                Vec3 dir = push.lengthSqr() > 1.0E-4 ? push.normalize() : look;
                target.push(dir.x * (0.42 + size * 0.08), 0.28 + size * 0.04, dir.z * (0.42 + size * 0.08));
                target.hasImpulse = true;
            }
        } else {
            LivingEntity target = MobCombatHelper.findClosestTargetInReach(player, slime, reach, boxHalf);
            if (target != null) {
                target.hurt(slime.damageSources().mobAttack(slime), dmg);
                target.push(look.x * (0.35 + size * 0.06), 0.22, look.z * (0.35 + size * 0.06));
                target.hasImpulse = true;
            }
        }

        boolean magma = slime instanceof MagmaCube;
        SoundEvent sound = magma ? SoundEvents.MAGMA_CUBE_SQUISH : SoundEvents.SLIME_ATTACK;
        ParticleOptions particle = magma ? ParticleTypes.FLAME : ParticleTypes.ITEM_SLIME;
        sw.playSound(null, slime.blockPosition(), sound, SoundSource.HOSTILE, 0.95f, 1.0f);
        sw.sendParticles(particle, slime.getX(), slime.getY() + 0.25, slime.getZ(),
                heavyAoe ? 12 : 6, 0.35 + size * 0.1, 0.15, 0.35 + size * 0.1, 0.04);
    }

    public static void performSlimeHeavyStomp(ServerPlayer player, Slime slime, ControlInput input) {
        int size = Mth.clamp(slime.getSize(), 1, 4);
        Vec3 look = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        double boost = 0.56 + size * 0.08;
        slime.setDeltaMovement(look.x * boost, slime.onGround() || slime.isInLava() ? 0.52 + size * 0.06 : slime.getDeltaMovement().y, look.z * boost);
        slime.targetSquish = 1.0f;
        slime.hasImpulse = true;
        performSlimeCrush(player, slime, 2.0, 1.2, true);
    }

    public static void tickCreeper(ServerPlayer player, PlayerNeuralComponent comp, Creeper creeper, ControlInput input) {
        CreeperEntityAccessor accessor = (CreeperEntityAccessor) creeper;
        if (input.abilityHeld()) {
            int charge = comp.getCreeperChargeTicks() + 1;
            comp.setCreeperChargeTicks(charge);
            creeper.setSwellDir(1);
            accessor.neurolink$setCurrentFuseTime(Math.min(charge, MobControlExecutor.CREEPER_CHARGE_MAX_TICKS - 1));
            accessor.neurolink$setLastFuseTime(Math.max(0, charge - 1));
            if (charge == 1) {
                creeper.playSound(SoundEvents.CREEPER_PRIMED, 1.0f, 0.5f);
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
            creeper.setSwellDir(-1);
            accessor.neurolink$setCurrentFuseTime(0);
            accessor.neurolink$setLastFuseTime(0);
        }
    }
}
