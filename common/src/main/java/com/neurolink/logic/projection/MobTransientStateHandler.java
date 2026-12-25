package com.neurolink.logic.projection;

import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.logic.MobControlExecutor.ControlInput;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Panda;
import net.minecraft.world.entity.animal.PolarBear;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.animal.Turtle;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.sniffer.Sniffer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Manages sustained multi-tick possessed mob states such as playing dead, digging, shelling up,
 * pufferfish thorns, panda rolling, and polar bear warning stances.
 */
public final class MobTransientStateHandler {
    public static final int AXOLOTL_PLAY_DEAD_TICKS = 50;      // 2.5s
    public static final int TURTLE_SHELL_TICKS = 60;           // 3.0s
    public static final int PUFFERFISH_PUFF_TICKS = 60;        // 3.0s
    public static final int SNIFFER_DIG_TICKS = 40;            // 2.0s
    public static final int PANDA_ROLL_TICKS = 40;             // 2.0s
    public static final int POLAR_BEAR_WARNING_TICKS = 20;     // 1.0s

    private MobTransientStateHandler() {
    }

    public static boolean handleTransientMobStates(
            ServerPlayer player,
            PlayerNeuralComponent comp,
            Mob mob,
            ControlInput input
    ) {
        if (mob instanceof Axolotl axolotl && axolotl.isPlayingDead()) {
            int remaining = comp.getAbilityStateTicks();
            boolean tryingToMove = Math.abs(input.forward()) > 0.1f || Math.abs(input.strafe()) > 0.1f || input.jump();
            if (remaining <= 1 || tryingToMove) {
                axolotl.setPlayingDead(false);
                comp.setAbilityStateTicks(0);
                return false;
            }
            comp.setAbilityStateTicks(remaining - 1);
            axolotl.setNoGravity(axolotl.isInWater());
            Vec3 vel = axolotl.getDeltaMovement();
            axolotl.setDeltaMovement(vel.x * 0.6, axolotl.isInWater() ? 0.0 : vel.y, vel.z * 0.6);
            axolotl.hasImpulse = true;
            return true;
        }

        if (mob instanceof Sniffer sniffer && comp.getAbilityStateTicks() > 0) {
            int remaining = comp.getAbilityStateTicks();
            comp.setAbilityStateTicks(remaining - 1);
            if (sniffer.level() instanceof ServerLevel sw) {
                BlockPos belowPos = sniffer.blockPosition().below();
                BlockState soilState = sw.getBlockState(belowPos);
                if (remaining % 5 == 0 && !soilState.isAir()) {
                    Vec3 look = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
                    sw.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, soilState),
                            sniffer.getX() + look.x * 0.9, sniffer.getY() + 0.15, sniffer.getZ() + look.z * 0.9,
                            5, 0.25, 0.08, 0.25, 0.05);
                }
                if (remaining == 1) {
                    completeSnifferDig(sw, sniffer, input);
                }
            }
            Vec3 vel = sniffer.getDeltaMovement();
            sniffer.setDeltaMovement(vel.x * 0.35, vel.y, vel.z * 0.35);
            sniffer.hasImpulse = true;
            return true;
        }

        if (mob instanceof Turtle turtle && comp.getAbilityStateTicks() > 0) {
            int remaining = comp.getAbilityStateTicks();
            comp.setAbilityStateTicks(remaining - 1);
            turtle.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 6, 1, true, false));
        } else if (mob instanceof Pufferfish puffer) {
            int remaining = comp.getAbilityStateTicks();
            if (remaining > 0) {
                comp.setAbilityStateTicks(remaining - 1);
                puffer.setPuffState(2);
                if (remaining % 12 == 0 && puffer.level() instanceof ServerLevel sw) {
                    applyPufferfishThorns(sw, puffer);
                }
                if (remaining == 1) {
                    puffer.setPuffState(0);
                    if (puffer.level() instanceof ServerLevel sw) {
                        sw.playSound(null, puffer.blockPosition(), SoundEvents.PUFFER_FISH_BLOW_OUT,
                                SoundSource.NEUTRAL, 0.7f, 1.0f);
                    }
                }
            }
        } else if (mob instanceof Panda panda && comp.getAbilityStateTicks() > 0) {
            int remaining = comp.getAbilityStateTicks();
            comp.setAbilityStateTicks(remaining - 1);
            panda.sit(false);
            panda.roll(remaining > 1);
            panda.fallDistance *= 0.6f;

            Vec3 forwardDir = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
            Vec3 vel = panda.getDeltaMovement();
            double nextY = (input.jump() && panda.onGround()) ? 0.40 : vel.y;
            panda.setDeltaMovement(forwardDir.x * 0.56, nextY, forwardDir.z * 0.56);
            panda.hasImpulse = true;

            if (panda.level() instanceof ServerLevel sw) {
                if (remaining % 4 == 0) {
                    sw.sendParticles(ParticleTypes.CLOUD, panda.getX(), panda.getY() + 0.3, panda.getZ(),
                            3, 0.25, 0.15, 0.25, 0.02);
                }
                if (remaining % 8 == 0) {
                    applyPandaRollImpact(player, sw, panda, forwardDir);
                }
            }
            return true;
        } else if (mob instanceof PolarBear polarBear && comp.getAbilityStateTicks() > 0) {
            int remaining = comp.getAbilityStateTicks();
            comp.setAbilityStateTicks(remaining - 1);
            polarBear.setStanding(remaining > 1);
        }
        return false;
    }

    private static void completeSnifferDig(ServerLevel sw, Sniffer sniffer, ControlInput input) {
        Vec3 look = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        Vec3 dropPos = sniffer.position().add(look.x * 1.1, 0.25, look.z * 1.1);
        ItemStack seed = sw.random.nextBoolean()
                ? new ItemStack(Items.TORCHFLOWER_SEEDS)
                : new ItemStack(Items.PITCHER_POD);
        ItemEntity itemEntity = new ItemEntity(sw, dropPos.x, dropPos.y, dropPos.z, seed);
        itemEntity.setDefaultPickUpDelay();
        sw.addFreshEntity(itemEntity);
        sw.playSound(null, sniffer.blockPosition(), SoundEvents.SNIFFER_DIGGING_STOP,
                SoundSource.NEUTRAL, 0.9f, 1.0f);
        sw.playSound(null, sniffer.blockPosition(), SoundEvents.SNIFFER_DROP_SEED,
                SoundSource.NEUTRAL, 0.9f, 1.0f);
        sniffer.transitionTo(Sniffer.State.IDLING);
    }

    private static void applyPufferfishThorns(ServerLevel sw, Pufferfish puffer) {
        AABB spikeBox = puffer.getBoundingBox().inflate(1.65);
        for (Monster hostile : sw.getEntitiesOfClass(Monster.class, spikeBox, Entity::isAlive)) {
            hostile.hurt(puffer.damageSources().mobAttack(puffer), 1.5f);
            hostile.addEffect(new MobEffectInstance(MobEffects.POISON, 60, 0));
            Vec3 push = hostile.position().subtract(puffer.position());
            if (push.lengthSqr() > 1.0E-4) {
                Vec3 dir = push.normalize();
                hostile.push(dir.x * 0.35, 0.16, dir.z * 0.35);
                hostile.hasImpulse = true;
            }
        }
    }

    private static void applyPandaRollImpact(
            ServerPlayer player,
            ServerLevel sw,
            Panda panda,
            Vec3 forwardDir
    ) {
        AABB hitBox = panda.getBoundingBox().inflate(0.65);
        boolean hitAny = false;
        for (LivingEntity target : sw.getEntitiesOfClass(LivingEntity.class, hitBox, Entity::isAlive)) {
            if (target == panda || target == player) {
                continue;
            }
            if (target instanceof NeuralBodyEntity body
                    && body.getOwnerUuid().map(u -> u.equals(player.getUUID())).orElse(false)) {
                continue;
            }
            target.hurt(panda.damageSources().mobAttack(panda), 3.0f);
            target.push(forwardDir.x * 0.55, 0.26, forwardDir.z * 0.55);
            target.hasImpulse = true;
            hitAny = true;
        }
        if (hitAny) {
            sw.playSound(null, panda.blockPosition(), SoundEvents.PANDA_BITE,
                    SoundSource.NEUTRAL, 0.9f, 1.0f);
        }
    }
}
