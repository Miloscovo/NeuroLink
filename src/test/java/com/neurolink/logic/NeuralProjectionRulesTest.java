package com.neurolink.logic;

import com.neurolink.logic.ProjectionMobRegistry.MobProfile;
import net.minecraft.entity.boss.WitherEntity;
import net.minecraft.entity.boss.dragon.EnderDragonEntity;
import net.minecraft.entity.mob.BlazeEntity;
import net.minecraft.entity.mob.CaveSpiderEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.DrownedEntity;
import net.minecraft.entity.mob.ElderGuardianEntity;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.entity.mob.EndermiteEntity;
import net.minecraft.entity.mob.EvokerEntity;
import net.minecraft.entity.mob.GhastEntity;
import net.minecraft.entity.mob.GiantEntity;
import net.minecraft.entity.mob.GuardianEntity;
import net.minecraft.entity.mob.HoglinEntity;
import net.minecraft.entity.mob.HuskEntity;
import net.minecraft.entity.mob.IllusionerEntity;
import net.minecraft.entity.mob.MagmaCubeEntity;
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
import net.minecraft.entity.mob.ZombieHorseEntity;
import net.minecraft.entity.mob.ZombieVillagerEntity;
import net.minecraft.entity.mob.ZombifiedPiglinEntity;
import net.minecraft.entity.passive.AbstractHorseEntity;
import net.minecraft.entity.passive.AllayEntity;
import net.minecraft.entity.passive.AxolotlEntity;
import net.minecraft.entity.passive.BatEntity;
import net.minecraft.entity.passive.BeeEntity;
import net.minecraft.entity.passive.CamelEntity;
import net.minecraft.entity.passive.CatEntity;
import net.minecraft.entity.passive.ChickenEntity;
import net.minecraft.entity.passive.CodEntity;
import net.minecraft.entity.passive.CowEntity;
import net.minecraft.entity.passive.DolphinEntity;
import net.minecraft.entity.passive.DonkeyEntity;
import net.minecraft.entity.passive.FishEntity;
import net.minecraft.entity.passive.FoxEntity;
import net.minecraft.entity.passive.FrogEntity;
import net.minecraft.entity.passive.GlowSquidEntity;
import net.minecraft.entity.passive.GoatEntity;
import net.minecraft.entity.passive.HorseEntity;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.entity.passive.LlamaEntity;
import net.minecraft.entity.passive.MerchantEntity;
import net.minecraft.entity.passive.MooshroomEntity;
import net.minecraft.entity.passive.MuleEntity;
import net.minecraft.entity.passive.OcelotEntity;
import net.minecraft.entity.passive.PandaEntity;
import net.minecraft.entity.passive.ParrotEntity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.passive.PolarBearEntity;
import net.minecraft.entity.passive.PufferfishEntity;
import net.minecraft.entity.passive.RabbitEntity;
import net.minecraft.entity.passive.SalmonEntity;
import net.minecraft.entity.passive.SheepEntity;
import net.minecraft.entity.passive.SnifferEntity;
import net.minecraft.entity.passive.SnowGolemEntity;
import net.minecraft.entity.passive.SquidEntity;
import net.minecraft.entity.passive.StriderEntity;
import net.minecraft.entity.passive.TadpoleEntity;
import net.minecraft.entity.passive.TraderLlamaEntity;
import net.minecraft.entity.passive.TropicalFishEntity;
import net.minecraft.entity.passive.TurtleEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.passive.WanderingTraderEntity;
import net.minecraft.entity.passive.WolfEntity;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class NeuralProjectionRulesTest {
    @Test
    void constantsMatchUnified24BlockScanAndAmethystOutline() {
        assertEquals(24.0, NeuralProjectionRules.LOCK_ON_RANGE, 1e-6);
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
        assertEquals(NeuralChipType.ASSAULT_HIJACK, ProjectionMobRegistry.findByClass(CreeperEntity.class).orElseThrow().requiredChip());
    }

    @Test
    void lightLinkRegistryCoversAllVanillaNonHostileMobsAcrossT2AndT3Identically() {
        List<Class<? extends MobEntity>> expectedLightLinkProfiles = List.of(
                AllayEntity.class,
                BatEntity.class,
                BeeEntity.class,
                ParrotEntity.class,
                ChickenEntity.class,
                CatEntity.class,
                OcelotEntity.class,
                RabbitEntity.class,
                FoxEntity.class,
                WolfEntity.class,
                LlamaEntity.class,
                CamelEntity.class,
                SkeletonHorseEntity.class,
                AbstractHorseEntity.class,
                PandaEntity.class,
                PolarBearEntity.class,
                SnowGolemEntity.class,
                MooshroomEntity.class,
                CowEntity.class,
                SheepEntity.class,
                PigEntity.class,
                MerchantEntity.class,
                GoatEntity.class,
                SnifferEntity.class,
                StriderEntity.class,
                GlowSquidEntity.class,
                SquidEntity.class,
                PufferfishEntity.class,
                TadpoleEntity.class,
                FishEntity.class,
                DolphinEntity.class,
                AxolotlEntity.class,
                FrogEntity.class,
                TurtleEntity.class
        );

        assertEquals(34, expectedLightLinkProfiles.size());
        assertEquals(expectedLightLinkProfiles.size(), ProjectionMobRegistry.getLightLinkProfiles().size());
        for (Class<? extends MobEntity> mobClass : expectedLightLinkProfiles) {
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
        assertEquals("glow_squid", ProjectionMobRegistry.findByClass(GlowSquidEntity.class).orElseThrow().id());
        assertEquals("squid", ProjectionMobRegistry.findByClass(SquidEntity.class).orElseThrow().id());
        assertEquals("pufferfish", ProjectionMobRegistry.findByClass(PufferfishEntity.class).orElseThrow().id());
        assertEquals("tadpole", ProjectionMobRegistry.findByClass(TadpoleEntity.class).orElseThrow().id());
        assertEquals("fish", ProjectionMobRegistry.findByClass(CodEntity.class).orElseThrow().id());
        assertEquals("fish", ProjectionMobRegistry.findByClass(SalmonEntity.class).orElseThrow().id());
        assertEquals("fish", ProjectionMobRegistry.findByClass(TropicalFishEntity.class).orElseThrow().id());
        assertEquals("llama", ProjectionMobRegistry.findByClass(TraderLlamaEntity.class).orElseThrow().id());
        assertEquals("camel", ProjectionMobRegistry.findByClass(CamelEntity.class).orElseThrow().id());
        assertEquals("skeleton_horse", ProjectionMobRegistry.findByClass(SkeletonHorseEntity.class).orElseThrow().id());
        assertEquals("horse", ProjectionMobRegistry.findByClass(HorseEntity.class).orElseThrow().id());
        assertEquals("horse", ProjectionMobRegistry.findByClass(DonkeyEntity.class).orElseThrow().id());
        assertEquals("horse", ProjectionMobRegistry.findByClass(MuleEntity.class).orElseThrow().id());
        assertEquals("horse", ProjectionMobRegistry.findByClass(ZombieHorseEntity.class).orElseThrow().id());
        assertEquals("mooshroom", ProjectionMobRegistry.findByClass(MooshroomEntity.class).orElseThrow().id());
        assertEquals("cow", ProjectionMobRegistry.findByClass(CowEntity.class).orElseThrow().id());
        assertEquals("villager", ProjectionMobRegistry.findByClass(VillagerEntity.class).orElseThrow().id());
        assertEquals("villager", ProjectionMobRegistry.findByClass(WanderingTraderEntity.class).orElseThrow().id());

        // Stage 3 specialized energy costs & movement profiles
        assertEquals(6, ProjectionMobRegistry.findByClass(CamelEntity.class).orElseThrow().energyCostPerSecond());
        assertEquals(6, ProjectionMobRegistry.findByClass(SkeletonHorseEntity.class).orElseThrow().energyCostPerSecond());
        assertEquals(5, ProjectionMobRegistry.findByClass(HorseEntity.class).orElseThrow().energyCostPerSecond());
        assertEquals(5, ProjectionMobRegistry.findByClass(PandaEntity.class).orElseThrow().energyCostPerSecond());
        assertEquals(7, ProjectionMobRegistry.findByClass(PolarBearEntity.class).orElseThrow().energyCostPerSecond());
        assertEquals(4, ProjectionMobRegistry.findByClass(SnowGolemEntity.class).orElseThrow().energyCostPerSecond());
        assertEquals(3, ProjectionMobRegistry.findByClass(MooshroomEntity.class).orElseThrow().energyCostPerSecond());
        assertEquals(3, ProjectionMobRegistry.findByClass(CowEntity.class).orElseThrow().energyCostPerSecond());
        assertEquals(2, ProjectionMobRegistry.findByClass(SheepEntity.class).orElseThrow().energyCostPerSecond());
        assertEquals(2, ProjectionMobRegistry.findByClass(PigEntity.class).orElseThrow().energyCostPerSecond());
        assertEquals(2, ProjectionMobRegistry.findByClass(VillagerEntity.class).orElseThrow().energyCostPerSecond());
        assertEquals(ProjectionMobRegistry.MovementKind.AMPHIBIOUS_3D,
                ProjectionMobRegistry.findByClass(PolarBearEntity.class).orElseThrow().movementKind());
        assertEquals(ProjectionMobRegistry.MovementKind.LAVA_STRIDER,
                ProjectionMobRegistry.findByClass(StriderEntity.class).orElseThrow().movementKind());

        // Assault Hijack Stages 1-3 (Overworld, Nether, Illagers/Elites/Deep Dark) + legacy roster checks
        List<Class<? extends MobEntity>> expectedAssaultProfiles = List.of(
                IronGolemEntity.class,
                CreeperEntity.class,
                SilverfishEntity.class,
                EndermiteEntity.class,
                PillagerEntity.class,
                VindicatorEntity.class,
                WitchEntity.class,
                VexEntity.class,
                EvokerEntity.class,
                ElderGuardianEntity.class,
                GuardianEntity.class,
                ShulkerEntity.class,
                RavagerEntity.class,
                WardenEntity.class,
                ZombifiedPiglinEntity.class,
                WitherSkeletonEntity.class,
                PiglinBruteEntity.class,
                PiglinEntity.class,
                HoglinEntity.class,
                ZoglinEntity.class,
                BlazeEntity.class,
                GhastEntity.class,
                DrownedEntity.class,
                ZombieEntity.class,
                StrayEntity.class,
                SkeletonEntity.class,
                CaveSpiderEntity.class,
                SpiderEntity.class,
                MagmaCubeEntity.class,
                SlimeEntity.class,
                EndermanEntity.class,
                PhantomEntity.class
        );
        assertEquals(expectedAssaultProfiles.size(), ProjectionMobRegistry.getAssaultHijackProfiles().size());
        for (Class<? extends MobEntity> mobClass : expectedAssaultProfiles) {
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
        assertEquals("elder_guardian", ProjectionMobRegistry.findByClass(ElderGuardianEntity.class).orElseThrow().id());
        assertEquals("guardian", ProjectionMobRegistry.findByClass(GuardianEntity.class).orElseThrow().id());
        assertEquals("warden", ProjectionMobRegistry.findByClass(WardenEntity.class).orElseThrow().id());
        assertEquals("shulker", ProjectionMobRegistry.findByClass(ShulkerEntity.class).orElseThrow().id());
        assertEquals("vex", ProjectionMobRegistry.findByClass(VexEntity.class).orElseThrow().id());
        assertEquals("evoker", ProjectionMobRegistry.findByClass(EvokerEntity.class).orElseThrow().id());
        assertEquals("pillager", ProjectionMobRegistry.findByClass(PillagerEntity.class).orElseThrow().id());
        assertEquals("vindicator", ProjectionMobRegistry.findByClass(VindicatorEntity.class).orElseThrow().id());
        assertEquals("witch", ProjectionMobRegistry.findByClass(WitchEntity.class).orElseThrow().id());
        assertEquals("ravager", ProjectionMobRegistry.findByClass(RavagerEntity.class).orElseThrow().id());
        assertEquals("silverfish", ProjectionMobRegistry.findByClass(SilverfishEntity.class).orElseThrow().id());
        assertEquals("endermite", ProjectionMobRegistry.findByClass(EndermiteEntity.class).orElseThrow().id());
        assertEquals(32, ProjectionMobRegistry.findByClass(ElderGuardianEntity.class).orElseThrow().energyCostPerSecond());
        assertEquals(40, ProjectionMobRegistry.findByClass(WardenEntity.class).orElseThrow().energyCostPerSecond());
        assertEquals(ProjectionMobRegistry.MovementKind.AQUATIC_3D,
                ProjectionMobRegistry.findByClass(ElderGuardianEntity.class).orElseThrow().movementKind());
        assertEquals(ProjectionMobRegistry.MovementKind.AQUATIC_3D,
                ProjectionMobRegistry.findByClass(GuardianEntity.class).orElseThrow().movementKind());
        assertEquals(ProjectionMobRegistry.MovementKind.AERIAL_3D,
                ProjectionMobRegistry.findByClass(VexEntity.class).orElseThrow().movementKind());
        assertEquals(ProjectionMobRegistry.MovementKind.GROUND_HEAVY,
                ProjectionMobRegistry.findByClass(ShulkerEntity.class).orElseThrow().movementKind());
        assertTrue(ProjectionMobRegistry.findByClass(VexEntity.class).orElseThrow().immuneToFallDamage());

        assertEquals("zombified_piglin", ProjectionMobRegistry.findByClass(ZombifiedPiglinEntity.class).orElseThrow().id());
        assertEquals("wither_skeleton", ProjectionMobRegistry.findByClass(WitherSkeletonEntity.class).orElseThrow().id());
        assertEquals("piglin_brute", ProjectionMobRegistry.findByClass(PiglinBruteEntity.class).orElseThrow().id());
        assertEquals("piglin", ProjectionMobRegistry.findByClass(PiglinEntity.class).orElseThrow().id());
        assertEquals("hoglin", ProjectionMobRegistry.findByClass(HoglinEntity.class).orElseThrow().id());
        assertEquals("zoglin", ProjectionMobRegistry.findByClass(ZoglinEntity.class).orElseThrow().id());
        assertEquals("blaze", ProjectionMobRegistry.findByClass(BlazeEntity.class).orElseThrow().id());
        assertEquals("ghast", ProjectionMobRegistry.findByClass(GhastEntity.class).orElseThrow().id());
        assertEquals("drowned", ProjectionMobRegistry.findByClass(DrownedEntity.class).orElseThrow().id());
        assertEquals("zombie", ProjectionMobRegistry.findByClass(ZombieEntity.class).orElseThrow().id());
        assertEquals("zombie", ProjectionMobRegistry.findByClass(HuskEntity.class).orElseThrow().id());
        assertEquals("zombie", ProjectionMobRegistry.findByClass(ZombieVillagerEntity.class).orElseThrow().id());
        assertEquals("cave_spider", ProjectionMobRegistry.findByClass(CaveSpiderEntity.class).orElseThrow().id());
        assertEquals("spider", ProjectionMobRegistry.findByClass(SpiderEntity.class).orElseThrow().id());
        assertEquals("magma_cube", ProjectionMobRegistry.findByClass(MagmaCubeEntity.class).orElseThrow().id());
        assertEquals("slime", ProjectionMobRegistry.findByClass(SlimeEntity.class).orElseThrow().id());
        assertEquals(ProjectionMobRegistry.MovementKind.AMPHIBIOUS_3D,
                ProjectionMobRegistry.findByClass(DrownedEntity.class).orElseThrow().movementKind());
        assertEquals(ProjectionMobRegistry.MovementKind.LAVA_STRIDER,
                ProjectionMobRegistry.findByClass(MagmaCubeEntity.class).orElseThrow().movementKind());
        assertEquals(ProjectionMobRegistry.MovementKind.AERIAL_3D,
                ProjectionMobRegistry.findByClass(PhantomEntity.class).orElseThrow().movementKind());
        assertEquals(ProjectionMobRegistry.MovementKind.AERIAL_3D,
                ProjectionMobRegistry.findByClass(BlazeEntity.class).orElseThrow().movementKind());
        assertEquals(ProjectionMobRegistry.MovementKind.AERIAL_3D,
                ProjectionMobRegistry.findByClass(GhastEntity.class).orElseThrow().movementKind());
        assertTrue(ProjectionMobRegistry.findByClass(BlazeEntity.class).orElseThrow().immuneToFallDamage());
        assertTrue(ProjectionMobRegistry.findByClass(GhastEntity.class).orElseThrow().immuneToFallDamage());

        assertTrue(ProjectionMobRegistry.findByClass(WitherEntity.class).isEmpty());
        assertTrue(ProjectionMobRegistry.findByClass(EnderDragonEntity.class).isEmpty());
        assertTrue(ProjectionMobRegistry.findByClass(GiantEntity.class).isEmpty());
        assertTrue(ProjectionMobRegistry.findByClass(IllusionerEntity.class).isEmpty());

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
        MobProfile builtInPig = ProjectionMobRegistry.findByClass(PigEntity.class).orElseThrow();

        // 1. Blacklist overrides built-in profiles and extra tags
        assertTrue(ProjectionMobRegistry.resolveFallbackProfile(
                true, java.util.Optional.of(builtInPig), true, true,
                "minecraft:pig", PigEntity.class, false, false, false, false, 0.25, 0.0
        ).isEmpty());

        // 2. Built-in profile wins over extra tags when not blacklisted
        MobProfile resolvedBuiltIn = ProjectionMobRegistry.resolveFallbackProfile(
                false, java.util.Optional.of(builtInPig), false, true,
                "minecraft:pig", PigEntity.class, false, false, false, false, 0.25, 0.0
        ).orElseThrow();
        assertEquals("pig", resolvedBuiltIn.id());
        assertFalse(ProjectionMobRegistry.isGenericFallbackProfile(resolvedBuiltIn));

        // 3. Modded aerial creature in light_link_extra -> 5 NL/s, AERIAL_3D, fall-immune, PASSIVE
        MobProfile aerialFallback = ProjectionMobRegistry.resolveFallbackProfile(
                false, java.util.Optional.empty(), true, false,
                "modded:sky_moth", MobEntity.class, true, false, false, false, 0.2, 0.6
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
                "modded:abyss_fiend", MobEntity.class, false, true, false, false, 0.3, 0.0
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
