package com.neurolink.logic.projection;

import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.DatapackProjectionProfile;
import com.neurolink.logic.DatapackProjectionProfile.AbilitySpec;
import com.neurolink.logic.DatapackProjectionProfile.AbilityType;
import com.neurolink.logic.MobControlExecutor.ControlInput;
import com.neurolink.logic.ProjectionMobRegistry;
import com.neurolink.logic.ProjectionMobRegistry.MobProfile;
import net.minecraft.entity.mob.AbstractSkeletonEntity;
import net.minecraft.entity.mob.BlazeEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.DrownedEntity;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.entity.mob.EndermiteEntity;
import net.minecraft.entity.mob.EvokerEntity;
import net.minecraft.entity.mob.GhastEntity;
import net.minecraft.entity.mob.GuardianEntity;
import net.minecraft.entity.mob.HoglinEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PhantomEntity;
import net.minecraft.entity.mob.PiglinBruteEntity;
import net.minecraft.entity.mob.PiglinEntity;
import net.minecraft.entity.mob.PillagerEntity;
import net.minecraft.entity.mob.RavagerEntity;
import net.minecraft.entity.mob.ShulkerEntity;
import net.minecraft.entity.mob.SilverfishEntity;
import net.minecraft.entity.mob.SkeletonEntity;
import net.minecraft.entity.mob.SkeletonHorseEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.entity.mob.StrayEntity;
import net.minecraft.entity.mob.VexEntity;
import net.minecraft.entity.mob.VindicatorEntity;
import net.minecraft.entity.mob.WardenEntity;
import net.minecraft.entity.mob.WitchEntity;
import net.minecraft.entity.mob.WitherSkeletonEntity;
import net.minecraft.entity.mob.ZoglinEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.mob.ZombifiedPiglinEntity;
import net.minecraft.entity.passive.AbstractHorseEntity;
import net.minecraft.entity.passive.AllayEntity;
import net.minecraft.entity.passive.AxolotlEntity;
import net.minecraft.entity.passive.BeeEntity;
import net.minecraft.entity.passive.CamelEntity;
import net.minecraft.entity.passive.CatEntity;
import net.minecraft.entity.passive.ChickenEntity;
import net.minecraft.entity.passive.CowEntity;
import net.minecraft.entity.passive.DolphinEntity;
import net.minecraft.entity.passive.FishEntity;
import net.minecraft.entity.passive.FoxEntity;
import net.minecraft.entity.passive.FrogEntity;
import net.minecraft.entity.passive.GoatEntity;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.entity.passive.LlamaEntity;
import net.minecraft.entity.passive.MerchantEntity;
import net.minecraft.entity.passive.MooshroomEntity;
import net.minecraft.entity.passive.OcelotEntity;
import net.minecraft.entity.passive.PandaEntity;
import net.minecraft.entity.passive.ParrotEntity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.passive.PolarBearEntity;
import net.minecraft.entity.passive.PufferfishEntity;
import net.minecraft.entity.passive.RabbitEntity;
import net.minecraft.entity.passive.SheepEntity;
import net.minecraft.entity.passive.SnifferEntity;
import net.minecraft.entity.passive.SnowGolemEntity;
import net.minecraft.entity.passive.SquidEntity;
import net.minecraft.entity.passive.StriderEntity;
import net.minecraft.entity.passive.TurtleEntity;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.item.BowItem;
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvents;

/**
 * Routes possessed mob ability inputs to specialized passive, aquatic/aerial, overworld, Nether/End,
 * and raid/deep-dark handlers while preserving exact subclass dispatch precedence.
 */
public final class MobAbilityDispatcher {
    private MobAbilityDispatcher() {
    }

    public static void tickMobAbility(
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            MobEntity mob,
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

        if (mob instanceof AllayEntity allay) {
            PassiveMobAbilities.tickAllayVacuum(allay, input);
            return;
        }
        if (mob instanceof CreeperEntity creeper) {
            HostileOverworldAbilities.tickCreeper(player, comp, creeper, input);
            return;
        }
        if (mob instanceof IronGolemEntity golem) {
            if (input.attackPressed() && comp.getAbilityCooldownTicks() <= 0) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                PassiveMobAbilities.performGolemSlam(player, golem);
            }
            return;
        }
        if (mob instanceof AbstractSkeletonEntity skeleton
                && (skeleton instanceof SkeletonEntity || skeleton instanceof StrayEntity)
                && (skeleton.getMainHandStack().getItem() instanceof BowItem
                || skeleton.getOffHandStack().getItem() instanceof BowItem)) {
            HostileOverworldAbilities.handleSkeletonBowControl(player, comp, skeleton, input);
            return;
        }
        if (mob instanceof PiglinEntity piglin
                && (piglin.getMainHandStack().getItem() instanceof CrossbowItem
                || piglin.getOffHandStack().getItem() instanceof CrossbowItem)) {
            HostileOverworldAbilities.handleCrossbowUserControl(player, comp, piglin, piglin, SoundEvents.ENTITY_PIGLIN_ANGRY, input);
            return;
        }
        if (mob instanceof PillagerEntity pillager
                && (pillager.getMainHandStack().getItem() instanceof CrossbowItem
                || pillager.getOffHandStack().getItem() instanceof CrossbowItem)) {
            HostileOverworldAbilities.handleCrossbowUserControl(player, comp, pillager, pillager, SoundEvents.ENTITY_PILLAGER_HURT, input);
            return;
        }
        if (mob instanceof DrownedEntity drowned
                && (drowned.getMainHandStack().isOf(Items.TRIDENT)
                || drowned.getOffHandStack().isOf(Items.TRIDENT))) {
            AquaticAerialMobAbilities.handleDrownedTridentControl(player, comp, drowned, profile, input);
            return;
        }
        if (mob instanceof GuardianEntity guardian) {
            RaidDeepDarkAbilities.handleGuardianAbility(player, comp, guardian, profile, input);
            return;
        }
        if (mob instanceof ShulkerEntity shulker) {
            HostileNetherEndAbilities.handleShulkerAbility(player, comp, shulker, profile, input);
            return;
        }
        if (mob instanceof WardenEntity warden) {
            RaidDeepDarkAbilities.handleWardenAbility(player, comp, warden, profile, input);
            return;
        }
        if (mob instanceof BlazeEntity blaze) {
            HostileNetherEndAbilities.handleBlazeAbility(player, comp, blaze, profile, input);
            return;
        }
        if (mob instanceof GhastEntity ghast) {
            HostileNetherEndAbilities.handleGhastAbility(comp, ghast, profile, input);
            return;
        }

        if (comp.getAbilityCooldownTicks() > 0) {
            return;
        }

        boolean rmbTriggered = input.abilityHeld();
        boolean actionTriggered = rmbTriggered || input.attackPressed();

        if (mob instanceof BeeEntity bee && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performBeePollination(bee);
        } else if (mob instanceof ParrotEntity parrot && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performParrotChirp(parrot);
        } else if (mob instanceof ChickenEntity chicken && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performChickenFlutter(chicken, input);
        } else if (mob instanceof CatEntity cat && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performCatDash(cat, input, SoundEvents.ENTITY_CAT_PURREOW);
        } else if (mob instanceof OcelotEntity ocelot && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performCatDash(ocelot, input, SoundEvents.ENTITY_OCELOT_AMBIENT);
        } else if (mob instanceof RabbitEntity rabbit && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performRabbitLeap(rabbit, input);
        } else if (mob instanceof FoxEntity fox && actionTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performPredatorBitePounce(player, fox, input, 0.62, 0.54, SoundEvents.ENTITY_FOX_BITE);
        } else if (mob instanceof WolfEntity wolf && actionTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performPredatorBitePounce(player, wolf, input, 0.68, 0.26, SoundEvents.ENTITY_WOLF_GROWL);
        } else if (mob instanceof LlamaEntity llama && actionTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performLlamaSpit(llama, input);
        } else if (mob instanceof GoatEntity goat && actionTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performGoatRam(player, goat, input);
        } else if (mob instanceof SnifferEntity sniffer && rmbTriggered) {
            PassiveMobAbilities.tryStartSnifferDig(comp, sniffer, profile);
        } else if (mob instanceof StriderEntity strider && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performStriderStride(strider, input);
        } else if (mob instanceof FrogEntity frog && actionTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performFrogTongue(player, frog, input);
        } else if (mob instanceof TurtleEntity turtle && rmbTriggered) {
            PassiveMobAbilities.startTurtleShell(comp, turtle, profile);
        } else if (mob instanceof PufferfishEntity puffer && rmbTriggered) {
            PassiveMobAbilities.startPufferfishPuff(comp, puffer, profile);
        } else if (mob instanceof SquidEntity squid && rmbTriggered && squid.isTouchingWater()) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            AquaticAerialMobAbilities.performSquidInkDash(squid, input);
        } else if (mob instanceof DolphinEntity dolphin && rmbTriggered && dolphin.isTouchingWater()) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            AquaticAerialMobAbilities.performWaterSurge(dolphin, input, 1.05, 14, SoundEvents.ENTITY_DOLPHIN_SPLASH);
        } else if (mob instanceof FishEntity fish && rmbTriggered && fish.isTouchingWater()) {
            // Covers TadpoleEntity, CodEntity, SalmonEntity, and TropicalFishEntity
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            AquaticAerialMobAbilities.performWaterSurge(fish, input, 0.92, 8, SoundEvents.ENTITY_DOLPHIN_SWIM);
        } else if (mob instanceof AxolotlEntity axolotl && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            AquaticAerialMobAbilities.performAxolotlPlayDead(comp, axolotl);
        } else if (mob instanceof CamelEntity camel && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performCamelDash(camel, input);
        } else if (mob instanceof SkeletonHorseEntity skeletonHorse && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performEquineLeap(
                    skeletonHorse,
                    input,
                    0.96,
                    0.56,
                    skeletonHorse.isTouchingWater()
                            ? SoundEvents.ENTITY_SKELETON_HORSE_JUMP_WATER
                            : SoundEvents.ENTITY_SKELETON_HORSE_AMBIENT
            );
        } else if (mob instanceof AbstractHorseEntity horse && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performEquineLeap(horse, input, 0.92, 0.62, SoundEvents.ENTITY_HORSE_JUMP);
        } else if (mob instanceof PandaEntity panda && rmbTriggered) {
            PassiveMobAbilities.startPandaRoll(comp, panda, profile, input);
        } else if (mob instanceof PolarBearEntity polarBear && actionTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            comp.setAbilityStateTicks(MobTransientStateHandler.POLAR_BEAR_WARNING_TICKS);
            PassiveMobAbilities.performPolarBearSlam(player, polarBear);
        } else if (mob instanceof SnowGolemEntity snowGolem && actionTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performSnowGolemShoot(snowGolem, input);
        } else if (mob instanceof MooshroomEntity mooshroom && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performLivestockHop(mooshroom, input, SoundEvents.ENTITY_COW_AMBIENT, ParticleTypes.MYCELIUM, 1.15f);
        } else if (mob instanceof CowEntity cow && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performLivestockHop(cow, input, SoundEvents.ENTITY_COW_AMBIENT, ParticleTypes.CLOUD, 1.0f);
        } else if (mob instanceof SheepEntity sheep && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performLivestockHop(sheep, input, SoundEvents.ENTITY_SHEEP_AMBIENT, ParticleTypes.CLOUD, 1.05f);
        } else if (mob instanceof PigEntity pig && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performLivestockHop(pig, input, SoundEvents.ENTITY_PIG_AMBIENT, ParticleTypes.HAPPY_VILLAGER, 1.1f);
        } else if (mob instanceof MerchantEntity merchant && rmbTriggered) {
            comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
            PassiveMobAbilities.performVillagerGreet(merchant);
        } else if (mob instanceof SilverfishEntity silverfish) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                MobCombatHelper.performLungeAttack(player, silverfish, input, 0.85, 0.28, 1.9, SoundEvents.ENTITY_SILVERFISH_STEP);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(10);
                MobCombatHelper.performMeleeStrike(player, silverfish, 1.8, 1.15, 0.25, SoundEvents.ENTITY_SILVERFISH_AMBIENT);
            }
        } else if (mob instanceof EndermiteEntity endermite) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(MobCombatHelper.performTeleportBlink(player, endermite, input, 6.0, SoundEvents.ENTITY_ENDERMITE_STEP)
                        ? profile.abilityCooldownTicks()
                        : 4);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(10);
                MobCombatHelper.performMeleeStrike(player, endermite, 1.8, 1.15, 0.25, SoundEvents.ENTITY_ENDERMITE_AMBIENT);
            }
        } else if (mob instanceof PillagerEntity pillager) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(34);
                MobCombatHelper.performLungeAttack(player, pillager, input, 0.78, 0.24, 2.2, SoundEvents.ENTITY_PILLAGER_AMBIENT);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(14);
                MobCombatHelper.performMeleeStrike(player, pillager, 2.1, 1.25, 0.40, SoundEvents.ENTITY_PILLAGER_HURT);
            }
        } else if (mob instanceof VindicatorEntity vindicator) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                MobCombatHelper.performAxeBreakerDash(player, vindicator, input, SoundEvents.ENTITY_VINDICATOR_AMBIENT);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(14);
                MobCombatHelper.performMeleeStrike(player, vindicator, 2.3, 1.3, 0.50, SoundEvents.ENTITY_VINDICATOR_AMBIENT);
            }
        } else if (mob instanceof EvokerEntity evoker) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                RaidDeepDarkAbilities.performEvokerFangsFan(evoker, input);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(24);
                RaidDeepDarkAbilities.performEvokerFangsLine(evoker, input);
            }
        } else if (mob instanceof VexEntity vex) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                vex.setCharging(true);
                RaidDeepDarkAbilities.performVexPhaseDash(player, vex, input);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(12);
                MobCombatHelper.performMeleeStrike(player, vex, 2.1, 1.2, 0.36, SoundEvents.ENTITY_VEX_HURT);
            }
        } else if (mob instanceof WitchEntity witch) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                RaidDeepDarkAbilities.performWitchSelfPotion(witch);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(22);
                RaidDeepDarkAbilities.performWitchThrowPotion(witch, input);
            }
        } else if (mob instanceof RavagerEntity ravager) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                RaidDeepDarkAbilities.performRavagerRoar(player, ravager, input);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(16);
                MobCombatHelper.performMeleeStrike(player, ravager, 2.8, 1.55, 0.78, SoundEvents.ENTITY_RAVAGER_ATTACK);
            }
        } else if (mob instanceof ZombifiedPiglinEntity pigZombie) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                MobCombatHelper.performLungeAttack(player, pigZombie, input, 0.84, 0.24, 2.4, SoundEvents.ENTITY_ZOMBIFIED_PIGLIN_ANGRY);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(14);
                MobCombatHelper.performMeleeStrike(player, pigZombie, 2.2, 1.3, 0.42, SoundEvents.ENTITY_ZOMBIFIED_PIGLIN_ANGRY);
            }
        } else if (mob instanceof WitherSkeletonEntity witherSkeleton) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                HostileNetherEndAbilities.performWitherCleave(player, witherSkeleton, input);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(15);
                MobCombatHelper.performMeleeStrike(player, witherSkeleton, 2.4, 1.35, 0.46, SoundEvents.ENTITY_WITHER_SKELETON_HURT);
            }
        } else if (mob instanceof PiglinBruteEntity brute) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                MobCombatHelper.performAxeBreakerDash(player, brute, input, SoundEvents.ENTITY_PIGLIN_BRUTE_ANGRY);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(16);
                MobCombatHelper.performMeleeStrike(player, brute, 2.3, 1.35, 0.52, SoundEvents.ENTITY_PIGLIN_BRUTE_ANGRY);
            }
        } else if (mob instanceof PiglinEntity piglin) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(34);
                MobCombatHelper.performLungeAttack(player, piglin, input, 0.78, 0.24, 2.2, SoundEvents.ENTITY_PIGLIN_ANGRY);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(14);
                MobCombatHelper.performMeleeStrike(player, piglin, 2.1, 1.25, 0.40, SoundEvents.ENTITY_PIGLIN_ANGRY);
            }
        } else if (mob instanceof HoglinEntity hoglin) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                MobCombatHelper.performTuskCharge(player, hoglin, input, 0.96, 2.6, 0.46, 1.4, SoundEvents.ENTITY_HOGLIN_ATTACK);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(16);
                MobCombatHelper.performMeleeStrike(player, hoglin, 2.4, 1.4, 0.56, SoundEvents.ENTITY_HOGLIN_ATTACK);
            }
        } else if (mob instanceof ZoglinEntity zoglin) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                MobCombatHelper.performTuskCharge(player, zoglin, input, 1.02, 2.7, 0.52, 2.2, SoundEvents.ENTITY_ZOGLIN_ATTACK);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(15);
                MobCombatHelper.performMeleeStrike(player, zoglin, 2.4, 1.4, 0.62, SoundEvents.ENTITY_ZOGLIN_ATTACK);
            }
        } else if (mob instanceof DrownedEntity drowned) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(30);
                AquaticAerialMobAbilities.performAquaRush(player, drowned, input);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(14);
                MobCombatHelper.performMeleeStrike(player, drowned, 2.1, 1.2, 0.34, SoundEvents.ENTITY_DROWNED_HURT);
            }
        } else if (mob instanceof ZombieEntity zombie) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                MobCombatHelper.performLungeAttack(player, zombie, input, 0.72, 0.22, 2.2, SoundEvents.ENTITY_ZOMBIE_AMBIENT);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(15);
                MobCombatHelper.performMeleeStrike(player, zombie, 2.1, 1.25, 0.36, SoundEvents.ENTITY_ZOMBIE_AMBIENT);
            }
        } else if (mob instanceof AbstractSkeletonEntity skeleton
                && (skeleton instanceof SkeletonEntity || skeleton instanceof StrayEntity)) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(24);
                MobCombatHelper.performLungeAttack(player, skeleton, input, 0.68, 0.22, 2.1, SoundEvents.ENTITY_SKELETON_AMBIENT);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(14);
                MobCombatHelper.performMeleeStrike(player, skeleton, 2.1, 1.25, 0.45, SoundEvents.ENTITY_SKELETON_HURT);
            }
        } else if (mob instanceof SpiderEntity spider) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                MobCombatHelper.performLungeAttack(player, spider, input, 0.86, 0.34, 2.2, SoundEvents.ENTITY_SPIDER_AMBIENT);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(12);
                MobCombatHelper.performMeleeStrike(player, spider, 2.0, 1.2, 0.32, SoundEvents.ENTITY_SPIDER_AMBIENT);
            }
        } else if (mob instanceof SlimeEntity slime) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                HostileOverworldAbilities.performSlimeHeavyStomp(player, slime, input);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(15);
                double sizeReach = 1.8 + slime.getSize() * 0.25;
                HostileOverworldAbilities.performSlimeCrush(player, slime, sizeReach, 1.1 + slime.getSize() * 0.22, false);
            }
        } else if (mob instanceof EndermanEntity enderman) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(MobCombatHelper.performTeleportBlink(player, enderman, input, 16.0, SoundEvents.ENTITY_ENDERMAN_TELEPORT)
                        ? profile.abilityCooldownTicks()
                        : 4);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(16);
                MobCombatHelper.performMeleeStrike(player, enderman, 2.4, 1.35, 0.44, SoundEvents.ENTITY_ENDERMAN_AMBIENT);
            }
        } else if (mob instanceof PhantomEntity phantom) {
            if (rmbTriggered) {
                comp.setAbilityCooldownTicks(profile.abilityCooldownTicks());
                AquaticAerialMobAbilities.performPhantomSwoop(player, phantom, input);
            } else if (input.attackPressed()) {
                comp.setAbilityCooldownTicks(14);
                MobCombatHelper.performMeleeStrike(player, phantom, 2.2, 1.3, 0.35, SoundEvents.ENTITY_PHANTOM_BITE);
            }
        } else if (ProjectionMobRegistry.isGenericFallbackProfile(profile) && input.attackPressed()) {
            comp.setAbilityCooldownTicks(ProjectionMobRegistry.FALLBACK_MELEE_COOLDOWN_TICKS);
            MobCombatHelper.performGenericFallbackMeleeStrike(player, mob);
        }
    }
}
