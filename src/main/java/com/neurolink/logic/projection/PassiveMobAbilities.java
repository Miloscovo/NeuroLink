package com.neurolink.logic.projection;

import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.MobControlExecutor.ControlInput;
import com.neurolink.logic.ProjectionMobRegistry.MobProfile;
import com.neurolink.mixin.IronGolemEntityAccessor;
import net.minecraft.block.BlockState;
import net.minecraft.block.Fertilizable;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityStatuses;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.passive.AbstractHorseEntity;
import net.minecraft.entity.passive.AllayEntity;
import net.minecraft.entity.passive.BeeEntity;
import net.minecraft.entity.passive.CamelEntity;
import net.minecraft.entity.passive.ChickenEntity;
import net.minecraft.entity.passive.FrogEntity;
import net.minecraft.entity.passive.GoatEntity;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.entity.passive.LlamaEntity;
import net.minecraft.entity.passive.MerchantEntity;
import net.minecraft.entity.passive.PandaEntity;
import net.minecraft.entity.passive.ParrotEntity;
import net.minecraft.entity.passive.PolarBearEntity;
import net.minecraft.entity.passive.PufferfishEntity;
import net.minecraft.entity.passive.RabbitEntity;
import net.minecraft.entity.passive.SnifferEntity;
import net.minecraft.entity.passive.SnowGolemEntity;
import net.minecraft.entity.passive.StriderEntity;
import net.minecraft.entity.passive.TurtleEntity;
import net.minecraft.entity.passive.WanderingTraderEntity;
import net.minecraft.entity.projectile.LlamaSpitEntity;
import net.minecraft.entity.projectile.thrown.SnowballEntity;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.List;

/**
 * Active abilities for passive, neutral, utility, mount, livestock, and golem mobs.
 */
public final class PassiveMobAbilities {
    private static final SoundEvent[] PARROT_CHIRPS = {
            SoundEvents.ENTITY_PARROT_AMBIENT,
            SoundEvents.ENTITY_PARROT_IMITATE_CREEPER,
            SoundEvents.ENTITY_PARROT_IMITATE_SKELETON,
            SoundEvents.ENTITY_PARROT_IMITATE_ZOMBIE,
            SoundEvents.ENTITY_PARROT_IMITATE_PHANTOM
    };

    private PassiveMobAbilities() {
    }

    public static void tickAllayVacuum(AllayEntity allay, ControlInput input) {
        if (!input.abilityHeld() || !(allay.getWorld() instanceof ServerWorld serverWorld)) {
            return;
        }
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

    public static void performBeePollination(BeeEntity bee) {
        if (!(bee.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        BlockPos center = bee.getBlockPos();
        int grown = 0;
        for (BlockPos pos : BlockPos.iterate(center.add(-2, -2, -2), center.add(2, 1, 2))) {
            BlockState state = sw.getBlockState(pos);
            if (state.getBlock() instanceof Fertilizable fertilizable
                    && fertilizable.isFertilizable(sw, pos, state, false)
                    && fertilizable.canGrow(sw, sw.random, pos, state)) {
                fertilizable.grow(sw, sw.random, pos, state);
                sw.spawnParticles(ParticleTypes.HAPPY_VILLAGER,
                        pos.getX() + 0.5, pos.getY() + 0.65, pos.getZ() + 0.5,
                        4, 0.25, 0.2, 0.25, 0.02);
                grown++;
                if (grown >= 3) {
                    break;
                }
            }
        }
        sw.spawnParticles(ParticleTypes.HAPPY_VILLAGER, bee.getX(), bee.getY() + 0.2, bee.getZ(),
                4, 0.35, 0.2, 0.35, 0.02);
        sw.playSound(null, center, SoundEvents.ENTITY_BEE_POLLINATE, SoundCategory.NEUTRAL, 0.8f, 1.1f);
    }

    public static void performParrotChirp(ParrotEntity parrot) {
        if (!(parrot.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        SoundEvent sound = PARROT_CHIRPS[sw.random.nextInt(PARROT_CHIRPS.length)];
        sw.playSound(null, parrot.getBlockPos(), sound, SoundCategory.NEUTRAL, 0.9f, 1.15f);
        sw.spawnParticles(ParticleTypes.NOTE, parrot.getX(), parrot.getEyeY() + 0.2, parrot.getZ(),
                4, 0.3, 0.2, 0.3, 0.5);
    }

    public static void performChickenFlutter(ChickenEntity chicken, ControlInput input) {
        Vec3d lookHoriz = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        Vec3d cur = chicken.getVelocity();
        chicken.setVelocity(cur.x + lookHoriz.x * 0.28, Math.max(cur.y, 0.46), cur.z + lookHoriz.z * 0.28);
        chicken.velocityDirty = true;
        chicken.fallDistance = 0.0f;
        if (chicken.getWorld() instanceof ServerWorld sw) {
            sw.spawnParticles(ParticleTypes.CLOUD, chicken.getX(), chicken.getY() + 0.15, chicken.getZ(),
                    5, 0.22, 0.08, 0.22, 0.03);
            sw.playSound(null, chicken.getBlockPos(), SoundEvents.ENTITY_CHICKEN_AMBIENT,
                    SoundCategory.NEUTRAL, 0.85f, 1.3f);
        }
    }

    public static void performCatDash(MobEntity feline, ControlInput input, SoundEvent sound) {
        Vec3d lookHoriz = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        feline.setVelocity(lookHoriz.x * 0.78, Math.max(feline.getVelocity().y, 0.28), lookHoriz.z * 0.78);
        feline.velocityDirty = true;
        feline.fallDistance = 0.0f;
        if (feline.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, feline.getBlockPos(), sound, SoundCategory.NEUTRAL, 0.85f, 1.15f);
        }
    }

    public static void performRabbitLeap(RabbitEntity rabbit, ControlInput input) {
        Vec3d lookHoriz = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        rabbit.setVelocity(lookHoriz.x * 0.56, Math.max(rabbit.getVelocity().y, 0.60), lookHoriz.z * 0.56);
        rabbit.velocityDirty = true;
        rabbit.startJump();
        if (rabbit.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, rabbit.getBlockPos(), SoundEvents.ENTITY_RABBIT_JUMP,
                    SoundCategory.NEUTRAL, 0.85f, 1.1f);
        }
    }

    public static void performPredatorBitePounce(
            ServerPlayerEntity player,
            MobEntity predator,
            ControlInput input,
            double fwdSpeed,
            double upVel,
            SoundEvent sound
    ) {
        Vec3d lookHoriz = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        predator.setVelocity(lookHoriz.x * fwdSpeed, Math.max(predator.getVelocity().y, upVel), lookHoriz.z * fwdSpeed);
        predator.velocityDirty = true;

        LivingEntity target = MobCombatHelper.findClosestTargetInReach(player, predator, 1.5, 1.15);
        if (target != null) {
            predator.tryAttack(target);
            target.addVelocity(lookHoriz.x * 0.35, 0.25, lookHoriz.z * 0.35);
            target.velocityDirty = true;
        }
        if (predator.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, predator.getBlockPos(), sound, SoundCategory.NEUTRAL, 0.85f, 1.1f);
        }
    }

    public static void performLlamaSpit(LlamaEntity llama, ControlInput input) {
        if (!(llama.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        Vec3d look = Vec3d.fromPolar(input.pitch(), input.yaw()).normalize();
        LlamaSpitEntity spit = new LlamaSpitEntity(sw, llama);
        Vec3d muzzle = llama.getEyePos().add(look.multiply(0.8));
        spit.setPosition(muzzle.x, muzzle.y - 0.08, muzzle.z);
        spit.setVelocity(look.x, look.y, look.z, 1.5f, 3.0f);
        sw.spawnEntity(spit);
        sw.playSound(null, llama.getBlockPos(), SoundEvents.ENTITY_LLAMA_SPIT, SoundCategory.NEUTRAL, 1.0f, 1.0f);
    }

    public static void tryStartSnifferDig(PlayerNeuralComponent comp, SnifferEntity sniffer, MobProfile profile) {
        if (!(sniffer.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        BlockPos groundPos = sniffer.getBlockPos().down();
        if (!sw.getBlockState(groundPos).isIn(BlockTags.SNIFFER_DIGGABLE_BLOCK)) {
            comp.setAbilityCooldownTicks(15);
            sw.playSound(null, sniffer.getBlockPos(), SoundEvents.ENTITY_SNIFFER_SNIFFING,
                    SoundCategory.NEUTRAL, 0.85f, 0.9f);
            return;
        }
        comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
        comp.setAbilityStateTicks(MobTransientStateHandler.SNIFFER_DIG_TICKS);
        sniffer.startState(SnifferEntity.State.DIGGING);
        sw.playSound(null, sniffer.getBlockPos(), SoundEvents.ENTITY_SNIFFER_DIGGING,
                SoundCategory.NEUTRAL, 0.9f, 1.0f);
    }

    public static void performStriderStride(StriderEntity strider, ControlInput input) {
        Vec3d lookHoriz = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        double fwd = strider.isCold() ? 0.44 : 0.74;
        strider.setVelocity(lookHoriz.x * fwd, Math.max(strider.getVelocity().y, 0.24), lookHoriz.z * fwd);
        strider.velocityDirty = true;
        if (strider.getWorld() instanceof ServerWorld sw) {
            sw.spawnParticles(ParticleTypes.LAVA, strider.getX(), strider.getY() + 0.1, strider.getZ(),
                    4, 0.25, 0.05, 0.25, 0.02);
            sw.playSound(null, strider.getBlockPos(), SoundEvents.ENTITY_STRIDER_HAPPY,
                    SoundCategory.NEUTRAL, 0.85f, 1.1f);
        }
    }

    public static void performFrogTongue(ServerPlayerEntity player, FrogEntity frog, ControlInput input) {
        Vec3d lookHoriz = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        frog.setVelocity(lookHoriz.x * 0.56, Math.max(frog.getVelocity().y, 0.46), lookHoriz.z * 0.56);
        frog.velocityDirty = true;

        LivingEntity target = MobCombatHelper.findClosestTargetInReach(player, frog, 2.2, 1.3);
        if (frog.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, frog.getBlockPos(), SoundEvents.ENTITY_FROG_TONGUE, SoundCategory.NEUTRAL, 0.95f, 1.0f);
            if (target instanceof SlimeEntity slime && slime.getSize() == 1) {
                frog.tryAttack(slime);
                sw.playSound(null, frog.getBlockPos(), SoundEvents.ENTITY_FROG_EAT, SoundCategory.NEUTRAL, 1.0f, 1.0f);
            } else if (target != null) {
                target.damage(frog.getDamageSources().mobAttack(frog), 4.0f);
                Vec3d pull = frog.getEyePos().subtract(target.getPos());
                if (pull.lengthSquared() > 1.0E-4) {
                    Vec3d dir = pull.normalize();
                    target.addVelocity(dir.x * 0.38, 0.2, dir.z * 0.38);
                    target.velocityDirty = true;
                }
            }
        }
    }

    public static void performGoatRam(ServerPlayerEntity player, GoatEntity goat, ControlInput input) {
        Vec3d lookHoriz = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        goat.setVelocity(lookHoriz.x * 0.88, Math.max(goat.getVelocity().y, 0.18), lookHoriz.z * 0.88);
        goat.velocityDirty = true;

        LivingEntity target = MobCombatHelper.findClosestTargetInReach(player, goat, 1.9, 1.35);
        if (goat.getWorld() instanceof ServerWorld sw) {
            if (target != null) {
                goat.tryAttack(target);
                target.addVelocity(lookHoriz.x * 0.95, 0.42, lookHoriz.z * 0.95);
                target.velocityDirty = true;
                sw.playSound(null, goat.getBlockPos(),
                        goat.isScreaming() ? SoundEvents.ENTITY_GOAT_SCREAMING_RAM_IMPACT : SoundEvents.ENTITY_GOAT_RAM_IMPACT,
                        SoundCategory.NEUTRAL, 1.0f, 1.0f);
            } else {
                sw.playSound(null, goat.getBlockPos(),
                        goat.isScreaming() ? SoundEvents.ENTITY_GOAT_SCREAMING_LONG_JUMP : SoundEvents.ENTITY_GOAT_LONG_JUMP,
                        SoundCategory.NEUTRAL, 0.9f, 1.0f);
            }
        }
    }

    public static void startTurtleShell(PlayerNeuralComponent comp, TurtleEntity turtle, MobProfile profile) {
        comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
        comp.setAbilityStateTicks(MobTransientStateHandler.TURTLE_SHELL_TICKS);
        if (turtle.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, turtle.getBlockPos(), SoundEvents.ENTITY_TURTLE_AMBIENT_LAND,
                    SoundCategory.NEUTRAL, 0.9f, 0.85f);
        }
    }

    public static void startPufferfishPuff(PlayerNeuralComponent comp, PufferfishEntity puffer, MobProfile profile) {
        comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
        comp.setAbilityStateTicks(MobTransientStateHandler.PUFFERFISH_PUFF_TICKS);
        puffer.setPuffState(2);
        if (puffer.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, puffer.getBlockPos(), SoundEvents.ENTITY_PUFFER_FISH_BLOW_UP,
                    SoundCategory.NEUTRAL, 0.95f, 1.0f);
        }
    }

    public static void startPandaRoll(PlayerNeuralComponent comp, PandaEntity panda, MobProfile profile, ControlInput input) {
        comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
        comp.setAbilityStateTicks(MobTransientStateHandler.PANDA_ROLL_TICKS);
        panda.setSitting(false);
        panda.setPlaying(true);
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        panda.setVelocity(look.x * 0.56, Math.max(panda.getVelocity().y, 0.14), look.z * 0.56);
        panda.velocityDirty = true;
        if (panda.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, panda.getBlockPos(), SoundEvents.ENTITY_PANDA_PRE_SNEEZE,
                    SoundCategory.NEUTRAL, 0.95f, 1.0f);
        }
    }

    public static void performGolemSlam(ServerPlayerEntity player, IronGolemEntity golem) {
        if (!(golem.getWorld() instanceof ServerWorld serverWorld)) {
            return;
        }
        Vec3d look = Vec3d.fromPolar(golem.getPitch(), golem.getYaw()).normalize();
        LivingEntity bestTarget = MobCombatHelper.findClosestTargetInReach(player, golem, 2.1, 1.6);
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

    public static void performCamelDash(CamelEntity camel, ControlInput input) {
        if (camel.isSitting()) {
            camel.startStanding();
        }
        camel.setDashing(true);
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        Vec3d vel = camel.getVelocity();
        double up = camel.isOnGround() ? 0.44 : Math.max(vel.y, 0.24);
        camel.setVelocity(look.x * 1.18, up, look.z * 1.18);
        camel.velocityDirty = true;
        if (camel.getWorld() instanceof ServerWorld sw) {
            sw.spawnParticles(ParticleTypes.CLOUD, camel.getX(), camel.getY() + 0.3, camel.getZ(),
                    8, 0.35, 0.15, 0.35, 0.04);
            sw.playSound(null, camel.getBlockPos(), SoundEvents.ENTITY_CAMEL_DASH,
                    SoundCategory.NEUTRAL, 1.0f, 1.0f);
        }
    }

    public static void performEquineLeap(
            AbstractHorseEntity horse,
            ControlInput input,
            double horizBoost,
            double vertBoost,
            SoundEvent sound
    ) {
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        Vec3d vel = horse.getVelocity();
        double up = (horse.isOnGround() || horse.isTouchingWater())
                ? vertBoost
                : Math.max(vel.y, vertBoost * 0.45);
        horse.setVelocity(look.x * horizBoost, up, look.z * horizBoost);
        horse.velocityDirty = true;
        if (horse.getWorld() instanceof ServerWorld sw) {
            sw.spawnParticles(ParticleTypes.CLOUD, horse.getX(), horse.getY() + 0.25, horse.getZ(),
                    6, 0.28, 0.12, 0.28, 0.03);
            sw.playSound(null, horse.getBlockPos(), sound, SoundCategory.NEUTRAL, 0.95f, 1.0f);
            sw.playSound(null, horse.getBlockPos(), SoundEvents.ENTITY_HORSE_GALLOP,
                    SoundCategory.NEUTRAL, 0.6f, 1.0f);
        }
    }

    public static void performPolarBearSlam(ServerPlayerEntity player, PolarBearEntity bear) {
        bear.setWarning(true);
        if (!(bear.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        sw.playSound(null, bear.getBlockPos(), SoundEvents.ENTITY_POLAR_BEAR_WARNING,
                SoundCategory.NEUTRAL, 1.0f, 0.95f);
        Vec3d look = Vec3d.fromPolar(bear.getPitch(), bear.getYaw()).normalize();
        Vec3d strikePos = bear.getEyePos().add(look.multiply(1.4));
        sw.spawnParticles(ParticleTypes.SNOWFLAKE, strikePos.x, strikePos.y - 0.3, strikePos.z,
                8, 0.35, 0.25, 0.35, 0.03);
        LivingEntity target = MobCombatHelper.findClosestTargetInReach(player, bear, 2.0, 1.4);
        if (target != null) {
            bear.tryAttack(target);
            target.addVelocity(look.x * 0.40, 0.28, look.z * 0.40);
            target.velocityDirty = true;
        }
    }

    public static void performSnowGolemShoot(SnowGolemEntity golem, ControlInput input) {
        if (!(golem.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        golem.swingHand(Hand.MAIN_HAND);
        Vec3d look = Vec3d.fromPolar(input.pitch(), input.yaw()).normalize();
        SnowballEntity snowball = new SnowballEntity(sw, golem);
        snowball.setPosition(
                golem.getX() + look.x * 0.5,
                golem.getEyeY() - 0.1,
                golem.getZ() + look.z * 0.5
        );
        snowball.setVelocity(look.x, look.y + 0.04, look.z, 1.6f, 1.0f);
        sw.spawnEntity(snowball);
        sw.playSound(null, golem.getBlockPos(), SoundEvents.ENTITY_SNOW_GOLEM_SHOOT,
                SoundCategory.NEUTRAL, 1.0f, 0.9f + sw.random.nextFloat() * 0.2f);
    }

    public static void performLivestockHop(
            MobEntity mob,
            ControlInput input,
            SoundEvent sound,
            ParticleEffect particle,
            float pitch
    ) {
        Vec3d look = Vec3d.fromPolar(0.0f, input.yaw()).normalize();
        Vec3d vel = mob.getVelocity();
        double up = mob.isOnGround() ? 0.34 : Math.max(vel.y, 0.18);
        mob.setVelocity(look.x * 0.52, up, look.z * 0.52);
        mob.velocityDirty = true;
        if (mob.getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, mob.getBlockPos(), sound, SoundCategory.NEUTRAL, 0.85f, pitch);
            sw.spawnParticles(particle, mob.getX(), mob.getY() + 0.3, mob.getZ(),
                    5, 0.25, 0.15, 0.25, 0.02);
        }
    }

    public static void performVillagerGreet(MerchantEntity merchant) {
        if (!(merchant.getWorld() instanceof ServerWorld sw)) {
            return;
        }
        SoundEvent sound = merchant instanceof WanderingTraderEntity
                ? SoundEvents.ENTITY_WANDERING_TRADER_AMBIENT
                : SoundEvents.ENTITY_VILLAGER_AMBIENT;
        sw.playSound(null, merchant.getBlockPos(), sound, SoundCategory.NEUTRAL, 0.95f, 1.0f);
        sw.spawnParticles(ParticleTypes.NOTE, merchant.getX(), merchant.getEyeY() + 0.35, merchant.getZ(),
                3, 0.22, 0.12, 0.22, 0.05);
    }
}
