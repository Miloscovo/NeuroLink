package com.neurolink.logic.projection;

import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.DatapackProjectionProfile;
import com.neurolink.logic.DatapackProjectionProfile.AbilitySpec;
import com.neurolink.logic.DatapackProjectionProfile.AbilityType;
import com.neurolink.logic.MobControlExecutor.ControlInput;
import com.neurolink.logic.ProjectionMobRegistry;
import com.neurolink.logic.ProjectionMobRegistry.MobProfile;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.AbstractFish;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Dolphin;
import net.minecraft.world.entity.animal.Fox;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.MushroomCow;
import net.minecraft.world.entity.animal.Ocelot;
import net.minecraft.world.entity.animal.Panda;
import net.minecraft.world.entity.animal.Parrot;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.PolarBear;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.animal.Squid;
import net.minecraft.world.entity.animal.Turtle;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.animal.horse.SkeletonHorse;
import net.minecraft.world.entity.animal.sniffer.Sniffer;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Endermite;
import net.minecraft.world.entity.monster.Evoker;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.Silverfish;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Stray;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.Vindicator;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.WitherSkeleton;
import net.minecraft.world.entity.monster.Zoglin;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.piglin.PiglinBrute;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Items;

/**
 * Routes possessed mob ability inputs to specialized passive, aquatic/aerial, overworld, Nether/End,
 * and raid/deep-dark handlers while preserving exact subclass dispatch precedence.
 */
public final class MobAbilityDispatcher {
    private MobAbilityDispatcher() {
    }

    public static void tickMobAbility(
            ServerPlayer player,
            PlayerNeuralComponent comp,
            Mob mob,
            MobProfile profile,
            ControlInput input
    ) {
        AbilitySpec datapackSpec = ProjectionMobRegistry.findDatapackAbilitySpec(mob).orElse(null);
        if (datapackSpec != null && datapackSpec.abilityType() != AbilityType.BUILTIN) {
            if (datapackSpec.abilityType() == AbilityType.NONE || comp.getAbilityCooldownTicks() > 0) {
                return;
            }
            if (!DatapackProjectionProfile.matchesAbilityInput(
                    profile.abilityInput(), input.attackPressed(), input.abilityHeld())) {
                return;
            }
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            switch (datapackSpec.abilityType()) {
                case MELEE -> MobCombatHelper.performDatapackMelee(player, mob, datapackSpec);
                case LUNGE -> MobCombatHelper.performDatapackLunge(player, mob, input, datapackSpec);
                case DASH -> MobCombatHelper.performDatapackDash(mob, input, datapackSpec);
                default -> {
                }
            }
            return;
        }

        if (mob instanceof Allay allay) {
            PassiveMobAbilities.tickAllayVacuum(allay, input);
            return;
        }
        if (mob instanceof Creeper creeper) {
            HostileOverworldAbilities.tickCreeper(player, comp, creeper, input);
            return;
        }
        if (mob instanceof IronGolem golem) {
            if (input.attackPressed() && comp.getAbilityCooldownTicks() <= 0) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                PassiveMobAbilities.performGolemSlam(player, golem);
            }
            return;
        }
        if (mob instanceof AbstractSkeleton skeleton
                && (skeleton instanceof Skeleton || skeleton instanceof Stray)
                && (skeleton.getMainHandItem().getItem() instanceof BowItem
                || skeleton.getOffhandItem().getItem() instanceof BowItem)) {
            HostileOverworldAbilities.handleSkeletonBowControl(player, comp, skeleton, input);
            return;
        }
        if (mob instanceof Piglin piglin
                && (piglin.getMainHandItem().getItem() instanceof CrossbowItem
                || piglin.getOffhandItem().getItem() instanceof CrossbowItem)) {
            HostileOverworldAbilities.handleCrossbowUserControl(player, comp, piglin, piglin, SoundEvents.PIGLIN_ANGRY, input);
            return;
        }
        if (mob instanceof Pillager pillager
                && (pillager.getMainHandItem().getItem() instanceof CrossbowItem
                || pillager.getOffhandItem().getItem() instanceof CrossbowItem)) {
            HostileOverworldAbilities.handleCrossbowUserControl(player, comp, pillager, pillager, SoundEvents.PILLAGER_HURT, input);
            return;
        }
        if (mob instanceof Drowned drowned
                && (drowned.getMainHandItem().is(Items.TRIDENT)
                || drowned.getOffhandItem().is(Items.TRIDENT))) {
            AquaticAerialMobAbilities.handleDrownedTridentControl(player, comp, drowned, profile, input);
            return;
        }
        if (mob instanceof Guardian guardian) {
            RaidDeepDarkAbilities.handleGuardianAbility(player, comp, guardian, profile, input);
            return;
        }
        if (mob instanceof Shulker shulker) {
            HostileNetherEndAbilities.handleShulkerAbility(player, comp, shulker, profile, input);
            return;
        }
        if (mob instanceof Warden warden) {
            RaidDeepDarkAbilities.handleWardenAbility(player, comp, warden, profile, input);
            return;
        }
        if (mob instanceof Blaze blaze) {
            HostileNetherEndAbilities.handleBlazeAbility(player, comp, blaze, profile, input);
            return;
        }
        if (mob instanceof Ghast ghast) {
            HostileNetherEndAbilities.handleGhastAbility(comp, ghast, profile, input);
            return;
        }

        if (comp.getAbilityCooldownTicks() > 0) {
            return;
        }

        boolean rmbTriggered = input.abilityHeld();
        boolean actionTriggered = rmbTriggered || input.attackPressed();

        if (mob instanceof Bee bee && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performBeePollination(bee);
        } else if (mob instanceof Parrot parrot && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performParrotChirp(parrot);
        } else if (mob instanceof Chicken chicken && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performChickenFlutter(chicken, input);
        } else if (mob instanceof Cat cat && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performCatDash(cat, input, SoundEvents.CAT_PURREOW);
        } else if (mob instanceof Ocelot ocelot && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performCatDash(ocelot, input, SoundEvents.OCELOT_AMBIENT);
        } else if (mob instanceof Rabbit rabbit && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performRabbitLeap(rabbit, input);
        } else if (mob instanceof Fox fox && actionTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performPredatorBitePounce(player, fox, input, 0.62, 0.54, SoundEvents.FOX_BITE);
        } else if (mob instanceof Wolf wolf && actionTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performPredatorBitePounce(player, wolf, input, 0.68, 0.26, SoundEvents.WOLF_GROWL);
        } else if (mob instanceof Llama llama && actionTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performLlamaSpit(llama, input);
        } else if (mob instanceof Goat goat && actionTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performGoatRam(player, goat, input);
        } else if (mob instanceof Sniffer sniffer && rmbTriggered) {
            PassiveMobAbilities.tryStartSnifferDig(comp, sniffer, profile);
        } else if (mob instanceof Strider strider && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performStriderStride(strider, input);
        } else if (mob instanceof Frog frog && actionTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performFrogTongue(player, frog, input);
        } else if (mob instanceof Turtle turtle && rmbTriggered) {
            PassiveMobAbilities.startTurtleShell(comp, turtle, profile);
        } else if (mob instanceof Pufferfish puffer && rmbTriggered) {
            PassiveMobAbilities.startPufferfishPuff(comp, puffer, profile);
        } else if (mob instanceof Squid squid && rmbTriggered && squid.isInWater()) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            AquaticAerialMobAbilities.performSquidInkDash(squid, input);
        } else if (mob instanceof Dolphin dolphin && rmbTriggered && dolphin.isInWater()) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            AquaticAerialMobAbilities.performWaterSurge(dolphin, input, 1.05, 14, SoundEvents.DOLPHIN_SPLASH);
        } else if (mob instanceof AbstractFish fish && rmbTriggered && fish.isInWater()) {
            // Covers TadpoleEntity, CodEntity, SalmonEntity, and TropicalFishEntity
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            AquaticAerialMobAbilities.performWaterSurge(fish, input, 0.92, 8, SoundEvents.DOLPHIN_SWIM);
        } else if (mob instanceof Axolotl axolotl && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            AquaticAerialMobAbilities.performAxolotlPlayDead(comp, axolotl);
        } else if (mob instanceof Camel camel && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performCamelDash(camel, input);
        } else if (mob instanceof SkeletonHorse skeletonHorse && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performEquineLeap(
                    skeletonHorse,
                    input,
                    0.96,
                    0.56,
                    skeletonHorse.isInWater()
                            ? SoundEvents.SKELETON_HORSE_JUMP_WATER
                            : SoundEvents.SKELETON_HORSE_AMBIENT
            );
        } else if (mob instanceof AbstractHorse horse && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performEquineLeap(horse, input, 0.92, 0.62, SoundEvents.HORSE_JUMP);
        } else if (mob instanceof Panda panda && rmbTriggered) {
            PassiveMobAbilities.startPandaRoll(comp, panda, profile, input);
        } else if (mob instanceof PolarBear polarBear && actionTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            comp.setAbilityStateTicks(MobTransientStateHandler.POLAR_BEAR_WARNING_TICKS);
            PassiveMobAbilities.performPolarBearSlam(player, polarBear);
        } else if (mob instanceof SnowGolem snowGolem && actionTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performSnowGolemShoot(snowGolem, input);
        } else if (mob instanceof MushroomCow mooshroom && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performLivestockHop(mooshroom, input, SoundEvents.COW_AMBIENT, ParticleTypes.MYCELIUM, 1.15f);
        } else if (mob instanceof Cow cow && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performLivestockHop(cow, input, SoundEvents.COW_AMBIENT, ParticleTypes.CLOUD, 1.0f);
        } else if (mob instanceof Sheep sheep && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performLivestockHop(sheep, input, SoundEvents.SHEEP_AMBIENT, ParticleTypes.CLOUD, 1.05f);
        } else if (mob instanceof Pig pig && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performLivestockHop(pig, input, SoundEvents.PIG_AMBIENT, ParticleTypes.HAPPY_VILLAGER, 1.1f);
        } else if (mob instanceof AbstractVillager merchant && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performVillagerGreet(merchant);
        } else if (mob instanceof Silverfish silverfish) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                MobCombatHelper.performLungeAttack(player, silverfish, input, 0.85, 0.28, 1.9, SoundEvents.SILVERFISH_STEP);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(10);
                MobCombatHelper.performMeleeStrike(player, silverfish, 1.8, 1.15, 0.25, SoundEvents.SILVERFISH_AMBIENT);
            }
        } else if (mob instanceof Endermite endermite) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(MobCombatHelper.performTeleportBlink(player, endermite, input, 6.0, SoundEvents.ENDERMITE_STEP)
                        ? profile.abilityCooldownTicks()
                        : 4);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(10);
                MobCombatHelper.performMeleeStrike(player, endermite, 1.8, 1.15, 0.25, SoundEvents.ENDERMITE_AMBIENT);
            }
        } else if (mob instanceof Pillager pillager) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(34);
                MobCombatHelper.performLungeAttack(player, pillager, input, 0.78, 0.24, 2.2, SoundEvents.PILLAGER_AMBIENT);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(14);
                MobCombatHelper.performMeleeStrike(player, pillager, 2.1, 1.25, 0.40, SoundEvents.PILLAGER_HURT);
            }
        } else if (mob instanceof Vindicator vindicator) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                MobCombatHelper.performAxeBreakerDash(player, vindicator, input, SoundEvents.VINDICATOR_AMBIENT);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(14);
                MobCombatHelper.performMeleeStrike(player, vindicator, 2.3, 1.3, 0.50, SoundEvents.VINDICATOR_AMBIENT);
            }
        } else if (mob instanceof Evoker evoker) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                RaidDeepDarkAbilities.performEvokerFangsFan(evoker, input);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(24);
                RaidDeepDarkAbilities.performEvokerFangsLine(evoker, input);
            }
        } else if (mob instanceof Vex vex) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                vex.setIsCharging(true);
                RaidDeepDarkAbilities.performVexPhaseDash(player, vex, input);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(12);
                MobCombatHelper.performMeleeStrike(player, vex, 2.1, 1.2, 0.36, SoundEvents.VEX_HURT);
            }
        } else if (mob instanceof Witch witch) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                RaidDeepDarkAbilities.performWitchSelfPotion(witch);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(22);
                RaidDeepDarkAbilities.performWitchThrowPotion(witch, input);
            }
        } else if (mob instanceof Ravager ravager) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                RaidDeepDarkAbilities.performRavagerRoar(player, ravager, input);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(16);
                MobCombatHelper.performMeleeStrike(player, ravager, 2.8, 1.55, 0.78, SoundEvents.RAVAGER_ATTACK);
            }
        } else if (mob instanceof ZombifiedPiglin pigZombie) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                MobCombatHelper.performLungeAttack(player, pigZombie, input, 0.84, 0.24, 2.4, SoundEvents.ZOMBIFIED_PIGLIN_ANGRY);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(14);
                MobCombatHelper.performMeleeStrike(player, pigZombie, 2.2, 1.3, 0.42, SoundEvents.ZOMBIFIED_PIGLIN_ANGRY);
            }
        } else if (mob instanceof WitherSkeleton witherSkeleton) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                HostileNetherEndAbilities.performWitherCleave(player, witherSkeleton, input);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(15);
                MobCombatHelper.performMeleeStrike(player, witherSkeleton, 2.4, 1.35, 0.46, SoundEvents.WITHER_SKELETON_HURT);
            }
        } else if (mob instanceof PiglinBrute brute) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                MobCombatHelper.performAxeBreakerDash(player, brute, input, SoundEvents.PIGLIN_BRUTE_ANGRY);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(16);
                MobCombatHelper.performMeleeStrike(player, brute, 2.3, 1.35, 0.52, SoundEvents.PIGLIN_BRUTE_ANGRY);
            }
        } else if (mob instanceof Piglin piglin) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(34);
                MobCombatHelper.performLungeAttack(player, piglin, input, 0.78, 0.24, 2.2, SoundEvents.PIGLIN_ANGRY);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(14);
                MobCombatHelper.performMeleeStrike(player, piglin, 2.1, 1.25, 0.40, SoundEvents.PIGLIN_ANGRY);
            }
        } else if (mob instanceof Hoglin hoglin) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                MobCombatHelper.performTuskCharge(player, hoglin, input, 0.96, 2.6, 0.46, 1.4, SoundEvents.HOGLIN_ATTACK);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(16);
                MobCombatHelper.performMeleeStrike(player, hoglin, 2.4, 1.4, 0.56, SoundEvents.HOGLIN_ATTACK);
            }
        } else if (mob instanceof Zoglin zoglin) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                MobCombatHelper.performTuskCharge(player, zoglin, input, 1.02, 2.7, 0.52, 2.2, SoundEvents.ZOGLIN_ATTACK);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(15);
                MobCombatHelper.performMeleeStrike(player, zoglin, 2.4, 1.4, 0.62, SoundEvents.ZOGLIN_ATTACK);
            }
        } else if (mob instanceof Drowned drowned) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(30);
                AquaticAerialMobAbilities.performAquaRush(player, drowned, input);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(14);
                MobCombatHelper.performMeleeStrike(player, drowned, 2.1, 1.2, 0.34, SoundEvents.DROWNED_HURT);
            }
        } else if (mob instanceof Zombie zombie) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                MobCombatHelper.performLungeAttack(player, zombie, input, 0.72, 0.22, 2.2, SoundEvents.ZOMBIE_AMBIENT);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(15);
                MobCombatHelper.performMeleeStrike(player, zombie, 2.1, 1.25, 0.36, SoundEvents.ZOMBIE_AMBIENT);
            }
        } else if (mob instanceof AbstractSkeleton skeleton
                && (skeleton instanceof Skeleton || skeleton instanceof Stray)) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(24);
                MobCombatHelper.performLungeAttack(player, skeleton, input, 0.68, 0.22, 2.1, SoundEvents.SKELETON_AMBIENT);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(14);
                MobCombatHelper.performMeleeStrike(player, skeleton, 2.1, 1.25, 0.45, SoundEvents.SKELETON_HURT);
            }
        } else if (mob instanceof Spider spider) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                MobCombatHelper.performLungeAttack(player, spider, input, 0.86, 0.34, 2.2, SoundEvents.SPIDER_AMBIENT);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(12);
                MobCombatHelper.performMeleeStrike(player, spider, 2.0, 1.2, 0.32, SoundEvents.SPIDER_AMBIENT);
            }
        } else if (mob instanceof Slime slime) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                HostileOverworldAbilities.performSlimeHeavyStomp(player, slime, input);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(15);
                double sizeReach = 1.8 + slime.getSize() * 0.25;
                HostileOverworldAbilities.performSlimeCrush(player, slime, sizeReach, 1.1 + slime.getSize() * 0.22, false);
            }
        } else if (mob instanceof EnderMan enderman) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(MobCombatHelper.performTeleportBlink(player, enderman, input, 16.0, SoundEvents.ENDERMAN_TELEPORT)
                        ? profile.abilityCooldownTicks()
                        : 4);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(16);
                MobCombatHelper.performMeleeStrike(player, enderman, 2.4, 1.35, 0.44, SoundEvents.ENDERMAN_AMBIENT);
            }
        } else if (mob instanceof Phantom phantom) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                AquaticAerialMobAbilities.performPhantomSwoop(player, phantom, input);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(14);
                MobCombatHelper.performMeleeStrike(player, phantom, 2.2, 1.3, 0.35, SoundEvents.PHANTOM_BITE);
            }
        } else if (ProjectionMobRegistry.isGenericFallbackProfile(profile) && input.attackPressed()) {
            comp.setAbilityCooldownTicks(ProjectionMobRegistry.FALLBACK_MELEE_COOLDOWN_TICKS);
            MobCombatHelper.performGenericFallbackMeleeStrike(player, mob);
        }
    }
}
