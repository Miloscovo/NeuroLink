package com.neurolink.logic.projection;

import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.MobControlExecutor.ControlInput;
import com.neurolink.logic.MobFirstPersonHandMath;
import com.neurolink.logic.ProjectionMobRegistry.MobProfile;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.GlowSquid;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Squid;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Active abilities for aquatic swimmers, amphibious raiders, and swooping aerial mobs.
 */
public final class AquaticAerialMobAbilities {
    private AquaticAerialMobAbilities() {
    }

    public static void performSquidInkDash(Squid squid, ControlInput input) {
        Vec3 look3d = Vec3.directionFromRotation(input.pitch(), input.yaw()).normalize();
        squid.setDeltaMovement(look3d.scale(0.85));
        squid.hasImpulse = true;
        if (!(squid.level() instanceof ServerLevel sw)) {
            return;
        }
        boolean glow = squid instanceof GlowSquid;
        ParticleOptions particle = glow ? ParticleTypes.GLOW_SQUID_INK : ParticleTypes.SQUID_INK;
        SoundEvent sound = glow ? SoundEvents.GLOW_SQUID_SQUIRT : SoundEvents.SQUID_SQUIRT;
        Vec3 inkOrigin = squid.position().subtract(look3d.scale(0.5));
        sw.sendParticles(particle, inkOrigin.x, inkOrigin.y + 0.3, inkOrigin.z, 18, 0.45, 0.35, 0.45, 0.08);
        sw.playSound(null, squid.blockPosition(), sound, SoundSource.NEUTRAL, 0.95f, 1.0f);

        AABB blindBox = squid.getBoundingBox().inflate(3.5);
        for (Monster hostile : sw.getEntitiesOfClass(Monster.class, blindBox, Entity::isAlive)) {
            hostile.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 40, 0));
        }
    }

    public static void performWaterSurge(
            Mob swimmer,
            ControlInput input,
            double surgeSpeed,
            int bubbleCount,
            SoundEvent sound
    ) {
        Vec3 look3d = Vec3.directionFromRotation(input.pitch(), input.yaw()).normalize();
        swimmer.setDeltaMovement(look3d.scale(surgeSpeed));
        swimmer.hasImpulse = true;
        if (swimmer.level() instanceof ServerLevel sw) {
            sw.sendParticles(ParticleTypes.BUBBLE, swimmer.getX(), swimmer.getY() + 0.25, swimmer.getZ(),
                    bubbleCount, 0.3, 0.22, 0.3, 0.05);
            sw.playSound(null, swimmer.blockPosition(), sound, SoundSource.NEUTRAL, 0.85f, 1.15f);
        }
    }

    public static void performAxolotlPlayDead(PlayerNeuralComponent comp, Axolotl axolotl) {
        axolotl.setPlayingDead(true);
        comp.setAbilityStateTicks(MobTransientStateHandler.AXOLOTL_PLAY_DEAD_TICKS);
        axolotl.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 60, 0));
        if (axolotl.level() instanceof ServerLevel sw) {
            sw.playSound(null, axolotl.blockPosition(), SoundEvents.AXOLOTL_IDLE_WATER,
                    SoundSource.NEUTRAL, 0.9f, 1.0f);
        }
    }

    public static void handleDrownedTridentControl(
            ServerPlayer player,
            PlayerNeuralComponent comp,
            Drowned drowned,
            MobProfile profile,
            ControlInput input
    ) {
        InteractionHand tridentHand = drowned.getMainHandItem().is(Items.TRIDENT) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        ItemStack tridentStack = drowned.getItemInHand(tridentHand);

        if (input.attackPressed() && comp.getAbilityCooldownTicks() <= 0) {
            if (comp.getAbilityStateTicks() > 0) {
                drowned.stopUsingItem();
                drowned.setAggressive(false);
                comp.setAbilityStateTicks(0);
            }
            comp.setAbilityCooldownTicks(14);
            MobCombatHelper.performMeleeStrike(player, drowned, 2.3, 1.3, 0.44, SoundEvents.DROWNED_HURT);
            return;
        }

        int drawTicks = comp.getAbilityStateTicks();
        if (input.abilityHeld()) {
            if (drawTicks == 0 && comp.getAbilityCooldownTicks() > 0) {
                return;
            }
            if (!drowned.isUsingItem() || drowned.getUsedItemHand() != tridentHand) {
                drowned.startUsingItem(tridentHand);
            }
            drowned.setAggressive(true);
            comp.setAbilityStateTicks(Math.min(200, drawTicks + 1));
            return;
        }

        if (drawTicks > 0) {
            drowned.stopUsingItem();
            drowned.setAggressive(false);
            comp.setAbilityStateTicks(0);
            if (drawTicks >= MobFirstPersonHandMath.TRIDENT_FULL_CHARGE_TICKS) {
                performDrownedTrident(drowned, tridentStack, input);
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            }
        }
    }

    private static void performDrownedTrident(Drowned drowned, ItemStack tridentStack, ControlInput input) {
        if (!(drowned.level() instanceof ServerLevel sw)) {
            return;
        }
        drowned.swing(InteractionHand.MAIN_HAND);
        Vec3 look = Vec3.directionFromRotation(input.pitch(), input.yaw()).normalize();
        ThrownTrident trident = new ThrownTrident(sw, drowned, tridentStack.copy());
        trident.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
        trident.setPos(
                drowned.getX() + look.x * 0.6,
                drowned.getEyeY() - 0.1,
                drowned.getZ() + look.z * 0.6
        );
        trident.shoot(look.x, look.y + 0.02, look.z, 2.5f, 0.8f);
        sw.addFreshEntity(trident);
        sw.playSound(null, drowned.blockPosition(), SoundEvents.TRIDENT_THROW,
                SoundSource.HOSTILE, 1.0f, 1.0f);
    }

    public static void performAquaRush(ServerPlayer player, Drowned drowned, ControlInput input) {
        drowned.swing(InteractionHand.MAIN_HAND);
        Vec3 look = drowned.isInWater()
                ? Vec3.directionFromRotation(input.pitch(), input.yaw()).normalize()
                : Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        double speed = drowned.isInWater() ? 0.95 : 0.72;
        double vy = drowned.isInWater() ? look.y * speed : (drowned.onGround() ? 0.24 : Math.max(drowned.getDeltaMovement().y, 0.14));
        drowned.setDeltaMovement(look.x * speed, vy, look.z * speed);
        drowned.hasImpulse = true;

        LivingEntity target = MobCombatHelper.findClosestTargetInReach(player, drowned, 2.2, 1.3);
        if (target != null) {
            drowned.doHurtTarget(target);
            target.push(look.x * 0.45, 0.22, look.z * 0.45);
            target.hasImpulse = true;
        }
        if (drowned.level() instanceof ServerLevel sw) {
            ParticleOptions particle = drowned.isInWater() ? ParticleTypes.BUBBLE : ParticleTypes.SPLASH;
            sw.sendParticles(particle, drowned.getX(), drowned.getEyeY() * 0.5 + drowned.getY() * 0.5, drowned.getZ(),
                    10, 0.35, 0.25, 0.35, 0.05);
            sw.playSound(null, drowned.blockPosition(), SoundEvents.DROWNED_AMBIENT_WATER,
                    SoundSource.HOSTILE, 0.95f, 1.15f);
        }
    }

    public static void performPhantomSwoop(ServerPlayer player, Phantom phantom, ControlInput input) {
        Vec3 look = Vec3.directionFromRotation(input.pitch(), input.yaw()).normalize();
        phantom.setDeltaMovement(look.scale(1.18));
        phantom.hasImpulse = true;

        LivingEntity target = MobCombatHelper.findClosestTargetInReach(player, phantom, 2.5, 1.45);
        if (target != null) {
            phantom.doHurtTarget(target);
            target.push(look.x * 0.55, 0.30, look.z * 0.55);
            target.hasImpulse = true;
        }
        if (phantom.level() instanceof ServerLevel sw) {
            sw.sendParticles(ParticleTypes.CLOUD, phantom.getX(), phantom.getY() + 0.25, phantom.getZ(),
                    8, 0.3, 0.2, 0.3, 0.04);
            sw.playSound(null, phantom.blockPosition(), SoundEvents.PHANTOM_SWOOP,
                    SoundSource.HOSTILE, 1.0f, 1.0f);
        }
    }
}
