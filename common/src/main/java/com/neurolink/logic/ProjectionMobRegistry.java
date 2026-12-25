package com.neurolink.logic;

import com.neurolink.logic.DatapackProjectionProfile.AbilitySpec;
import com.neurolink.logic.DatapackProjectionProfile.CustomProfileEntry;
import com.neurolink.registry.ModTags;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.GlowSquid;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.AbstractFish;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Dolphin;
import net.minecraft.world.entity.animal.FlyingAnimal;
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
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.frog.Tadpole;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.animal.horse.SkeletonHorse;
import net.minecraft.world.entity.animal.sniffer.Sniffer;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.CaveSpider;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Endermite;
import net.minecraft.world.entity.monster.Evoker;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Guardian;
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
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.piglin.PiglinBrute;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.npc.AbstractVillager;

public final class ProjectionMobRegistry {
    public enum MovementKind {
        AERIAL_3D,
        GROUND_GLIDE,
        GROUND_AGILE,
        AQUATIC_3D,
        AMPHIBIOUS_3D,
        LAVA_STRIDER,
        GROUND_HEAVY
    }

    public enum CockpitAbilityInput {
        PASSIVE,
        ATTACK,
        USE,
        ATTACK_OR_USE
    }

    public record MobProfile(
            String id,
            Class<? extends Mob> mobClass,
            NeuralChipType requiredChip,
            int energyCostPerSecond,
            MovementKind movementKind,
            double moveSpeed,
            double verticalSpeed,
            double jumpVelocity,
            boolean immuneToFallDamage,
            int abilityCooldownTicks,
            String abilityKey,
            CockpitAbilityInput abilityInput
    ) {
    }

    // Specific subclasses (GlowSquidEntity, PufferfishEntity, TadpoleEntity) must precede parent classes.
    private static final List<MobProfile> PROFILES = List.of(
            // Stage 1 Light Link: Aerial scouts
            new MobProfile(
                    "allay", Allay.class, NeuralChipType.LIGHT_LINK,
                    NeuralEnergyRules.PROJECTION_ALLAY_COST, MovementKind.AERIAL_3D,
                    0.42, 0.34, 0.0, true, 0, "hud.neurolink.cockpit.allay_active", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "bat", Bat.class, NeuralChipType.LIGHT_LINK,
                    3, MovementKind.AERIAL_3D,
                    0.38, 0.32, 0.0, true, 0, "hud.neurolink.cockpit.skill_bat", CockpitAbilityInput.PASSIVE
            ),
            new MobProfile(
                    "bee", Bee.class, NeuralChipType.LIGHT_LINK,
                    5, MovementKind.AERIAL_3D,
                    0.44, 0.34, 0.0, true, 30, "hud.neurolink.cockpit.skill_bee", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "parrot", Parrot.class, NeuralChipType.LIGHT_LINK,
                    4, MovementKind.AERIAL_3D,
                    0.46, 0.36, 0.0, true, 20, "hud.neurolink.cockpit.skill_parrot", CockpitAbilityInput.USE
            ),

            // Stage 1 + 2 Light Link: Terrestrial & Lava scouts/companions
            new MobProfile(
                    "chicken", Chicken.class, NeuralChipType.LIGHT_LINK,
                    3, MovementKind.GROUND_GLIDE,
                    0.24, 0.08, 0.42, true, 40, "hud.neurolink.cockpit.skill_chicken", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "cat", Cat.class, NeuralChipType.LIGHT_LINK,
                    4, MovementKind.GROUND_AGILE,
                    0.31, 0.14, 0.46, true, 30, "hud.neurolink.cockpit.skill_cat", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "ocelot", Ocelot.class, NeuralChipType.LIGHT_LINK,
                    4, MovementKind.GROUND_AGILE,
                    0.34, 0.14, 0.48, true, 30, "hud.neurolink.cockpit.skill_ocelot", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "rabbit", Rabbit.class, NeuralChipType.LIGHT_LINK,
                    3, MovementKind.GROUND_AGILE,
                    0.30, 0.14, 0.56, false, 20, "hud.neurolink.cockpit.skill_rabbit", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "fox", Fox.class, NeuralChipType.LIGHT_LINK,
                    5, MovementKind.GROUND_AGILE,
                    0.32, 0.14, 0.50, false, 40, "hud.neurolink.cockpit.skill_fox", CockpitAbilityInput.ATTACK_OR_USE
            ),
            new MobProfile(
                    "wolf", Wolf.class, NeuralChipType.LIGHT_LINK,
                    5, MovementKind.GROUND_AGILE,
                    0.33, 0.14, 0.45, false, 24, "hud.neurolink.cockpit.skill_wolf", CockpitAbilityInput.ATTACK_OR_USE
            ),
            new MobProfile(
                    "llama", Llama.class, NeuralChipType.LIGHT_LINK,
                    5, MovementKind.GROUND_AGILE,
                    0.25, 0.14, 0.42, false, 30, "hud.neurolink.cockpit.skill_llama", CockpitAbilityInput.ATTACK_OR_USE
            ),
            new MobProfile(
                    "camel", Camel.class, NeuralChipType.LIGHT_LINK,
                    6, MovementKind.GROUND_AGILE,
                    0.28, 0.14, 0.42, false, 50, "hud.neurolink.cockpit.skill_camel", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "skeleton_horse", SkeletonHorse.class, NeuralChipType.LIGHT_LINK,
                    6, MovementKind.GROUND_AGILE,
                    0.36, 0.16, 0.62, false, 30, "hud.neurolink.cockpit.skill_skeleton_horse", CockpitAbilityInput.USE
            ),
            // AbstractHorseEntity follows LlamaEntity, CamelEntity, and SkeletonHorseEntity so those specializations keep priority.
            new MobProfile(
                    "horse", AbstractHorse.class, NeuralChipType.LIGHT_LINK,
                    5, MovementKind.GROUND_AGILE,
                    0.42, 0.14, 0.68, false, 30, "hud.neurolink.cockpit.skill_horse", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "panda", Panda.class, NeuralChipType.LIGHT_LINK,
                    5, MovementKind.GROUND_AGILE,
                    0.24, 0.14, 0.42, false, 70, "hud.neurolink.cockpit.skill_panda", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "polar_bear", PolarBear.class, NeuralChipType.LIGHT_LINK,
                    7, MovementKind.AMPHIBIOUS_3D,
                    0.32, 0.24, 0.44, true, 40, "hud.neurolink.cockpit.skill_polar_bear", CockpitAbilityInput.ATTACK_OR_USE
            ),
            new MobProfile(
                    "snow_golem", SnowGolem.class, NeuralChipType.LIGHT_LINK,
                    4, MovementKind.GROUND_AGILE,
                    0.24, 0.14, 0.40, false, 16, "hud.neurolink.cockpit.skill_snow_golem", CockpitAbilityInput.ATTACK_OR_USE
            ),
            new MobProfile(
                    "mooshroom", MushroomCow.class, NeuralChipType.LIGHT_LINK,
                    3, MovementKind.GROUND_AGILE,
                    0.22, 0.14, 0.40, false, 40, "hud.neurolink.cockpit.skill_mooshroom", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "cow", Cow.class, NeuralChipType.LIGHT_LINK,
                    3, MovementKind.GROUND_AGILE,
                    0.22, 0.14, 0.40, false, 40, "hud.neurolink.cockpit.skill_cow", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "sheep", Sheep.class, NeuralChipType.LIGHT_LINK,
                    2, MovementKind.GROUND_AGILE,
                    0.23, 0.14, 0.40, false, 40, "hud.neurolink.cockpit.skill_sheep", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "pig", Pig.class, NeuralChipType.LIGHT_LINK,
                    2, MovementKind.GROUND_AGILE,
                    0.24, 0.14, 0.40, false, 40, "hud.neurolink.cockpit.skill_pig", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "villager", AbstractVillager.class, NeuralChipType.LIGHT_LINK,
                    2, MovementKind.GROUND_AGILE,
                    0.26, 0.14, 0.42, false, 30, "hud.neurolink.cockpit.skill_villager", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "goat", Goat.class, NeuralChipType.LIGHT_LINK,
                    7, MovementKind.GROUND_AGILE,
                    0.29, 0.14, 0.66, false, 50, "hud.neurolink.cockpit.skill_goat", CockpitAbilityInput.ATTACK_OR_USE
            ),
            new MobProfile(
                    "sniffer", Sniffer.class, NeuralChipType.LIGHT_LINK,
                    6, MovementKind.GROUND_AGILE,
                    0.19, 0.14, 0.36, false, 400, "hud.neurolink.cockpit.skill_sniffer", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "strider", Strider.class, NeuralChipType.LIGHT_LINK,
                    6, MovementKind.LAVA_STRIDER,
                    0.30, 0.14, 0.40, false, 30, "hud.neurolink.cockpit.skill_strider", CockpitAbilityInput.USE
            ),

            // Stage 1 + 2 Light Link: Aquatic & amphibious
            new MobProfile(
                    "glow_squid", GlowSquid.class, NeuralChipType.LIGHT_LINK,
                    4, MovementKind.AQUATIC_3D,
                    0.34, 0.28, 0.36, false, 50, "hud.neurolink.cockpit.skill_glow_squid", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "squid", Squid.class, NeuralChipType.LIGHT_LINK,
                    4, MovementKind.AQUATIC_3D,
                    0.34, 0.28, 0.36, false, 50, "hud.neurolink.cockpit.skill_squid", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "pufferfish", Pufferfish.class, NeuralChipType.LIGHT_LINK,
                    4, MovementKind.AQUATIC_3D,
                    0.30, 0.24, 0.30, false, 100, "hud.neurolink.cockpit.skill_pufferfish", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "tadpole", Tadpole.class, NeuralChipType.LIGHT_LINK,
                    2, MovementKind.AQUATIC_3D,
                    0.34, 0.28, 0.32, false, 30, "hud.neurolink.cockpit.skill_tadpole", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "fish", AbstractFish.class, NeuralChipType.LIGHT_LINK,
                    2, MovementKind.AQUATIC_3D,
                    0.36, 0.28, 0.32, false, 30, "hud.neurolink.cockpit.skill_fish", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "dolphin", Dolphin.class, NeuralChipType.LIGHT_LINK,
                    7, MovementKind.AQUATIC_3D,
                    0.52, 0.38, 0.52, false, 40, "hud.neurolink.cockpit.skill_dolphin", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "axolotl", Axolotl.class, NeuralChipType.LIGHT_LINK,
                    5, MovementKind.AMPHIBIOUS_3D,
                    0.32, 0.28, 0.40, false, 80, "hud.neurolink.cockpit.skill_axolotl", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "frog", Frog.class, NeuralChipType.LIGHT_LINK,
                    4, MovementKind.AMPHIBIOUS_3D,
                    0.34, 0.26, 0.68, false, 30, "hud.neurolink.cockpit.skill_frog", CockpitAbilityInput.ATTACK_OR_USE
            ),
            new MobProfile(
                    "turtle", Turtle.class, NeuralChipType.LIGHT_LINK,
                    4, MovementKind.AMPHIBIOUS_3D,
                    0.30, 0.24, 0.34, false, 120, "hud.neurolink.cockpit.skill_turtle", CockpitAbilityInput.USE
            ),

            // Assault Hijack (Tier 3)
            new MobProfile(
                    "iron_golem", IronGolem.class, NeuralChipType.ASSAULT_HIJACK,
                    NeuralEnergyRules.PROJECTION_GOLEM_COST, MovementKind.GROUND_HEAVY,
                    0.21, 0.14, 0.0, false, 24, "hud.neurolink.golem_ready", CockpitAbilityInput.ATTACK
            ),
            new MobProfile(
                    "creeper", Creeper.class, NeuralChipType.ASSAULT_HIJACK,
                    NeuralEnergyRules.PROJECTION_CREEPER_COST, MovementKind.GROUND_AGILE,
                    0.23, 0.14, 0.42, false, 0, "hud.neurolink.creeper_fuse", CockpitAbilityInput.PASSIVE
            ),
            // Assault Hijack Stage 3: Illagers, Raid, Relic Elites & Deep Dark (ElderGuardian precedes Guardian)
            new MobProfile(
                    "silverfish", Silverfish.class, NeuralChipType.ASSAULT_HIJACK,
                    9, MovementKind.GROUND_AGILE,
                    0.29, 0.14, 0.40, false, 32, "hud.neurolink.cockpit.skill_silverfish", CockpitAbilityInput.ATTACK_OR_USE
            ),
            new MobProfile(
                    "endermite", Endermite.class, NeuralChipType.ASSAULT_HIJACK,
                    10, MovementKind.GROUND_AGILE,
                    0.29, 0.14, 0.40, false, 44, "hud.neurolink.cockpit.skill_endermite", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "pillager", Pillager.class, NeuralChipType.ASSAULT_HIJACK,
                    14, MovementKind.GROUND_AGILE,
                    0.26, 0.14, 0.42, false, 8, "hud.neurolink.cockpit.skill_pillager", CockpitAbilityInput.ATTACK_OR_USE
            ),
            new MobProfile(
                    "vindicator", Vindicator.class, NeuralChipType.ASSAULT_HIJACK,
                    16, MovementKind.GROUND_AGILE,
                    0.30, 0.14, 0.44, false, 44, "hud.neurolink.cockpit.skill_vindicator", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "witch", Witch.class, NeuralChipType.ASSAULT_HIJACK,
                    16, MovementKind.GROUND_AGILE,
                    0.24, 0.14, 0.42, false, 120, "hud.neurolink.cockpit.skill_witch", CockpitAbilityInput.ATTACK_OR_USE
            ),
            new MobProfile(
                    "vex", Vex.class, NeuralChipType.ASSAULT_HIJACK,
                    18, MovementKind.AERIAL_3D,
                    0.44, 0.34, 0.0, true, 34, "hud.neurolink.cockpit.skill_vex", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "evoker", Evoker.class, NeuralChipType.ASSAULT_HIJACK,
                    19, MovementKind.GROUND_AGILE,
                    0.25, 0.14, 0.42, false, 50, "hud.neurolink.cockpit.skill_evoker", CockpitAbilityInput.ATTACK_OR_USE
            ),
            new MobProfile(
                    "elder_guardian", ElderGuardian.class, NeuralChipType.ASSAULT_HIJACK,
                    32, MovementKind.AQUATIC_3D,
                    0.36, 0.28, 0.34, false, 60, "hud.neurolink.cockpit.skill_elder_guardian", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "guardian", Guardian.class, NeuralChipType.ASSAULT_HIJACK,
                    20, MovementKind.AQUATIC_3D,
                    0.40, 0.32, 0.38, false, 54, "hud.neurolink.cockpit.skill_guardian", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "shulker", Shulker.class, NeuralChipType.ASSAULT_HIJACK,
                    20, MovementKind.GROUND_HEAVY,
                    0.0, 0.0, 0.0, false, 45, "hud.neurolink.cockpit.skill_shulker", CockpitAbilityInput.ATTACK_OR_USE
            ),
            new MobProfile(
                    "ravager", Ravager.class, NeuralChipType.ASSAULT_HIJACK,
                    24, MovementKind.GROUND_AGILE,
                    0.32, 0.14, 0.44, false, 60, "hud.neurolink.cockpit.skill_ravager", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "warden", Warden.class, NeuralChipType.ASSAULT_HIJACK,
                    40, MovementKind.GROUND_AGILE,
                    0.30, 0.16, 0.46, false, 80, "hud.neurolink.cockpit.skill_warden", CockpitAbilityInput.USE
            ),
            // Assault Hijack Stage 2: Nether hostiles (ZombifiedPiglin precedes Zombie; WitherSkeleton precedes Skeleton)
            new MobProfile(
                    "zombified_piglin", ZombifiedPiglin.class, NeuralChipType.ASSAULT_HIJACK,
                    11, MovementKind.GROUND_AGILE,
                    0.26, 0.14, 0.42, false, 44, "hud.neurolink.cockpit.skill_zombified_piglin", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "wither_skeleton", WitherSkeleton.class, NeuralChipType.ASSAULT_HIJACK,
                    15, MovementKind.GROUND_AGILE,
                    0.27, 0.14, 0.42, false, 36, "hud.neurolink.cockpit.skill_wither_skeleton", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "piglin_brute", PiglinBrute.class, NeuralChipType.ASSAULT_HIJACK,
                    17, MovementKind.GROUND_AGILE,
                    0.28, 0.14, 0.44, false, 44, "hud.neurolink.cockpit.skill_piglin_brute", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "piglin", Piglin.class, NeuralChipType.ASSAULT_HIJACK,
                    12, MovementKind.GROUND_AGILE,
                    0.26, 0.14, 0.42, false, 8, "hud.neurolink.cockpit.skill_piglin", CockpitAbilityInput.ATTACK_OR_USE
            ),
            new MobProfile(
                    "hoglin", Hoglin.class, NeuralChipType.ASSAULT_HIJACK,
                    14, MovementKind.GROUND_AGILE,
                    0.30, 0.16, 0.48, false, 42, "hud.neurolink.cockpit.skill_hoglin", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "zoglin", Zoglin.class, NeuralChipType.ASSAULT_HIJACK,
                    16, MovementKind.GROUND_AGILE,
                    0.31, 0.16, 0.48, false, 40, "hud.neurolink.cockpit.skill_zoglin", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "blaze", Blaze.class, NeuralChipType.ASSAULT_HIJACK,
                    18, MovementKind.AERIAL_3D,
                    0.42, 0.30, 0.0, true, 44, "hud.neurolink.cockpit.skill_blaze", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "ghast", Ghast.class, NeuralChipType.ASSAULT_HIJACK,
                    22, MovementKind.AERIAL_3D,
                    0.36, 0.26, 0.0, true, 50, "hud.neurolink.cockpit.skill_ghast", CockpitAbilityInput.ATTACK_OR_USE
            ),
            // Assault Hijack Stage 1: Overworld hostiles (Drowned precedes Zombie; CaveSpider precedes Spider; MagmaCube precedes Slime)
            new MobProfile(
                    "drowned", Drowned.class, NeuralChipType.ASSAULT_HIJACK,
                    12, MovementKind.AMPHIBIOUS_3D,
                    0.36, 0.28, 0.42, false, 40, "hud.neurolink.cockpit.skill_drowned", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "zombie", Zombie.class, NeuralChipType.ASSAULT_HIJACK,
                    8, MovementKind.GROUND_AGILE,
                    0.24, 0.14, 0.42, false, 50, "hud.neurolink.cockpit.skill_zombie", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "stray", Stray.class, NeuralChipType.ASSAULT_HIJACK,
                    12, MovementKind.GROUND_AGILE,
                    0.25, 0.14, 0.42, false, 7, "hud.neurolink.cockpit.skill_stray", CockpitAbilityInput.ATTACK_OR_USE
            ),
            new MobProfile(
                    "skeleton", Skeleton.class, NeuralChipType.ASSAULT_HIJACK,
                    10, MovementKind.GROUND_AGILE,
                    0.25, 0.14, 0.42, false, 7, "hud.neurolink.cockpit.skill_skeleton", CockpitAbilityInput.ATTACK_OR_USE
            ),
            new MobProfile(
                    "cave_spider", CaveSpider.class, NeuralChipType.ASSAULT_HIJACK,
                    12, MovementKind.GROUND_AGILE,
                    0.33, 0.24, 0.44, false, 36, "hud.neurolink.cockpit.skill_cave_spider", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "spider", Spider.class, NeuralChipType.ASSAULT_HIJACK,
                    10, MovementKind.GROUND_AGILE,
                    0.31, 0.24, 0.44, false, 36, "hud.neurolink.cockpit.skill_spider", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "magma_cube", MagmaCube.class, NeuralChipType.ASSAULT_HIJACK,
                    14, MovementKind.LAVA_STRIDER,
                    0.32, 0.24, 0.54, true, 40, "hud.neurolink.cockpit.skill_magma_cube", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "slime", Slime.class, NeuralChipType.ASSAULT_HIJACK,
                    9, MovementKind.GROUND_AGILE,
                    0.28, 0.20, 0.48, true, 40, "hud.neurolink.cockpit.skill_slime", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "enderman", EnderMan.class, NeuralChipType.ASSAULT_HIJACK,
                    18, MovementKind.GROUND_AGILE,
                    0.34, 0.16, 0.46, false, 60, "hud.neurolink.cockpit.skill_enderman", CockpitAbilityInput.USE
            ),
            new MobProfile(
                    "phantom", Phantom.class, NeuralChipType.ASSAULT_HIJACK,
                    16, MovementKind.AERIAL_3D,
                    0.52, 0.36, 0.0, true, 40, "hud.neurolink.cockpit.skill_phantom", CockpitAbilityInput.USE
            )
    );

    public static final String GENERIC_FALLBACK_ID_PREFIX = "tag_fallback:";
    public static final int FALLBACK_LIGHT_LINK_COST = NeuralEnergyRules.PROJECTION_ALLAY_COST;
    public static final int FALLBACK_ASSAULT_HIJACK_COST = 14;
    public static final int FALLBACK_MELEE_COOLDOWN_TICKS = 14;

    private static volatile Map<String, CustomProfileEntry> DATAPACK_PROFILES = Map.of();

    private ProjectionMobRegistry() {
    }

    public static boolean isGenericFallbackProfile(MobProfile profile) {
        return profile != null && profile.id() != null && profile.id().startsWith(GENERIC_FALLBACK_ID_PREFIX);
    }

    public static Collection<CustomProfileEntry> getDatapackProfiles() {
        return DATAPACK_PROFILES.values();
    }

    public static void setDatapackProfiles(Map<String, CustomProfileEntry> profiles) {
        if (profiles == null || profiles.isEmpty()) {
            DATAPACK_PROFILES = Map.of();
            return;
        }
        Map<String, CustomProfileEntry> copy = new LinkedHashMap<>();
        for (Map.Entry<String, CustomProfileEntry> entry : profiles.entrySet()) {
            String key = entry.getKey();
            CustomProfileEntry val = entry.getValue();
            if (key != null && val != null && DatapackProjectionProfile.isValidEntityId(key)) {
                copy.put(key, val);
            }
        }
        DATAPACK_PROFILES = Collections.unmodifiableMap(copy);
    }

    public static void setDatapackProfilesForTesting(Map<String, CustomProfileEntry> profiles) {
        setDatapackProfiles(profiles);
    }

    public static void clearDatapackProfiles() {
        DATAPACK_PROFILES = Map.of();
    }

    public static Optional<String> findBuiltInIdForEntityKey(String entityKey) {
        if (entityKey == null || entityKey.isBlank()) {
            return Optional.empty();
        }
        String path = entityKey.startsWith("minecraft:") ? entityKey.substring("minecraft:".length()) : null;
        if (path == null) {
            return Optional.empty();
        }
        return findById(path).map(MobProfile::id);
    }

    public static Optional<AbilitySpec> findDatapackAbilitySpec(Mob mob) {
        if (mob == null || DATAPACK_PROFILES.isEmpty()) {
            return Optional.empty();
        }
        ResourceLocation typeId = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
        if (typeId == null) {
            return Optional.empty();
        }
        CustomProfileEntry entry = DATAPACK_PROFILES.get(typeId.toString());
        if (entry == null || entry.ability() == null) {
            return Optional.empty();
        }
        return Optional.of(entry.ability());
    }

    public static Optional<MobProfile> findProfile(Mob mob) {
        if (mob == null) {
            return Optional.empty();
        }
        EntityType<?> type = mob.getType();
        if (type.is(ModTags.EntityTypes.PROJECTION_BLACKLIST)) {
            return Optional.empty();
        }
        ResourceLocation typeId = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        String entityKey = typeId != null ? typeId.toString() : mob.getClass().getSimpleName();
        CustomProfileEntry datapackEntry = typeId != null ? DATAPACK_PROFILES.get(entityKey) : null;
        Optional<MobProfile> builtIn = findByClass(mob.getClass());
        boolean inLightExtra = type.is(ModTags.EntityTypes.LIGHT_LINK_EXTRA);
        boolean inAssaultExtra = type.is(ModTags.EntityTypes.ASSAULT_HIJACK_EXTRA);

        if (datapackEntry == null && builtIn.isPresent()) {
            return builtIn;
        }
        if (datapackEntry == null && !inLightExtra && !inAssaultExtra) {
            return Optional.empty();
        }

        boolean aerial = mob instanceof FlyingMob || mob instanceof FlyingAnimal;
        boolean aquatic = mob instanceof WaterAnimal || mob instanceof AbstractFish;
        boolean amphibious = !aquatic && mob.canBreatheUnderwater();
        boolean fireImmuneInLava = mob.fireImmune() && mob.isInLava();
        double moveAttr = mob.getAttributes().hasAttribute(Attributes.MOVEMENT_SPEED)
                ? mob.getAttributeValue(Attributes.MOVEMENT_SPEED)
                : 0.25;
        double flyAttr = mob.getAttributes().hasAttribute(Attributes.FLYING_SPEED)
                ? mob.getAttributeValue(Attributes.FLYING_SPEED)
                : moveAttr;
        return resolveProfile(
                false,
                datapackEntry,
                builtIn,
                inLightExtra,
                inAssaultExtra,
                entityKey,
                mob.getClass(),
                aerial,
                aquatic,
                amphibious,
                fireImmuneInLava,
                moveAttr,
                flyAttr
        );
    }

    /**
     * Pure priority resolver shared by runtime entity lookups and unit tests.
     * Priority: projection_blacklist -> datapack profile -> built-in profile -> tag fallback.
     */
    public static Optional<MobProfile> resolveProfile(
            boolean blacklisted,
            CustomProfileEntry datapackEntry,
            Optional<MobProfile> builtInProfile,
            boolean inLightExtra,
            boolean inAssaultExtra,
            String entityKey,
            Class<? extends Mob> mobClass,
            boolean aerial,
            boolean aquatic,
            boolean amphibious,
            boolean fireImmuneInLava,
            double movementSpeedAttr,
            double flyingSpeedAttr
    ) {
        if (blacklisted) {
            return Optional.empty();
        }
        if (datapackEntry != null) {
            if (builtInProfile != null && builtInProfile.isPresent()) {
                return DatapackProjectionProfile.mergeProfile(datapackEntry, builtInProfile.get(), mobClass, true);
            }
            NeuralChipType chip = datapackEntry.parseRequiredChip();
            if (chip == null) {
                return Optional.empty();
            }
            Optional<MobProfile> inferredBase = resolveFallbackProfile(
                    false,
                    Optional.empty(),
                    chip == NeuralChipType.LIGHT_LINK,
                    chip == NeuralChipType.ASSAULT_HIJACK,
                    entityKey,
                    mobClass,
                    aerial,
                    aquatic,
                    amphibious,
                    fireImmuneInLava,
                    movementSpeedAttr,
                    flyingSpeedAttr
            );
            return inferredBase.flatMap(base -> DatapackProjectionProfile.mergeProfile(datapackEntry, base, mobClass, false));
        }
        return resolveFallbackProfile(
                false,
                builtInProfile,
                inLightExtra,
                inAssaultExtra,
                entityKey,
                mobClass,
                aerial,
                aquatic,
                amphibious,
                fireImmuneInLava,
                movementSpeedAttr,
                flyingSpeedAttr
        );
    }

    /**
     * Pure tag-priority & movement-trait resolver shared by runtime entity checks and unit tests:
     * Priority: projection_blacklist -> builtInProfile -> light_link_extra / assault_hijack_extra fallback.
     */
    public static Optional<MobProfile> resolveFallbackProfile(
            boolean blacklisted,
            Optional<MobProfile> builtInProfile,
            boolean inLightExtra,
            boolean inAssaultExtra,
            String idSuffix,
            Class<? extends Mob> mobClass,
            boolean aerial,
            boolean aquatic,
            boolean amphibious,
            boolean fireImmuneInLava,
            double movementSpeedAttr,
            double flyingSpeedAttr
    ) {
        if (blacklisted) {
            return Optional.empty();
        }
        if (builtInProfile != null && builtInProfile.isPresent()) {
            return builtInProfile;
        }
        NeuralChipType chip = inLightExtra
                ? NeuralChipType.LIGHT_LINK
                : (inAssaultExtra ? NeuralChipType.ASSAULT_HIJACK : null);
        if (chip == null || mobClass == null) {
            return Optional.empty();
        }

        double safeMove = (Double.isFinite(movementSpeedAttr) && movementSpeedAttr > 0.0) ? movementSpeedAttr : 0.25;
        double safeFly = (Double.isFinite(flyingSpeedAttr) && flyingSpeedAttr > 0.0) ? flyingSpeedAttr : safeMove;

        MovementKind kind;
        double moveSpeed;
        double verticalSpeed;
        double jumpVelocity;
        boolean immuneToFall;

        if (aerial) {
            kind = MovementKind.AERIAL_3D;
            moveSpeed = clampDouble(safeFly * 0.85, 0.36, 0.56);
            verticalSpeed = clampDouble(safeFly * 0.65, 0.28, 0.42);
            jumpVelocity = 0.0;
            immuneToFall = true;
        } else if (aquatic) {
            kind = MovementKind.AQUATIC_3D;
            moveSpeed = clampDouble(safeMove * 1.15, 0.28, 0.50);
            verticalSpeed = 0.26;
            jumpVelocity = 0.44;
            immuneToFall = true;
        } else if (amphibious) {
            kind = MovementKind.AMPHIBIOUS_3D;
            moveSpeed = clampDouble(safeMove * 1.15, 0.28, 0.50);
            verticalSpeed = 0.26;
            jumpVelocity = 0.44;
            immuneToFall = true;
        } else if (fireImmuneInLava) {
            kind = MovementKind.LAVA_STRIDER;
            moveSpeed = clampDouble(safeMove * 1.10, 0.24, 0.44);
            verticalSpeed = 0.14;
            jumpVelocity = 0.44;
            immuneToFall = false;
        } else {
            kind = MovementKind.GROUND_AGILE;
            moveSpeed = clampDouble(safeMove * 1.10, 0.24, 0.44);
            verticalSpeed = 0.14;
            jumpVelocity = 0.44;
            immuneToFall = false;
        }

        int cost = chip == NeuralChipType.LIGHT_LINK ? FALLBACK_LIGHT_LINK_COST : FALLBACK_ASSAULT_HIJACK_COST;
        String safeSuffix = (idSuffix == null || idSuffix.isBlank()) ? mobClass.getSimpleName() : idSuffix;
        return Optional.of(new MobProfile(
                GENERIC_FALLBACK_ID_PREFIX + safeSuffix,
                mobClass,
                chip,
                cost,
                kind,
                moveSpeed,
                verticalSpeed,
                jumpVelocity,
                immuneToFall,
                0,
                "hud.neurolink.cockpit.skill_generic_modded",
                CockpitAbilityInput.PASSIVE
        ));
    }

    private static double clampDouble(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    public static Optional<MobProfile> findByClass(Class<? extends Mob> mobClass) {
        if (mobClass == null) {
            return Optional.empty();
        }
        for (MobProfile profile : PROFILES) {
            if (profile.mobClass().isAssignableFrom(mobClass)) {
                return Optional.of(profile);
            }
        }
        return Optional.empty();
    }

    public static Optional<MobProfile> findById(String id) {
        if (id == null) {
            return Optional.empty();
        }
        for (MobProfile profile : PROFILES) {
            if (profile.id().equals(id)) {
                return Optional.of(profile);
            }
        }
        return Optional.empty();
    }

    public static List<MobProfile> getAllProfiles() {
        return PROFILES;
    }

    public static List<MobProfile> getLightLinkProfiles() {
        return PROFILES.stream()
                .filter(profile -> profile.requiredChip() == NeuralChipType.LIGHT_LINK)
                .toList();
    }

    public static List<MobProfile> getAssaultHijackProfiles() {
        return PROFILES.stream()
                .filter(profile -> profile.requiredChip() == NeuralChipType.ASSAULT_HIJACK)
                .toList();
    }

    public static int getEnergyCostPerSecond(Mob mob) {
        return findProfile(mob)
                .map(profile -> NeuralEnergyRules.getProjectionEnergyCost(profile.energyCostPerSecond()))
                .orElse(0);
    }
}
