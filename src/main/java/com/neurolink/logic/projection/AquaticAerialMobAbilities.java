package com.neurolink.logic.projection;

import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.MobControlExecutor.ControlInput;
import com.neurolink.logic.MobFirstPersonHandMath;
import com.neurolink.logic.ProjectionMobRegistry.MobProfile;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.DrownedEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PhantomEntity;
import net.minecraft.entity.passive.AxolotlEntity;
import net.minecraft.entity.passive.GlowSquidEntity;
import net.minecraft.entity.passive.SquidEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.entity.projectile.TridentEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

/**
 * Active abilities for aquatic swimmers, amphibious raiders, and swooping aerial mobs.
 */
public final class AquaticAerialMobAbilities {
    private AquaticAerialMobAbilities() {
    }

    public static void performSquidInkDash(SquidEntity squid, ControlInput input) {
        Vec3d look3d = Vec3d.fromPolar(input.pitch(), input.yaw()).normalize();
        squid.setVelocity(look3d.multiply(0.85));
        squid.velocityDirty = true;
        if (!(squid.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        boolean glow = squid instanceof GlowSquidEntity;
        ParticleEffect particle = glow ? ParticleTypes.GLOW_SQUID_INK : ParticleTypes.SQUID_INK;
        SoundEvent sound = glow ? SoundEvents.ENTITY_GLOW_SQUID_SQUIRT : SoundEvents.ENTITY_SQUID_SQUIRT;
        Vec3d inkOrigin = squid.getPos().subtract(look3d.multiply(0.5));
        sw.spawnParticles(particle, inkOrigin.x, inkOrigin.y + 0.3, inkOrigin.z, 18, 0.45, 0.35, 0.45, 0.08);
        sw.playSound(null, squid.getBlockPos(), sound, SoundCategory.NEUTRAL, 0.95f, 1.0f);

        Box blindBox = squid.getBoundingBox().expand(3.5);
        for (HostileEntity hostile : sw.getEntitiesByClass(HostileEntity.class, blindBox, Entity::isAlive)) {
            hostile.addStatusEffect(new StatusEffectInstance(StatusEffects.BLINDNESS, 40, 0));
        }
    }

    public static void performWaterSurge(
            MobEntity swimmer,
            ControlInput input,
            double surgeSpeed,
            int bubbleCount,
            SoundEvent sound
    ) {
        Vec3d look3d = Vec3d.fromPolar(input.pitch(), input.yaw()).normalize();
        swimmer.setVelocity(look3d.multiply(surgeSpeed));
        swimmer.velocityDirty = true;
        if (swimmer.getWorld() instanceof ServerWorld sw) {
            sw.spawnParticles(ParticleTypes.BUBBLE, swimmer.getX(), swimmer.getY() + 0.25, swimmer.getZ(),
                    bubbleCount, 0.3, 0.22, 0.3, 0.05);
            sw.playSound(null, swimmer.getBlockPos(), sound, SoundCategory.NEUTRAL, 0.85f, 1.15f);
        }
    }

    public static void performAxolotlPlayDead(PlayerNeuralComponent comp, AxolotlEntity axolotl) {
        axolotl.setPlayingDead(true);
        comp.setAbilityStateTicks(MobTransientStateHandler.AXOLOTL_PLAY_DEAD_TICKS);
        axolotl.addStatusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, 60, 0));
        if (axolotl.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, axolotl.getBlockPos(), SoundEvents.ENTITY_AXOLOTL_IDLE_WATER,
                    SoundCategory.NEUTRAL, 0.9f, 1.0f);
        }
    }

    public static void handleDrownedTridentControl(
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            DrownedEntity drowned,
            MobProfile profile,
            ControlInput input
    ) {
        Hand tridentHand = drowned.getMainHandStack().isOf(Items.TRIDENT) ? Hand.MAIN_HAND : Hand.OFF_HAND;
        ItemStack tridentStack = drowned.getStackInHand(tridentHand);

        if (input.attackPressed() && comp.getAbilityCooldownTicks() <= 0) {
            if (comp.getAbilityStateTicks() > 0) {
                drowned.clearActiveItem();
                drowned.setAttacking(false);
                comp.setAbilityStateTicks(0);
            }
            comp.setAbilityCooldownTicks(14);
            MobCombatHelper.performMeleeStrike(player, drowned, 2.3, 1.3, 0.44, SoundEvents.ENTITY_DROWNED_HURT);
            return;
        }

        int drawTicks = comp.getAbilityStateTicks();
        if (input.abilityHeld()) {
            if (drawTicks == 0 && comp.getAbilityCooldownTicks() > 0) {
                return;
            }
            if (!drowned.isUsingItem() || drowned.getActiveHand() != tridentHand) {
                drowned.setCurrentHand(tridentHand);
            }
            drowned.setAttacking(true);
            comp.setAbilityStateTicks(Math.min(200, drawTicks + 1));
            return;
        }

        if (drawTicks > 0) {
            drowned.clearActiveItem();
            drowned.setAttacking(false);
            comp.setAbilityStateTicks(0);
            if (drawTicks >= MobFirstPersonHandMath.TRIDENT_FULL_CHARGE_TICKS) {
                performDrownedTrident(drowned, tridentStack, input);
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            }
        }
    }

    private static void performDrownedTrident(DrownedEntity drowned, ItemStack tridentStack, ControlInput input) {
        if (!(drowned.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        drowned.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(input.pitch(), input.yaw()).normalize();
        TridentEntity trident = new TridentEntity(sw, drowned, tridentStack.copy());
        trident.pickupType = PersistentProjectileEntity.PickupPermission.CREATIVE_ONLY;
        trident.setPosition(
                drowned.getX() + look.x * 0.6,
                drowned.getEyeY() - 0.1,
                drowned.getZ() + look.z * 0.6
        );
        trident.setVelocity(look.x, look.y + 0.02, look.z, 2.5f, 0.8f);
        sw.spawnEntity(trident);
        sw.playSound(null, drowned.getBlockPos(), SoundEvents.ITEM_TRIDENT_THROW,
                SoundCategory.HOSTILE, 1.0f, 1.0f);
    }

    public static void performAquaRush(ServerPlayerEntity player, DrownedEntity drowned, ControlInput input) {
        drowned.swingHand(Hand.MAIN_HAND);
        Vec3d look = drowned.isTouchingWater()
                ? Vec3d.fromPolar(input.pitch(), input.yaw()).normalize()
                : Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        double speed = drowned.isTouchingWater() ? 0.95 : 0.72;
        double vy = drowned.isTouchingWater() ? look.y * speed : (drowned.isOnGround() ? 0.24 : Math.max(drowned.getVelocity().y, 0.14));
        drowned.setVelocity(look.x * speed, vy, look.z * speed);
        drowned.velocityDirty = true;

        LivingEntity target = MobCombatHelper.findClosestTargetInReach(player, drowned, 2.2, 1.3);
        if (target != null) {
            drowned.tryAttack(target);
            target.addVelocity(look.x * 0.45, 0.22, look.z * 0.45);
            target.velocityDirty = true;
        }
        if (drowned.getWorld() instanceof ServerWorld sw) {
            ParticleEffect particle = drowned.isTouchingWater() ? ParticleTypes.BUBBLE : ParticleTypes.SPLASH;
            sw.spawnParticles(particle, drowned.getX(), drowned.getEyeY() * 0.5 + drowned.getY() * 0.5, drowned.getZ(),
                    10, 0.35, 0.25, 0.35, 0.05);
            sw.playSound(null, drowned.getBlockPos(), SoundEvents.ENTITY_DROWNED_AMBIENT_WATER,
                    SoundCategory.HOSTILE, 0.95f, 1.15f);
        }
    }

    public static void performPhantomSwoop(ServerPlayerEntity player, PhantomEntity phantom, ControlInput input) {
        Vec3d look = Vec3d.fromPolar(input.pitch(), input.yaw()).normalize();
        phantom.setVelocity(look.multiply(1.18));
        phantom.velocityDirty = true;

        LivingEntity target = MobCombatHelper.findClosestTargetInReach(player, phantom, 2.5, 1.45);
        if (target != null) {
            phantom.tryAttack(target);
            target.addVelocity(look.x * 0.55, 0.30, look.z * 0.55);
            target.velocityDirty = true;
        }
        if (phantom.getWorld() instanceof ServerWorld sw) {
            sw.spawnParticles(ParticleTypes.CLOUD, phantom.getX(), phantom.getY() + 0.25, phantom.getZ(),
                    8, 0.3, 0.2, 0.3, 0.04);
            sw.playSound(null, phantom.getBlockPos(), SoundEvents.ENTITY_PHANTOM_SWOOP,
                    SoundCategory.HOSTILE, 1.0f, 1.0f);
        }
    }
}
