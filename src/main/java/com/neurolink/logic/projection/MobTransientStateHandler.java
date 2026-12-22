package com.neurolink.logic.projection;

import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.logic.MobControlExecutor.ControlInput;
import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.AxolotlEntity;
import net.minecraft.entity.passive.PandaEntity;
import net.minecraft.entity.passive.PolarBearEntity;
import net.minecraft.entity.passive.PufferfishEntity;
import net.minecraft.entity.passive.SnifferEntity;
import net.minecraft.entity.passive.TurtleEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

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
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            MobEntity mob,
            ControlInput input
    ) {
        if (mob instanceof AxolotlEntity axolotl && axolotl.isPlayingDead()) {
            int remaining = comp.getAbilityStateTicks();
            boolean tryingToMove = Math.abs(input.forward()) > 0.1f || Math.abs(input.strafe()) > 0.1f || input.jump();
            if (remaining <= 1 || tryingToMove) {
                axolotl.setPlayingDead(false);
                comp.setAbilityStateTicks(0);
                return false;
            }
            comp.setAbilityStateTicks(remaining - 1);
            axolotl.setNoGravity(axolotl.isTouchingWater());
            Vec3d vel = axolotl.getVelocity();
            axolotl.setVelocity(vel.x * 0.6, axolotl.isTouchingWater() ? 0.0 : vel.y, vel.z * 0.6);
            axolotl.velocityDirty = true;
            return true;
        }

        if (mob instanceof SnifferEntity sniffer && comp.getAbilityStateTicks() > 0) {
            int remaining = comp.getAbilityStateTicks();
            comp.setAbilityStateTicks(remaining - 1);
            if (sniffer.getWorld() instanceof ServerWorld sw) {
                BlockPos belowPos = sniffer.getBlockPos().down();
                BlockState soilState = sw.getBlockState(belowPos);
                if (remaining % 5 == 0 && !soilState.isAir()) {
                    Vec3d look = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
                    sw.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, soilState),
                            sniffer.getX() + look.x * 0.9, sniffer.getY() + 0.15, sniffer.getZ() + look.z * 0.9,
                            5, 0.25, 0.08, 0.25, 0.05);
                }
                if (remaining == 1) {
                    completeSnifferDig(sw, sniffer, input);
                }
            }
            Vec3d vel = sniffer.getVelocity();
            sniffer.setVelocity(vel.x * 0.35, vel.y, vel.z * 0.35);
            sniffer.velocityDirty = true;
            return true;
        }

        if (mob instanceof TurtleEntity turtle && comp.getAbilityStateTicks() > 0) {
            int remaining = comp.getAbilityStateTicks();
            comp.setAbilityStateTicks(remaining - 1);
            turtle.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 6, 1, true, false));
        } else if (mob instanceof PufferfishEntity puffer) {
            int remaining = comp.getAbilityStateTicks();
            if (remaining > 0) {
                comp.setAbilityStateTicks(remaining - 1);
                puffer.setPuffState(2);
                if (remaining % 12 == 0 && puffer.getWorld() instanceof ServerWorld sw) {
                    applyPufferfishThorns(sw, puffer);
                }
                if (remaining == 1) {
                    puffer.setPuffState(0);
                    if (puffer.getWorld() instanceof ServerWorld sw) {
                        sw.playSound(null, puffer.getBlockPos(), SoundEvents.ENTITY_PUFFER_FISH_BLOW_OUT,
                                SoundCategory.NEUTRAL, 0.7f, 1.0f);
                    }
                }
            }
        } else if (mob instanceof PandaEntity panda && comp.getAbilityStateTicks() > 0) {
            int remaining = comp.getAbilityStateTicks();
            comp.setAbilityStateTicks(remaining - 1);
            panda.setSitting(false);
            panda.setPlaying(remaining > 1);
            panda.fallDistance *= 0.6f;

            Vec3d forwardDir = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
            Vec3d vel = panda.getVelocity();
            double nextY = (input.jump() && panda.isOnGround()) ? 0.40 : vel.y;
            panda.setVelocity(forwardDir.x * 0.56, nextY, forwardDir.z * 0.56);
            panda.velocityDirty = true;

            if (panda.getWorld() instanceof ServerWorld sw) {
                if (remaining % 4 == 0) {
                    sw.spawnParticles(ParticleTypes.CLOUD, panda.getX(), panda.getY() + 0.3, panda.getZ(),
                            3, 0.25, 0.15, 0.25, 0.02);
                }
                if (remaining % 8 == 0) {
                    applyPandaRollImpact(player, sw, panda, forwardDir);
                }
            }
            return true;
        } else if (mob instanceof PolarBearEntity polarBear && comp.getAbilityStateTicks() > 0) {
            int remaining = comp.getAbilityStateTicks();
            comp.setAbilityStateTicks(remaining - 1);
            polarBear.setWarning(remaining > 1);
        }
        return false;
    }

    private static void completeSnifferDig(ServerWorld sw, SnifferEntity sniffer, ControlInput input) {
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        Vec3d dropPos = sniffer.getPos().add(look.x * 1.1, 0.25, look.z * 1.1);
        ItemStack seed = sw.random.nextBoolean()
                ? new ItemStack(Items.TORCHFLOWER_SEEDS)
                : new ItemStack(Items.PITCHER_POD);
        ItemEntity itemEntity = new ItemEntity(sw, dropPos.x, dropPos.y, dropPos.z, seed);
        itemEntity.setToDefaultPickupDelay();
        sw.spawnEntity(itemEntity);
        sw.playSound(null, sniffer.getBlockPos(), SoundEvents.ENTITY_SNIFFER_DIGGING_STOP,
                SoundCategory.NEUTRAL, 0.9f, 1.0f);
        sw.playSound(null, sniffer.getBlockPos(), SoundEvents.ENTITY_SNIFFER_DROP_SEED,
                SoundCategory.NEUTRAL, 0.9f, 1.0f);
        sniffer.startState(SnifferEntity.State.IDLING);
    }

    private static void applyPufferfishThorns(ServerWorld sw, PufferfishEntity puffer) {
        Box spikeBox = puffer.getBoundingBox().expand(1.65);
        for (HostileEntity hostile : sw.getEntitiesByClass(HostileEntity.class, spikeBox, Entity::isAlive)) {
            hostile.damage(puffer.getDamageSources().mobAttack(puffer), 1.5f);
            hostile.addStatusEffect(new StatusEffectInstance(StatusEffects.POISON, 60, 0));
            Vec3d push = hostile.getPos().subtract(puffer.getPos());
            if (push.lengthSquared() > 1.0E-4) {
                Vec3d dir = push.normalize();
                hostile.addVelocity(dir.x * 0.35, 0.16, dir.z * 0.35);
                hostile.velocityDirty = true;
            }
        }
    }

    private static void applyPandaRollImpact(
            ServerPlayerEntity player,
            ServerWorld sw,
            PandaEntity panda,
            Vec3d forwardDir
    ) {
        Box hitBox = panda.getBoundingBox().expand(0.65);
        boolean hitAny = false;
        for (LivingEntity target : sw.getEntitiesByClass(LivingEntity.class, hitBox, Entity::isAlive)) {
            if (target == panda || target == player) {
                continue;
            }
            if (target instanceof NeuralBodyEntity body
                    && body.getOwnerUuid().map(u -> u.equals(player.getUuid())).orElse(false)) {
                continue;
            }
            target.damage(panda.getDamageSources().mobAttack(panda), 3.0f);
            target.addVelocity(forwardDir.x * 0.55, 0.26, forwardDir.z * 0.55);
            target.velocityDirty = true;
            hitAny = true;
        }
        if (hitAny) {
            sw.playSound(null, panda.getBlockPos(), SoundEvents.ENTITY_PANDA_BITE,
                    SoundCategory.NEUTRAL, 0.9f, 1.0f);
        }
    }
}
