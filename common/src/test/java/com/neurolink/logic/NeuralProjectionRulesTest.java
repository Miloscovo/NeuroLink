package com.neurolink.logic;

import com.neurolink.logic.ProjectionMobRegistry.MobProfile;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.world.entity.GlowSquid;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.AbstractFish;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cod;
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
import net.minecraft.world.entity.animal.Salmon;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.animal.Squid;
import net.minecraft.world.entity.animal.TropicalFish;
import net.minecraft.world.entity.animal.Turtle;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.frog.Tadpole;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.animal.horse.Donkey;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.animal.horse.Mule;
import net.minecraft.world.entity.animal.horse.SkeletonHorse;
import net.minecraft.world.entity.animal.horse.TraderLlama;
import net.minecraft.world.entity.animal.horse.ZombieHorse;
import net.minecraft.world.entity.animal.sniffer.Sniffer;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.CaveSpider;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Endermite;
import net.minecraft.world.entity.monster.Evoker;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Giant;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.monster.Illusioner;
import net.minecraft.world.entity.monster.MagmaCube;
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
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.piglin.PiglinBrute;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.WanderingTrader;

import static org.junit.jupiter.api.Assertions.*;

class NeuralProjectionRulesTest {
    @Test
    void constantsMatchUnified24BlockScanAndAmethystOutline() {
        assertEquals(4.5, NeuralProjectionRules.LOCK_ON_RANGE, 1e-6);
        assertEquals(0xC594F5, NeuralProjectionRules.HIJACK_OUTLINE_COLOR);
    }

    @Test
    void targetEligibilityEnforcesPowerTierChipAndControlAcrossAllCreeperStates() {
        assertEquals(
                NeuralProjectionRules.TargetCheckResult.NO_INTERFACE_OR_POWER,
                NeuralProjectionRules.evaluateEligibility(false, 3, 2, true, false)
        );
        assertEquals(
                NeuralProjectionRules.TargetCheckResult.NEED_HIGHER_TIER,
                NeuralProjectionRules.evaluateEligibility(true, 2, 3, false, false)
        );
        assertEquals(
                NeuralProjectionRules.TargetCheckResult.MISSING_CHIP,
                NeuralProjectionRules.evaluateEligibility(true, 3, 2, false, false)
        );
        assertEquals(
                NeuralProjectionRules.TargetCheckResult.ALREADY_CONTROLLED,
                NeuralProjectionRules.evaluateEligibility(true, 3, 2, true, true)
        );
        assertEquals(
                NeuralProjectionRules.TargetCheckResult.VALID,
                NeuralProjectionRules.evaluateEligibility(true, 3, 3, true, false)
        );
        assertEquals(
                NeuralProjectionRules.TargetCheckResult.VALID,
                NeuralProjectionRules.evaluateEligibility(true, 2, 2, true, false)
        );
        assertEquals(NeuralChipType.ASSAULT_HIJACK, ProjectionMobRegistry.findByClass(Creeper.class).orElseThrow().requiredChip());
    }

    @Test
    void lightLinkRegistryCoversAllVanillaNonHostileMobsAcrossT2AndT3Identically() {
        List<Class<? extends Mob>> expectedLightLinkProfiles = List.of(
                Allay.class,
                Bat.class,
                Bee.class,
                Parrot.class,
                Chicken.class,
                Cat.class,
                Ocelot.class,
                Rabbit.class,
                Fox.class,
                Wolf.class,
                Llama.class,
                Camel.class,
                SkeletonHorse.class,
                AbstractHorse.class,
                Panda.class,
                PolarBear.class,
                SnowGolem.class,
                MushroomCow.class,
                Cow.class,
                Sheep.class,
                Pig.class,
                AbstractVillager.class,
                Goat.class,
                Sniffer.class,
                Strider.class,
                GlowSquid.class,
                Squid.class,
                Pufferfish.class,
                Tadpole.class,
                AbstractFish.class,
                Dolphin.class,
                Axolotl.class,
                Frog.class,
                Turtle.class
        );

        assertEquals(34, expectedLightLinkProfiles.size());
        assertEquals(expectedLightLinkProfiles.size(), ProjectionMobRegistry.getLightLinkProfiles().size());
        for (Class<? extends Mob> mobClass : expectedLightLinkProfiles) {
            MobProfile profile = ProjectionMobRegistry.findByClass(mobClass).orElseThrow();
            assertEquals(NeuralChipType.LIGHT_LINK, profile.requiredChip());
            assertTrue(profile.energyCostPerSecond() >= 2 && profile.energyCostPerSecond() <= 8,
                    "Unexpected Light Link cost for " + profile.id());
            assertTrue(profile.moveSpeed() > 0.0);
            assertNotNull(profile.abilityKey());

            // T2 and T3 unlock the exact same Light Link roster; T1 stays blocked
            assertEquals(
                    NeuralProjectionRules.TargetCheckResult.NEED_HIGHER_TIER,
                    NeuralProjectionRules.evaluateEligibility(true, 1, profile.requiredChip().tier(), true, false)
            );
            assertEquals(
                    NeuralProjectionRules.TargetCheckResult.VALID,
                    NeuralProjectionRules.evaluateEligibility(true, 2, profile.requiredChip().tier(), true, false)
            );
            assertEquals(
                    NeuralProjectionRules.TargetCheckResult.VALID,
                    NeuralProjectionRules.evaluateEligibility(true, 3, profile.requiredChip().tier(), true, false)
            );
        }

        // Subclass precedence & family inheritance checks
        assertEquals("glow_squid", ProjectionMobRegistry.findByClass(GlowSquid.class).orElseThrow().id());
        assertEquals("squid", ProjectionMobRegistry.findByClass(Squid.class).orElseThrow().id());
        assertEquals("pufferfish", ProjectionMobRegistry.findByClass(Pufferfish.class).orElseThrow().id());
        assertEquals("tadpole", ProjectionMobRegistry.findByClass(Tadpole.class).orElseThrow().id());
        assertEquals("fish", ProjectionMobRegistry.findByClass(Cod.class).orElseThrow().id());
        assertEquals("fish", ProjectionMobRegistry.findByClass(Salmon.class).orElseThrow().id());
        assertEquals("fish", ProjectionMobRegistry.findByClass(TropicalFish.class).orElseThrow().id());
        assertEquals("llama", ProjectionMobRegistry.findByClass(TraderLlama.class).orElseThrow().id());
        assertEquals("camel", ProjectionMobRegistry.findByClass(Camel.class).orElseThrow().id());
        assertEquals("skeleton_horse", ProjectionMobRegistry.findByClass(SkeletonHorse.class).orElseThrow().id());
        assertEquals("horse", ProjectionMobRegistry.findByClass(Horse.class).orElseThrow().id());
        assertEquals("horse", ProjectionMobRegistry.findByClass(Donkey.class).orElseThrow().id());
        assertEquals("horse", ProjectionMobRegistry.findByClass(Mule.class).orElseThrow().id());
        assertEquals("horse", ProjectionMobRegistry.findByClass(ZombieHorse.class).orElseThrow().id());
        assertEquals("mooshroom", ProjectionMobRegistry.findByClass(MushroomCow.class).orElseThrow().id());
        assertEquals("cow", ProjectionMobRegistry.findByClass(Cow.class).orElseThrow().id());
        assertEquals("villager", ProjectionMobRegistry.findByClass(Villager.class).orElseThrow().id());
        assertEquals("villager", ProjectionMobRegistry.findByClass(WanderingTrader.class).orElseThrow().id());

        // Stage 3 specialized energy costs & movement profiles
        assertEquals(6, ProjectionMobRegistry.findByClass(Camel.class).orElseThrow().energyCostPerSecond());
        assertEquals(6, ProjectionMobRegistry.findByClass(SkeletonHorse.class).orElseThrow().energyCostPerSecond());
        assertEquals(5, ProjectionMobRegistry.findByClass(Horse.class).orElseThrow().energyCostPerSecond());
        assertEquals(5, ProjectionMobRegistry.findByClass(Panda.class).orElseThrow().energyCostPerSecond());
        assertEquals(7, ProjectionMobRegistry.findByClass(PolarBear.class).orElseThrow().energyCostPerSecond());
        assertEquals(4, ProjectionMobRegistry.findByClass(SnowGolem.class).orElseThrow().energyCostPerSecond());
        assertEquals(3, ProjectionMobRegistry.findByClass(MushroomCow.class).orElseThrow().energyCostPerSecond());
        assertEquals(3, ProjectionMobRegistry.findByClass(Cow.class).orElseThrow().energyCostPerSecond());
        assertEquals(2, ProjectionMobRegistry.findByClass(Sheep.class).orElseThrow().energyCostPerSecond());
        assertEquals(2, ProjectionMobRegistry.findByClass(Pig.class).orElseThrow().energyCostPerSecond());
        assertEquals(2, ProjectionMobRegistry.findByClass(Villager.class).orElseThrow().energyCostPerSecond());
        assertEquals(ProjectionMobRegistry.MovementKind.AMPHIBIOUS_3D,
                ProjectionMobRegistry.findByClass(PolarBear.class).orElseThrow().movementKind());
        assertEquals(ProjectionMobRegistry.MovementKind.LAVA_STRIDER,
                ProjectionMobRegistry.findByClass(Strider.class).orElseThrow().movementKind());

        // Assault Hijack Stages 1-3 (Overworld, Nether, Illagers/Elites/Deep Dark) + legacy roster checks
        List<Class<? extends Mob>> expectedAssaultProfiles = List.of(
                IronGolem.class,
                Creeper.class,
                Silverfish.class,
                Endermite.class,
                Pillager.class,
                Vindicator.class,
                Witch.class,
                Vex.class,
                Evoker.class,
                ElderGuardian.class,
                Guardian.class,
                Shulker.class,
                Ravager.class,
                Warden.class,
                ZombifiedPiglin.class,
                WitherSkeleton.class,
                PiglinBrute.class,
                Piglin.class,
                Hoglin.class,
                Zoglin.class,
                Blaze.class,
                Ghast.class,
                Drowned.class,
                Zombie.class,
                Stray.class,
                Skeleton.class,
                CaveSpider.class,
                Spider.class,
                MagmaCube.class,
                Slime.class,
                EnderMan.class,
                Phantom.class
        );
        assertEquals(expectedAssaultProfiles.size(), ProjectionMobRegistry.getAssaultHijackProfiles().size());
        for (Class<? extends Mob> mobClass : expectedAssaultProfiles) {
            MobProfile profile = ProjectionMobRegistry.findByClass(mobClass).orElseThrow();
            assertEquals(NeuralChipType.ASSAULT_HIJACK, profile.requiredChip());
            assertTrue(profile.energyCostPerSecond() >= 8 && profile.energyCostPerSecond() <= 40,
                    "Unexpected Assault Hijack cost for " + profile.id());
            assertNotNull(profile.abilityKey());

            // T2 stays blocked; T3 unlocks all Assault Hijack profiles
            assertEquals(
                    NeuralProjectionRules.TargetCheckResult.NEED_HIGHER_TIER,
                    NeuralProjectionRules.evaluateEligibility(true, 2, profile.requiredChip().tier(), true, false)
            );
            assertEquals(
                    NeuralProjectionRules.TargetCheckResult.VALID,
                    NeuralProjectionRules.evaluateEligibility(true, 3, profile.requiredChip().tier(), true, false)
            );
        }

        // Subclass inheritance & Stage 3 elite profiles / Boss exclusions
        assertEquals("elder_guardian", ProjectionMobRegistry.findByClass(ElderGuardian.class).orElseThrow().id());
        assertEquals("guardian", ProjectionMobRegistry.findByClass(Guardian.class).orElseThrow().id());
        assertEquals("warden", ProjectionMobRegistry.findByClass(Warden.class).orElseThrow().id());
        assertEquals("shulker", ProjectionMobRegistry.findByClass(Shulker.class).orElseThrow().id());
        assertEquals("vex", ProjectionMobRegistry.findByClass(Vex.class).orElseThrow().id());
        assertEquals("evoker", ProjectionMobRegistry.findByClass(Evoker.class).orElseThrow().id());
        assertEquals("pillager", ProjectionMobRegistry.findByClass(Pillager.class).orElseThrow().id());
        assertEquals("vindicator", ProjectionMobRegistry.findByClass(Vindicator.class).orElseThrow().id());
        assertEquals("witch", ProjectionMobRegistry.findByClass(Witch.class).orElseThrow().id());
        assertEquals("ravager", ProjectionMobRegistry.findByClass(Ravager.class).orElseThrow().id());
        assertEquals("silverfish", ProjectionMobRegistry.findByClass(Silverfish.class).orElseThrow().id());
        assertEquals("endermite", ProjectionMobRegistry.findByClass(Endermite.class).orElseThrow().id());
        assertEquals(32, ProjectionMobRegistry.findByClass(ElderGuardian.class).orElseThrow().energyCostPerSecond());
        assertEquals(40, ProjectionMobRegistry.findByClass(Warden.class).orElseThrow().energyCostPerSecond());
        assertEquals(ProjectionMobRegistry.MovementKind.AQUATIC_3D,
                ProjectionMobRegistry.findByClass(ElderGuardian.class).orElseThrow().movementKind());
        assertEquals(ProjectionMobRegistry.MovementKind.AQUATIC_3D,
                ProjectionMobRegistry.findByClass(Guardian.class).orElseThrow().movementKind());
        assertEquals(ProjectionMobRegistry.MovementKind.AERIAL_3D,
                ProjectionMobRegistry.findByClass(Vex.class).orElseThrow().movementKind());
        assertEquals(ProjectionMobRegistry.MovementKind.GROUND_HEAVY,
                ProjectionMobRegistry.findByClass(Shulker.class).orElseThrow().movementKind());
        assertTrue(ProjectionMobRegistry.findByClass(Vex.class).orElseThrow().immuneToFallDamage());

        assertEquals("zombified_piglin", ProjectionMobRegistry.findByClass(ZombifiedPiglin.class).orElseThrow().id());
        assertEquals("wither_skeleton", ProjectionMobRegistry.findByClass(WitherSkeleton.class).orElseThrow().id());
        assertEquals("piglin_brute", ProjectionMobRegistry.findByClass(PiglinBrute.class).orElseThrow().id());
        assertEquals("piglin", ProjectionMobRegistry.findByClass(Piglin.class).orElseThrow().id());
        assertEquals("hoglin", ProjectionMobRegistry.findByClass(Hoglin.class).orElseThrow().id());
        assertEquals("zoglin", ProjectionMobRegistry.findByClass(Zoglin.class).orElseThrow().id());
        assertEquals("blaze", ProjectionMobRegistry.findByClass(Blaze.class).orElseThrow().id());
        assertEquals("ghast", ProjectionMobRegistry.findByClass(Ghast.class).orElseThrow().id());
        assertEquals("drowned", ProjectionMobRegistry.findByClass(Drowned.class).orElseThrow().id());
        assertEquals("zombie", ProjectionMobRegistry.findByClass(Zombie.class).orElseThrow().id());
        assertEquals("zombie", ProjectionMobRegistry.findByClass(Husk.class).orElseThrow().id());
        assertEquals("zombie", ProjectionMobRegistry.findByClass(ZombieVillager.class).orElseThrow().id());
        assertEquals("cave_spider", ProjectionMobRegistry.findByClass(CaveSpider.class).orElseThrow().id());
        assertEquals("spider", ProjectionMobRegistry.findByClass(Spider.class).orElseThrow().id());
        assertEquals("magma_cube", ProjectionMobRegistry.findByClass(MagmaCube.class).orElseThrow().id());
        assertEquals("slime", ProjectionMobRegistry.findByClass(Slime.class).orElseThrow().id());
        assertEquals(ProjectionMobRegistry.MovementKind.AMPHIBIOUS_3D,
                ProjectionMobRegistry.findByClass(Drowned.class).orElseThrow().movementKind());
        assertEquals(ProjectionMobRegistry.MovementKind.LAVA_STRIDER,
                ProjectionMobRegistry.findByClass(MagmaCube.class).orElseThrow().movementKind());
        assertEquals(ProjectionMobRegistry.MovementKind.AERIAL_3D,
                ProjectionMobRegistry.findByClass(Phantom.class).orElseThrow().movementKind());
        assertEquals(ProjectionMobRegistry.MovementKind.AERIAL_3D,
                ProjectionMobRegistry.findByClass(Blaze.class).orElseThrow().movementKind());
        assertEquals(ProjectionMobRegistry.MovementKind.AERIAL_3D,
                ProjectionMobRegistry.findByClass(Ghast.class).orElseThrow().movementKind());
        assertTrue(ProjectionMobRegistry.findByClass(Blaze.class).orElseThrow().immuneToFallDamage());
        assertTrue(ProjectionMobRegistry.findByClass(Ghast.class).orElseThrow().immuneToFallDamage());

        assertTrue(ProjectionMobRegistry.findByClass(WitherBoss.class).isEmpty());
        assertTrue(ProjectionMobRegistry.findByClass(EnderDragon.class).isEmpty());
        assertTrue(ProjectionMobRegistry.findByClass(Giant.class).isEmpty());
        assertTrue(ProjectionMobRegistry.findByClass(Illusioner.class).isEmpty());

        Set<String> uniqueIds = new HashSet<>();
        for (MobProfile p : ProjectionMobRegistry.getAllProfiles()) {
            assertTrue(uniqueIds.add(p.id()), "Duplicate profile id: " + p.id());
        }
    }

    @Test
    void creativeOrSpectatorBodyGrantsMobImmunityWhilePreservingAdminCleanup() {
        assertFalse(NeuralProjectionRules.shouldOwnerHaveImmunity(false, false, false));
        assertTrue(NeuralProjectionRules.shouldOwnerHaveImmunity(true, false, true));
        assertTrue(NeuralProjectionRules.shouldOwnerHaveImmunity(false, true, true));
        assertTrue(NeuralProjectionRules.shouldOwnerHaveImmunity(false, false, true));

        // Unprotected bodies take all valid incoming damage normally
        assertTrue(NeuralProjectionRules.shouldAllowBodyDamage(false, false, false));

        // Protected bodies block mob/environmental damage while preserving /kill, void, and Creative cleanup
        assertFalse(NeuralProjectionRules.shouldAllowBodyDamage(true, false, false));
        assertTrue(NeuralProjectionRules.shouldAllowBodyDamage(true, true, false));
        assertTrue(NeuralProjectionRules.shouldAllowBodyDamage(true, false, true));
    }

    @Test
    void tagPriorityAndThirdPartyFallbackProfileResolutionEnforceBlacklistAndInferMovement() {
        MobProfile builtInPig = ProjectionMobRegistry.findByClass(Pig.class).orElseThrow();

        // 1. Blacklist overrides built-in profiles and extra tags
        assertTrue(ProjectionMobRegistry.resolveFallbackProfile(
                true, java.util.Optional.of(builtInPig), true, true,
                "minecraft:pig", Pig.class, false, false, false, false, 0.25, 0.0
        ).isEmpty());

        // 2. Built-in profile wins over extra tags when not blacklisted
        MobProfile resolvedBuiltIn = ProjectionMobRegistry.resolveFallbackProfile(
                false, java.util.Optional.of(builtInPig), false, true,
                "minecraft:pig", Pig.class, false, false, false, false, 0.25, 0.0
        ).orElseThrow();
        assertEquals("pig", resolvedBuiltIn.id());
        assertFalse(ProjectionMobRegistry.isGenericFallbackProfile(resolvedBuiltIn));

        // 3. Modded aerial creature in light_link_extra -> 5 NL/s, AERIAL_3D, fall-immune, PASSIVE
        MobProfile aerialFallback = ProjectionMobRegistry.resolveFallbackProfile(
                false, java.util.Optional.empty(), true, false,
                "modded:sky_moth", Mob.class, true, false, false, false, 0.2, 0.6
        ).orElseThrow();
        assertTrue(ProjectionMobRegistry.isGenericFallbackProfile(aerialFallback));
        assertEquals(NeuralChipType.LIGHT_LINK, aerialFallback.requiredChip());
        assertEquals(5, aerialFallback.energyCostPerSecond());
        assertEquals(ProjectionMobRegistry.MovementKind.AERIAL_3D, aerialFallback.movementKind());
        assertTrue(aerialFallback.immuneToFallDamage());
        assertEquals(ProjectionMobRegistry.CockpitAbilityInput.PASSIVE, aerialFallback.abilityInput());

        // 4. Modded hostile in assault_hijack_extra -> 14 NL/s, AQUATIC_3D when aquatic
        MobProfile aquaticAssault = ProjectionMobRegistry.resolveFallbackProfile(
                false, java.util.Optional.empty(), false, true,
                "modded:abyss_fiend", Mob.class, false, true, false, false, 0.3, 0.0
        ).orElseThrow();
        assertTrue(ProjectionMobRegistry.isGenericFallbackProfile(aquaticAssault));
        assertEquals(NeuralChipType.ASSAULT_HIJACK, aquaticAssault.requiredChip());
        assertEquals(14, aquaticAssault.energyCostPerSecond());
        assertEquals(ProjectionMobRegistry.MovementKind.AQUATIC_3D, aquaticAssault.movementKind());
        assertTrue(aquaticAssault.immuneToFallDamage());

        // 5. Custom overload config parameters apply deterministically
        assertEquals(90.0, OverloadCalculator.stepOverload(100.0, 0.0, 1.0, 10.0), 1e-6);
        assertEquals(20.0, OverloadCalculator.applyDamageSpike(0.0, 5.0f, 4.0), 1e-6);
        assertEquals(35.0, OverloadCalculator.applyDamageSpike(10.0, 5.0f, 5.0), 1e-6);
    }

    @Test
    void returnLocationPrefersActiveTicketThenPersistedNbtThenCurrentPlayer() {
        NeuralProjectionRules.ReturnLocation fromTicket = NeuralProjectionRules.resolveReturnLocation(
                true, "minecraft:overworld", 10.5, 64.0, -20.5, 90.0f,
                true, "minecraft:the_nether", 1.0, 70.0, 2.0, 180.0f,
                "minecraft:the_end", 50.0, 80.0, 50.0, 0.0f
        );
        assertEquals(NeuralProjectionRules.ReturnSource.ACTIVE_TICKET, fromTicket.source());
        assertEquals("minecraft:overworld", fromTicket.dimensionId());
        assertEquals(10.5, fromTicket.x(), 1e-6);
        assertEquals(90.0f, fromTicket.yaw(), 1e-6f);

        NeuralProjectionRules.ReturnLocation fromNbt = NeuralProjectionRules.resolveReturnLocation(
                false, null, 0.0, 0.0, 0.0, 0.0f,
                true, "minecraft:the_nether", 1.0, 70.0, 2.0, 180.0f,
                "minecraft:overworld", 50.0, 80.0, 50.0, 0.0f
        );
        assertEquals(NeuralProjectionRules.ReturnSource.PERSISTED_NBT, fromNbt.source());
        assertEquals("minecraft:the_nether", fromNbt.dimensionId());
        assertEquals(70.0, fromNbt.y(), 1e-6);
        assertEquals(180.0f, fromNbt.yaw(), 1e-6f);

        NeuralProjectionRules.ReturnLocation fallbackPlayer = NeuralProjectionRules.resolveReturnLocation(
                false, null, 0.0, 0.0, 0.0, 0.0f,
                false, null, 0.0, 0.0, 0.0, 0.0f,
                "minecraft:overworld", 50.0, 80.0, 50.0, 45.0f
        );
        assertEquals(NeuralProjectionRules.ReturnSource.CURRENT_PLAYER, fallbackPlayer.source());
        assertEquals("minecraft:overworld", fallbackPlayer.dimensionId());
        assertEquals(50.0, fallbackPlayer.x(), 1e-6);
        assertEquals(45.0f, fallbackPlayer.yaw(), 1e-6f);

        // Blank dimension or NaN coordinates safely fall through to the next tier
        NeuralProjectionRules.ReturnLocation corruptNbt = NeuralProjectionRules.resolveReturnLocation(
                false, null, 0.0, 0.0, 0.0, 0.0f,
                true, "", Double.NaN, 70.0, 2.0, 180.0f,
                "minecraft:overworld", 12.0, 65.0, -4.0, -90.0f
        );
        assertEquals(NeuralProjectionRules.ReturnSource.CURRENT_PLAYER, corruptNbt.source());
        assertEquals(12.0, corruptNbt.x(), 1e-6);
    }
}
