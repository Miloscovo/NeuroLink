package com.neurolink.logic;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.mixin.CreeperEntityAccessor;
import com.neurolink.mixin.IronGolemEntityAccessor;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityStatuses;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.AllayEntity;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Executes direct movement, flight, and active abilities on possessed mobs from client input packets.
 */
public final class MobControlExecutor {
    public static final int GOLEM_ATTACK_COOLDOWN_TICKS = 24;   // 1.2s
    public static final int CREEPER_CHARGE_MAX_TICKS = 30;      // 1.5s

    private static final Map<UUID, ControlInput> LATEST_INPUTS = new ConcurrentHashMap<>();

    private MobControlExecutor() {
    }

    public record ControlInput(
            float forward,
            float strafe,
            boolean jump,
            boolean sneak,
            float yaw,
            float pitch,
            boolean abilityHeld,
            boolean attackPressed
    ) {
        public static final ControlInput ZERO = new ControlInput(0, 0, false, false, 0, 0, false, false);
    }

    public static void acceptClientInput(ServerPlayerEntity player, ControlInput input) {
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (!comp.isProjecting()) {
            return;
        }
        ControlInput prev = LATEST_INPUTS.get(player.getUuid());
        boolean pendingAttack = input.attackPressed || (prev != null && prev.attackPressed);
        LATEST_INPUTS.put(player.getUuid(), new ControlInput(
                MathHelper.clamp(input.forward, -1.0f, 1.0f),
                MathHelper.clamp(input.strafe, -1.0f, 1.0f),
                input.jump,
                input.sneak,
                input.yaw,
                MathHelper.clamp(input.pitch, -90.0f, 90.0f),
                input.abilityHeld,
                pendingAttack
        ));
    }

    public static void clearInput(UUID playerUuid) {
        LATEST_INPUTS.remove(playerUuid);
    }

    public static void tickMobControl(ServerPlayerEntity player, PlayerNeuralComponent comp, MobEntity mob) {
        ControlInput raw = LATEST_INPUTS.getOrDefault(player.getUuid(), ControlInput.ZERO);
        // Consume one-shot attack press for this tick
        LATEST_INPUTS.put(player.getUuid(), new ControlInput(
                raw.forward, raw.strafe, raw.jump, raw.sneak, raw.yaw, raw.pitch, raw.abilityHeld, false
        ));

        mob.setYaw(raw.yaw);
        mob.setBodyYaw(raw.yaw);
        mob.setHeadYaw(raw.yaw);
        mob.setPitch(raw.pitch);
        mob.setSprinting(false);

        if (mob instanceof AllayEntity allay) {
            tickAllay(allay, raw);
        } else if (mob instanceof IronGolemEntity golem) {
            tickIronGolem(player, comp, golem, raw);
        } else if (mob instanceof CreeperEntity creeper) {
            tickCreeper(player, comp, creeper, raw);
        }
    }

    private static void tickAllay(AllayEntity allay, ControlInput input) {
        allay.setNoGravity(true);
        Vec3d lookHorizontal = Vec3d.fromPolar(0.0f, input.yaw).normalize();
        Vec3d right = new Vec3d(-lookHorizontal.z, 0.0, lookHorizontal.x);

        Vec3d moveDir = lookHorizontal.multiply(input.forward).subtract(right.multiply(input.strafe));
        if (moveDir.lengthSquared() > 1.0E-4) {
            moveDir = moveDir.normalize();
        }
        double vertical = (input.jump ? 0.34 : 0.0) - (input.sneak ? 0.34 : 0.0);
        Vec3d targetVel = new Vec3d(moveDir.x * 0.42, vertical, moveDir.z * 0.42);
        allay.setVelocity(allay.getVelocity().lerp(targetVel, 0.45));
        allay.velocityDirty = true;

        if (input.abilityHeld && allay.getWorld() instanceof ServerWorld serverWorld) {
            Box vacuumBox = allay.getBoundingBox().expand(4.0);
            List<ItemEntity> items = serverWorld.getEntitiesByClass(ItemEntity.class, vacuumBox, Entity::isAlive);
            Vec3d anchor = allay.getPos().add(0.0, 0.25, 0.0);
            for (ItemEntity item : items) {
                Vec3d pull = anchor.subtract(item.getPos());
                double dist = pull.length();
                if (dist > 0.35) {
                    Vec3d step = pull.normalize().multiply(Math.min(0.42, 0.16 + dist * 0.1));
                    item.setVelocity(item.getVelocity().multiply(0.3).add(step));
                    item.velocityDirty = true;
                }
                item.setPickupDelay(2);
            }
            if (allay.age % 5 == 0) {
                serverWorld.spawnParticles(ParticleTypes.SCULK_SOUL, anchor.x, anchor.y, anchor.z,
                        3, 0.8, 0.4, 0.8, 0.01);
            }
            if (allay.age % 12 == 0) {
                serverWorld.playSound(null, allay.getBlockPos(), SoundEvents.ENTITY_ALLAY_AMBIENT_WITHOUT_ITEM,
                        SoundCategory.PLAYERS, 0.55f, 1.35f);
            }
        }
    }

    private static void tickIronGolem(ServerPlayerEntity player, PlayerNeuralComponent comp, IronGolemEntity golem, ControlInput input) {
        golem.setNoGravity(false);
        golem.setJumping(false);

        Vec3d lookHorizontal = Vec3d.fromPolar(0.0f, input.yaw).normalize();
        Vec3d right = new Vec3d(-lookHorizontal.z, 0.0, lookHorizontal.x);
        Vec3d moveDir = lookHorizontal.multiply(input.forward).subtract(right.multiply(input.strafe));
        if (moveDir.lengthSquared() > 1.0E-4) {
            moveDir = moveDir.normalize();
        }

        double groundSpeed = 0.21;
        Vec3d vel = golem.getVelocity();
        double nextY = vel.y;
        if (input.jump && (golem.isTouchingWater() || golem.isInLava())) {
            nextY = Math.max(vel.y, 0.14);
        }
        golem.setVelocity(moveDir.x * groundSpeed, nextY, moveDir.z * groundSpeed);
        golem.velocityDirty = true;

        int cooldown = comp.getGolemAttackCooldownTicks();
        if (cooldown > 0) {
            comp.setGolemAttackCooldownTicks(cooldown - 1);
        }

        if (input.attackPressed && comp.getGolemAttackCooldownTicks() <= 0) {
            comp.setGolemAttackCooldownTicks(GOLEM_ATTACK_COOLDOWN_TICKS);
            performGolemSlam(player, golem);
        }
    }

    private static void performGolemSlam(ServerPlayerEntity player, IronGolemEntity golem) {
        if (!(golem.getWorld() instanceof ServerWorld serverWorld)) {
            return;
        }
        Vec3d look = Vec3d.fromPolar(golem.getPitch(), golem.getYaw()).normalize();
        Vec3d reachCenter = golem.getEyePos().add(look.multiply(2.1));
        Box hitBox = new Box(reachCenter.subtract(1.6, 1.6, 1.6), reachCenter.add(1.6, 1.6, 1.6));

        LivingEntity bestTarget = null;
        double bestDistSq = Double.MAX_VALUE;
        for (LivingEntity candidate : serverWorld.getEntitiesByClass(LivingEntity.class, hitBox, Entity::isAlive)) {
            if (candidate == golem || candidate == player) {
                continue;
            }
            if (candidate instanceof NeuralBodyEntity body && body.getOwnerUuid().map(u -> u.equals(player.getUuid())).orElse(false)) {
                continue;
            }
            double distSq = candidate.squaredDistanceTo(reachCenter);
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                bestTarget = candidate;
            }
        }

        if (bestTarget != null) {
            golem.tryAttack(bestTarget);
            bestTarget.addVelocity(look.x * 0.45, 0.35, look.z * 0.45);
            bestTarget.velocityDirty = true;
        } else {
            ((IronGolemEntityAccessor) golem).neurolink$setAttackTicksLeft(10);
            serverWorld.sendEntityStatus(golem, EntityStatuses.PLAY_ATTACK_SOUND);
            serverWorld.playSound(null, golem.getBlockPos(), SoundEvents.ENTITY_IRON_GOLEM_ATTACK,
                    SoundCategory.NEUTRAL, 1.0f, 0.9f);
        }
    }

    private static void tickCreeper(ServerPlayerEntity player, PlayerNeuralComponent comp, CreeperEntity creeper, ControlInput input) {
        creeper.setNoGravity(false);
        creeper.setJumping(input.jump && creeper.isOnGround());

        Vec3d lookHorizontal = Vec3d.fromPolar(0.0f, input.yaw).normalize();
        Vec3d right = new Vec3d(-lookHorizontal.z, 0.0, lookHorizontal.x);
        Vec3d moveDir = lookHorizontal.multiply(input.forward).subtract(right.multiply(input.strafe));
        if (moveDir.lengthSquared() > 1.0E-4) {
            moveDir = moveDir.normalize();
        }

        double speed = 0.23;
        Vec3d vel = creeper.getVelocity();
        double nextY = vel.y;
        if (input.jump) {
            if (creeper.isTouchingWater() || creeper.isInLava()) {
                nextY = Math.max(vel.y, 0.14);
            } else if (creeper.isOnGround()) {
                nextY = 0.42;
            }
        }
        creeper.setVelocity(moveDir.x * speed, nextY, moveDir.z * speed);
        creeper.velocityDirty = true;

        CreeperEntityAccessor accessor = (CreeperEntityAccessor) creeper;
        if (input.abilityHeld) {
            int charge = comp.getCreeperChargeTicks() + 1;
            comp.setCreeperChargeTicks(charge);
            creeper.setFuseSpeed(1);
            accessor.neurolink$setCurrentFuseTime(Math.min(charge, CREEPER_CHARGE_MAX_TICKS - 1));
            accessor.neurolink$setLastFuseTime(Math.max(0, charge - 1));
            if (charge == 1) {
                creeper.playSound(SoundEvents.ENTITY_CREEPER_PRIMED, 1.0f, 0.5f);
            }
            if (charge >= CREEPER_CHARGE_MAX_TICKS) {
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
