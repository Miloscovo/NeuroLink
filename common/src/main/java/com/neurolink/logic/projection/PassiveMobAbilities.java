package com.neurolink.logic.projection;

import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.MobControlExecutor.ControlInput;
import com.neurolink.logic.ProjectionMobRegistry.MobProfile;
import com.neurolink.mixin.IronGolemEntityAccessor;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.Panda;
import net.minecraft.world.entity.animal.Parrot;
import net.minecraft.world.entity.animal.PolarBear;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.animal.Turtle;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.animal.sniffer.Sniffer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.entity.projectile.LlamaSpit;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Active abilities for passive, neutral, utility, mount, livestock, and golem mobs.
 */
public final class PassiveMobAbilities {
    private static final SoundEvent[] PARROT_CHIRPS = {
            SoundEvents.PARROT_AMBIENT,
            SoundEvents.PARROT_IMITATE_CREEPER,
            SoundEvents.PARROT_IMITATE_SKELETON,
            SoundEvents.PARROT_IMITATE_ZOMBIE,
            SoundEvents.PARROT_IMITATE_PHANTOM
    };

    private PassiveMobAbilities() {
    }

    public static void tickAllayVacuum(Allay allay, ControlInput input) {
        if (!input.abilityHeld() || !(allay.level() instanceof ServerLevel serverWorld)) {
            return;
        }
        AABB vacuumBox = allay.getBoundingBox().inflate(4.0);
        List<ItemEntity> items = serverWorld.getEntitiesOfClass(ItemEntity.class, vacuumBox, Entity::isAlive);
        Vec3 anchor = allay.position().add(0.0, 0.25, 0.0);
        for (ItemEntity item : items) {
            Vec3 pull = anchor.subtract(item.position());
            double dist = pull.length();
            if (dist > 0.35) {
                Vec3 step = pull.normalize().scale(Math.min(0.42, 0.16 + dist * 0.1));
                item.setDeltaMovement(item.getDeltaMovement().scale(0.3).add(step));
                item.hasImpulse = true;
            }
            item.setPickUpDelay(2);
        }
        if (allay.tickCount % 5 == 0) {
            serverWorld.sendParticles(ParticleTypes.SCULK_SOUL, anchor.x, anchor.y, anchor.z,
                    3, 0.8, 0.4, 0.8, 0.01);
        }
        if (allay.tickCount % 12 == 0) {
            serverWorld.playSound(null, allay.blockPosition(), SoundEvents.ALLAY_AMBIENT_WITHOUT_ITEM,
                    SoundSource.PLAYERS, 0.55f, 1.35f);
        }
    }

    public static void performBeePollination(Bee bee) {
        if (!(bee.level() instanceof ServerLevel sw)) {
            return;
        }
        BlockPos center = bee.blockPosition();
        int grown = 0;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-2, -2, -2), center.offset(2, 1, 2))) {
            BlockState state = sw.getBlockState(pos);
            if (state.getBlock() instanceof BonemealableBlock fertilizable
                    && fertilizable.isValidBonemealTarget(sw, pos, state, false)
                    && fertilizable.isBonemealSuccess(sw, sw.random, pos, state)) {
                fertilizable.performBonemeal(sw, sw.random, pos, state);
                sw.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                        pos.getX() + 0.5, pos.getY() + 0.65, pos.getZ() + 0.5,
                        4, 0.25, 0.2, 0.25, 0.02);
                grown++;
                if (grown >= 3) {
                    break;
                }
            }
        }
        sw.sendParticles(ParticleTypes.HAPPY_VILLAGER, bee.getX(), bee.getY() + 0.2, bee.getZ(),
                4, 0.35, 0.2, 0.35, 0.02);
        sw.playSound(null, center, SoundEvents.BEE_POLLINATE, SoundSource.NEUTRAL, 0.8f, 1.1f);
    }

    public static void performParrotChirp(Parrot parrot) {
        if (!(parrot.level() instanceof ServerLevel sw)) {
            return;
        }
        SoundEvent sound = PARROT_CHIRPS[sw.random.nextInt(PARROT_CHIRPS.length)];
        sw.playSound(null, parrot.blockPosition(), sound, SoundSource.NEUTRAL, 0.9f, 1.15f);
        sw.sendParticles(ParticleTypes.NOTE, parrot.getX(), parrot.getEyeY() + 0.2, parrot.getZ(),
                4, 0.3, 0.2, 0.3, 0.5);
    }

    public static void performChickenFlutter(Chicken chicken, ControlInput input) {
        Vec3 lookHoriz = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        Vec3 cur = chicken.getDeltaMovement();
        chicken.setDeltaMovement(cur.x + lookHoriz.x * 0.28, Math.max(cur.y, 0.46), cur.z + lookHoriz.z * 0.28);
        chicken.hasImpulse = true;
        chicken.fallDistance = 0.0f;
        if (chicken.level() instanceof ServerLevel sw) {
            sw.sendParticles(ParticleTypes.CLOUD, chicken.getX(), chicken.getY() + 0.15, chicken.getZ(),
                    5, 0.22, 0.08, 0.22, 0.03);
            sw.playSound(null, chicken.blockPosition(), SoundEvents.CHICKEN_AMBIENT,
                    SoundSource.NEUTRAL, 0.85f, 1.3f);
        }
    }

    public static void performCatDash(Mob feline, ControlInput input, SoundEvent sound) {
        Vec3 lookHoriz = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        feline.setDeltaMovement(lookHoriz.x * 0.78, Math.max(feline.getDeltaMovement().y, 0.28), lookHoriz.z * 0.78);
        feline.hasImpulse = true;
        feline.fallDistance = 0.0f;
        if (feline.level() instanceof ServerLevel sw) {
            sw.playSound(null, feline.blockPosition(), sound, SoundSource.NEUTRAL, 0.85f, 1.15f);
        }
    }

    public static void performRabbitLeap(Rabbit rabbit, ControlInput input) {
        Vec3 lookHoriz = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        rabbit.setDeltaMovement(lookHoriz.x * 0.56, Math.max(rabbit.getDeltaMovement().y, 0.60), lookHoriz.z * 0.56);
        rabbit.hasImpulse = true;
        rabbit.startJumping();
        if (rabbit.level() instanceof ServerLevel sw) {
            sw.playSound(null, rabbit.blockPosition(), SoundEvents.RABBIT_JUMP,
                    SoundSource.NEUTRAL, 0.85f, 1.1f);
        }
    }

    public static void performPredatorBitePounce(
            ServerPlayer player,
            Mob predator,
            ControlInput input,
            double fwdSpeed,
            double upVel,
            SoundEvent sound
    ) {
        Vec3 lookHoriz = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        predator.setDeltaMovement(lookHoriz.x * fwdSpeed, Math.max(predator.getDeltaMovement().y, upVel), lookHoriz.z * fwdSpeed);
        predator.hasImpulse = true;

        LivingEntity target = MobCombatHelper.findClosestTargetInReach(player, predator, 1.5, 1.15);
        if (target != null) {
            predator.doHurtTarget(target);
            target.push(lookHoriz.x * 0.35, 0.25, lookHoriz.z * 0.35);
            target.hasImpulse = true;
        }
        if (predator.level() instanceof ServerLevel sw) {
            sw.playSound(null, predator.blockPosition(), sound, SoundSource.NEUTRAL, 0.85f, 1.1f);
        }
    }

    public static void performLlamaSpit(Llama llama, ControlInput input) {
        if (!(llama.level() instanceof ServerLevel sw)) {
            return;
        }
        Vec3 look = Vec3.directionFromRotation(input.pitch(), input.yaw()).normalize();
        LlamaSpit spit = new LlamaSpit(sw, llama);
        Vec3 muzzle = llama.getEyePosition().add(look.scale(0.8));
        spit.setPos(muzzle.x, muzzle.y - 0.08, muzzle.z);
        spit.shoot(look.x, look.y, look.z, 1.5f, 3.0f);
        sw.addFreshEntity(spit);
        sw.playSound(null, llama.blockPosition(), SoundEvents.LLAMA_SPIT, SoundSource.NEUTRAL, 1.0f, 1.0f);
    }

    public static void tryStartSnifferDig(PlayerNeuralComponent comp, Sniffer sniffer, MobProfile profile) {
        if (!(sniffer.level() instanceof ServerLevel sw)) {
            return;
        }
        BlockPos groundPos = sniffer.blockPosition().below();
        if (!sw.getBlockState(groundPos).is(BlockTags.SNIFFER_DIGGABLE_BLOCK)) {
            comp.setAbilityCooldownTicks(15);
            sw.playSound(null, sniffer.blockPosition(), SoundEvents.SNIFFER_SNIFFING,
                    SoundSource.NEUTRAL, 0.85f, 0.9f);
            return;
        }
        comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
        comp.setAbilityStateTicks(MobTransientStateHandler.SNIFFER_DIG_TICKS);
        sniffer.transitionTo(Sniffer.State.DIGGING);
        sw.playSound(null, sniffer.blockPosition(), SoundEvents.SNIFFER_DIGGING,
                SoundSource.NEUTRAL, 0.9f, 1.0f);
    }

    public static void performStriderStride(Strider strider, ControlInput input) {
        Vec3 lookHoriz = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        double fwd = strider.isSuffocating() ? 0.44 : 0.74;
        strider.setDeltaMovement(lookHoriz.x * fwd, Math.max(strider.getDeltaMovement().y, 0.24), lookHoriz.z * fwd);
        strider.hasImpulse = true;
        if (strider.level() instanceof ServerLevel sw) {
            sw.sendParticles(ParticleTypes.LAVA, strider.getX(), strider.getY() + 0.1, strider.getZ(),
                    4, 0.25, 0.05, 0.25, 0.02);
            sw.playSound(null, strider.blockPosition(), SoundEvents.STRIDER_HAPPY,
                    SoundSource.NEUTRAL, 0.85f, 1.1f);
        }
    }

    public static void performFrogTongue(ServerPlayer player, Frog frog, ControlInput input) {
        Vec3 lookHoriz = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        frog.setDeltaMovement(lookHoriz.x * 0.56, Math.max(frog.getDeltaMovement().y, 0.46), lookHoriz.z * 0.56);
        frog.hasImpulse = true;

        LivingEntity target = MobCombatHelper.findClosestTargetInReach(player, frog, 2.2, 1.3);
        if (frog.level() instanceof ServerLevel sw) {
            sw.playSound(null, frog.blockPosition(), SoundEvents.FROG_TONGUE, SoundSource.NEUTRAL, 0.95f, 1.0f);
            if (target instanceof Slime slime && slime.getSize() == 1) {
                frog.doHurtTarget(slime);
                sw.playSound(null, frog.blockPosition(), SoundEvents.FROG_EAT, SoundSource.NEUTRAL, 1.0f, 1.0f);
            } else if (target != null) {
                target.hurt(frog.damageSources().mobAttack(frog), 4.0f);
                Vec3 pull = frog.getEyePosition().subtract(target.position());
                if (pull.lengthSqr() > 1.0E-4) {
                    Vec3 dir = pull.normalize();
                    target.push(dir.x * 0.38, 0.2, dir.z * 0.38);
                    target.hasImpulse = true;
                }
            }
        }
    }

    public static void performGoatRam(ServerPlayer player, Goat goat, ControlInput input) {
        Vec3 lookHoriz = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        goat.setDeltaMovement(lookHoriz.x * 0.88, Math.max(goat.getDeltaMovement().y, 0.18), lookHoriz.z * 0.88);
        goat.hasImpulse = true;

        LivingEntity target = MobCombatHelper.findClosestTargetInReach(player, goat, 1.9, 1.35);
        if (goat.level() instanceof ServerLevel sw) {
            if (target != null) {
                goat.doHurtTarget(target);
                target.push(lookHoriz.x * 0.95, 0.42, lookHoriz.z * 0.95);
                target.hasImpulse = true;
                sw.playSound(null, goat.blockPosition(),
                        goat.isScreamingGoat() ? SoundEvents.GOAT_SCREAMING_RAM_IMPACT : SoundEvents.GOAT_RAM_IMPACT,
                        SoundSource.NEUTRAL, 1.0f, 1.0f);
            } else {
                sw.playSound(null, goat.blockPosition(),
                        goat.isScreamingGoat() ? SoundEvents.GOAT_SCREAMING_LONG_JUMP : SoundEvents.GOAT_LONG_JUMP,
                        SoundSource.NEUTRAL, 0.9f, 1.0f);
            }
        }
    }

    public static void startTurtleShell(PlayerNeuralComponent comp, Turtle turtle, MobProfile profile) {
        comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
        comp.setAbilityStateTicks(MobTransientStateHandler.TURTLE_SHELL_TICKS);
        if (turtle.level() instanceof ServerLevel sw) {
            sw.playSound(null, turtle.blockPosition(), SoundEvents.TURTLE_AMBIENT_LAND,
                    SoundSource.NEUTRAL, 0.9f, 0.85f);
        }
    }

    public static void startPufferfishPuff(PlayerNeuralComponent comp, Pufferfish puffer, MobProfile profile) {
        comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
        comp.setAbilityStateTicks(MobTransientStateHandler.PUFFERFISH_PUFF_TICKS);
        puffer.setPuffState(2);
        if (puffer.level() instanceof ServerLevel sw) {
            sw.playSound(null, puffer.blockPosition(), SoundEvents.PUFFER_FISH_BLOW_UP,
                    SoundSource.NEUTRAL, 0.95f, 1.0f);
        }
    }

    public static void startPandaRoll(PlayerNeuralComponent comp, Panda panda, MobProfile profile, ControlInput input) {
        comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
        comp.setAbilityStateTicks(MobTransientStateHandler.PANDA_ROLL_TICKS);
        panda.sit(false);
        panda.roll(true);
        Vec3 look = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        panda.setDeltaMovement(look.x * 0.56, Math.max(panda.getDeltaMovement().y, 0.14), look.z * 0.56);
        panda.hasImpulse = true;
        if (panda.level() instanceof ServerLevel sw) {
            sw.playSound(null, panda.blockPosition(), SoundEvents.PANDA_PRE_SNEEZE,
                    SoundSource.NEUTRAL, 0.95f, 1.0f);
        }
    }

    public static void performGolemSlam(ServerPlayer player, IronGolem golem) {
        if (!(golem.level() instanceof ServerLevel serverWorld)) {
            return;
        }
        Vec3 look = Vec3.directionFromRotation(golem.getXRot(), golem.getYRot()).normalize();
        LivingEntity bestTarget = MobCombatHelper.findClosestTargetInReach(player, golem, 2.1, 1.6);
        if (bestTarget != null) {
            golem.doHurtTarget(bestTarget);
            bestTarget.push(look.x * 0.45, 0.35, look.z * 0.45);
            bestTarget.hasImpulse = true;
        } else {
            ((IronGolemEntityAccessor) golem).neurolink$setAttackTicksLeft(10);
            serverWorld.broadcastEntityEvent(golem, EntityEvent.START_ATTACKING);
            serverWorld.playSound(null, golem.blockPosition(), SoundEvents.IRON_GOLEM_ATTACK,
                    SoundSource.NEUTRAL, 1.0f, 0.9f);
        }
    }

    public static void performCamelDash(Camel camel, ControlInput input) {
        if (camel.isCamelSitting()) {
            camel.standUp();
        }
        camel.setDashing(true);
        Vec3 look = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        Vec3 vel = camel.getDeltaMovement();
        double up = camel.onGround() ? 0.44 : Math.max(vel.y, 0.24);
        camel.setDeltaMovement(look.x * 1.18, up, look.z * 1.18);
        camel.hasImpulse = true;
        if (camel.level() instanceof ServerLevel sw) {
            sw.sendParticles(ParticleTypes.CLOUD, camel.getX(), camel.getY() + 0.3, camel.getZ(),
                    8, 0.35, 0.15, 0.35, 0.04);
            sw.playSound(null, camel.blockPosition(), SoundEvents.CAMEL_DASH,
                    SoundSource.NEUTRAL, 1.0f, 1.0f);
        }
    }

    public static void performEquineLeap(
            AbstractHorse horse,
            ControlInput input,
            double horizBoost,
            double vertBoost,
            SoundEvent sound
    ) {
        Vec3 look = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        Vec3 vel = horse.getDeltaMovement();
        double up = (horse.onGround() || horse.isInWater())
                ? vertBoost
                : Math.max(vel.y, vertBoost * 0.45);
        horse.setDeltaMovement(look.x * horizBoost, up, look.z * horizBoost);
        horse.hasImpulse = true;
        if (horse.level() instanceof ServerLevel sw) {
            sw.sendParticles(ParticleTypes.CLOUD, horse.getX(), horse.getY() + 0.25, horse.getZ(),
                    6, 0.28, 0.12, 0.28, 0.03);
            sw.playSound(null, horse.blockPosition(), sound, SoundSource.NEUTRAL, 0.95f, 1.0f);
            sw.playSound(null, horse.blockPosition(), SoundEvents.HORSE_GALLOP,
                    SoundSource.NEUTRAL, 0.6f, 1.0f);
        }
    }

    public static void performPolarBearSlam(ServerPlayer player, PolarBear bear) {
        bear.setStanding(true);
        if (!(bear.level() instanceof ServerLevel sw)) {
            return;
        }
        sw.playSound(null, bear.blockPosition(), SoundEvents.POLAR_BEAR_WARNING,
                SoundSource.NEUTRAL, 1.0f, 0.95f);
        Vec3 look = Vec3.directionFromRotation(bear.getXRot(), bear.getYRot()).normalize();
        Vec3 strikePos = bear.getEyePosition().add(look.scale(1.4));
        sw.sendParticles(ParticleTypes.SNOWFLAKE, strikePos.x, strikePos.y - 0.3, strikePos.z,
                8, 0.35, 0.25, 0.35, 0.03);
        LivingEntity target = MobCombatHelper.findClosestTargetInReach(player, bear, 2.0, 1.4);
        if (target != null) {
            bear.doHurtTarget(target);
            target.push(look.x * 0.40, 0.28, look.z * 0.40);
            target.hasImpulse = true;
        }
    }

    public static void performSnowGolemShoot(SnowGolem golem, ControlInput input) {
        if (!(golem.level() instanceof ServerLevel sw)) {
            return;
        }
        golem.swing(InteractionHand.MAIN_HAND);
        Vec3 look = Vec3.directionFromRotation(input.pitch(), input.yaw()).normalize();
        Snowball snowball = new Snowball(sw, golem);
        snowball.setPos(
                golem.getX() + look.x * 0.5,
                golem.getEyeY() - 0.1,
                golem.getZ() + look.z * 0.5
        );
        snowball.shoot(look.x, look.y + 0.04, look.z, 1.6f, 1.0f);
        sw.addFreshEntity(snowball);
        sw.playSound(null, golem.blockPosition(), SoundEvents.SNOW_GOLEM_SHOOT,
                SoundSource.NEUTRAL, 1.0f, 0.9f + sw.random.nextFloat() * 0.2f);
    }

    public static void performLivestockHop(
            Mob mob,
            ControlInput input,
            SoundEvent sound,
            ParticleOptions particle,
            float pitch
    ) {
        Vec3 look = Vec3.directionFromRotation(0.0f, input.yaw()).normalize();
        Vec3 vel = mob.getDeltaMovement();
        double up = mob.onGround() ? 0.34 : Math.max(vel.y, 0.18);
        mob.setDeltaMovement(look.x * 0.52, up, look.z * 0.52);
        mob.hasImpulse = true;
        if (mob.level() instanceof ServerLevel sw) {
            sw.playSound(null, mob.blockPosition(), sound, SoundSource.NEUTRAL, 0.85f, pitch);
            sw.sendParticles(particle, mob.getX(), mob.getY() + 0.3, mob.getZ(),
                    5, 0.25, 0.15, 0.25, 0.02);
        }
    }

    public static void performVillagerGreet(AbstractVillager merchant) {
        if (!(merchant.level() instanceof ServerLevel sw)) {
            return;
        }
        SoundEvent sound = merchant instanceof WanderingTrader
                ? SoundEvents.WANDERING_TRADER_AMBIENT
                : SoundEvents.VILLAGER_AMBIENT;
        sw.playSound(null, merchant.blockPosition(), sound, SoundSource.NEUTRAL, 0.95f, 1.0f);
        sw.sendParticles(ParticleTypes.NOTE, merchant.getX(), merchant.getEyeY() + 0.35, merchant.getZ(),
                3, 0.22, 0.12, 0.22, 0.05);
    }
}
