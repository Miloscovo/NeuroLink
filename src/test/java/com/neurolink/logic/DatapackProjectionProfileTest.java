package com.neurolink.logic;

import com.neurolink.logic.DatapackProjectionProfile.AbilitySpec;
import com.neurolink.logic.DatapackProjectionProfile.AbilityType;
import com.neurolink.logic.DatapackProjectionProfile.CustomProfileEntry;
import com.neurolink.logic.DatapackProjectionProfile.ParseResult;
import com.neurolink.logic.ProjectionMobRegistry.CockpitAbilityInput;
import com.neurolink.logic.ProjectionMobRegistry.MobProfile;
import com.neurolink.logic.ProjectionMobRegistry.MovementKind;
import io.netty.buffer.Unpooled;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.network.PacketByteBuf;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class DatapackProjectionProfileTest {
    @AfterEach
    void cleanup() {
        ProjectionMobRegistry.clearDatapackProfiles();
    }

    @Test
    void parsesFullCustomModdedMobEntriesForMeleeLungeAndDash() {
        String meleeJson = """
                {
                  "entityType": "twilightforest:naga",
                  "requiredChip": "assault_hijack",
                  "energyCostPerSecond": 24,
                  "movementKind": "ground_agile",
                  "moveSpeed": 0.48,
                  "verticalSpeed": 0.2,
                  "jumpVelocity": 0.55,
                  "immuneToFallDamage": true,
                  "abilityCooldownTicks": 18,
                  "ability": {
                    "type": "MELEE",
                    "reach": 3.5,
                    "damageMultiplier": 1.8,
                    "knockback": 1.2
                  }
                }
                """;
        ParseResult meleeParsed = DatapackProjectionProfile.parseJson("naga.json", meleeJson);
        assertTrue(meleeParsed.success());
        assertNotNull(meleeParsed.entry());
        assertTrue(meleeParsed.warnings().isEmpty());

        MobProfile mergedMelee = ProjectionMobRegistry.resolveProfile(
                false, meleeParsed.entry(), Optional.empty(), false, false,
                "twilightforest:naga", ZombieEntity.class, false, false, false, false, 0.25, 0.25
        ).orElseThrow();
        assertEquals("datapack:twilightforest:naga", mergedMelee.id());
        assertEquals(NeuralChipType.ASSAULT_HIJACK, mergedMelee.requiredChip());
        assertEquals(24, mergedMelee.energyCostPerSecond());
        assertEquals(MovementKind.GROUND_AGILE, mergedMelee.movementKind());
        assertEquals(0.48, mergedMelee.moveSpeed(), 1e-6);
        assertTrue(mergedMelee.immuneToFallDamage());
        assertEquals(18, mergedMelee.abilityCooldownTicks());
        assertEquals(CockpitAbilityInput.ATTACK, mergedMelee.abilityInput());
        assertEquals(DatapackProjectionProfile.KEY_DATAPACK_MELEE, mergedMelee.abilityKey());
        assertFalse(ProjectionMobRegistry.isGenericFallbackProfile(mergedMelee));

        String lungeJson = """
                {
                  "entityType": "example:stalker",
                  "requiredChip": "assault_hijack",
                  "ability": { "type": "LUNGE", "dashSpeed": 1.4, "dashLift": 0.35 }
                }
                """;
        CustomProfileEntry lunge = DatapackProjectionProfile.parseJson("stalker.json", lungeJson).entry();
        MobProfile mergedLunge = ProjectionMobRegistry.resolveProfile(
                false, lunge, Optional.empty(), false, false,
                "example:stalker", ZombieEntity.class, false, false, false, false, 0.28, 0.28
        ).orElseThrow();
        assertEquals(DatapackProjectionProfile.DEFAULT_LUNGE_COOLDOWN_TICKS, mergedLunge.abilityCooldownTicks());
        assertEquals(CockpitAbilityInput.ATTACK_OR_USE, mergedLunge.abilityInput());
        assertEquals(DatapackProjectionProfile.KEY_DATAPACK_LUNGE, mergedLunge.abilityKey());

        String dashJson = """
                {
                  "entityType": "example:glider",
                  "requiredChip": "light_link",
                  "ability": { "type": "DASH", "dashSpeed": 1.6, "dashLift": 0.4 }
                }
                """;
        CustomProfileEntry dash = DatapackProjectionProfile.parseJson("glider.json", dashJson).entry();
        MobProfile mergedDash = ProjectionMobRegistry.resolveProfile(
                false, dash, Optional.empty(), false, false,
                "example:glider", ZombieEntity.class, true, false, false, false, 0.3, 0.4
        ).orElseThrow();
        assertEquals(MovementKind.AERIAL_3D, mergedDash.movementKind());
        assertEquals(DatapackProjectionProfile.DEFAULT_DASH_COOLDOWN_TICKS, mergedDash.abilityCooldownTicks());
        assertEquals(CockpitAbilityInput.USE, mergedDash.abilityInput());
        assertEquals(DatapackProjectionProfile.KEY_DATAPACK_DASH, mergedDash.abilityKey());
    }

    @Test
    void partialBuiltInOverrideInheritsRemainingFieldsAndKeepsBuiltInAbility() {
        MobProfile zombie = ProjectionMobRegistry.findById("zombie").orElseThrow();
        String overrideJson = """
                {
                  "entityType": "minecraft:zombie",
                  "energyCostPerSecond": 3,
                  "moveSpeed": 0.40
                }
                """;
        ParseResult parsed = DatapackProjectionProfile.parseJson("zombie.json", overrideJson);
        assertTrue(parsed.success());

        MobProfile merged = ProjectionMobRegistry.resolveProfile(
                false, parsed.entry(), Optional.of(zombie), false, false,
                "minecraft:zombie", ZombieEntity.class, false, false, false, false, 0.23, 0.23
        ).orElseThrow();
        assertEquals("zombie", merged.id());
        assertEquals(3, merged.energyCostPerSecond());
        assertEquals(0.40, merged.moveSpeed(), 1e-6);
        assertEquals(zombie.requiredChip(), merged.requiredChip());
        assertEquals(zombie.movementKind(), merged.movementKind());
        assertEquals(zombie.jumpVelocity(), merged.jumpVelocity(), 1e-6);
        assertEquals(zombie.abilityCooldownTicks(), merged.abilityCooldownTicks());
        assertEquals(zombie.abilityKey(), merged.abilityKey());
        assertEquals(zombie.abilityInput(), merged.abilityInput());
    }

    @Test
    void handlesMalformedJsonMissingEntityUnknownEnumsAndClampingSafely() {
        assertFalse(DatapackProjectionProfile.parseJson("bad.json", "{not-json").success());
        assertFalse(DatapackProjectionProfile.parseJson("empty.json", "   ").success());
        assertFalse(DatapackProjectionProfile.parseJson("no_id.json", "{\"requiredChip\":\"light_link\"}").success());
        assertFalse(DatapackProjectionProfile.parseJson("bad_id.json", "{\"entityType\":\"Upper:Bad\"}").success());
        assertFalse(DatapackProjectionProfile.parseJson("bad_chip.json", "{\"entityType\":\"mod:mob\",\"requiredChip\":\"invalid\"}").success());

        String clampedJson = """
                {
                  "entityType": "mod:clamped",
                  "requiredChip": "light_link",
                  "energyCostPerSecond": 9999,
                  "movementKind": "HYPER_WARP",
                  "moveSpeed": 9.9,
                  "verticalSpeed": -1.0,
                  "jumpVelocity": 5.0,
                  "abilityCooldownTicks": -20,
                  "abilityInput": "MIDDLE_CLICK",
                  "ability": {
                    "type": "UNKNOWN_TYPE",
                    "reach": 99.0,
                    "damageMultiplier": 0.0,
                    "knockback": 10.0,
                    "dashSpeed": 0.01,
                    "dashLift": 9.0
                  }
                }
                """;
        ParseResult parsed = DatapackProjectionProfile.parseJson("clamped.json", clampedJson);
        assertTrue(parsed.success());
        assertFalse(parsed.warnings().isEmpty());
        CustomProfileEntry e = parsed.entry();
        assertNotNull(e);
        assertEquals(DatapackProjectionProfile.MAX_ENERGY_COST, e.energyCostPerSecond());
        assertNull(e.movementKind());
        assertEquals(DatapackProjectionProfile.MAX_MOVE_SPEED, e.moveSpeed(), 1e-6);
        assertEquals(DatapackProjectionProfile.MIN_VERTICAL_SPEED, e.verticalSpeed(), 1e-6);
        assertEquals(DatapackProjectionProfile.MAX_JUMP_VELOCITY, e.jumpVelocity(), 1e-6);
        assertEquals(DatapackProjectionProfile.MIN_COOLDOWN_TICKS, e.abilityCooldownTicks());
        assertNull(e.abilityInput());
        assertEquals(AbilityType.BUILTIN, e.ability().abilityType());
        assertEquals(DatapackProjectionProfile.MAX_REACH, e.ability().reach(), 1e-6);
        assertEquals(DatapackProjectionProfile.MIN_DAMAGE_MULTIPLIER, e.ability().damageMultiplier(), 1e-6);
        assertEquals(DatapackProjectionProfile.MAX_KNOCKBACK, e.ability().knockback(), 1e-6);
        assertEquals(DatapackProjectionProfile.MIN_DASH_SPEED, e.ability().dashSpeed(), 1e-6);
        assertEquals(DatapackProjectionProfile.MAX_DASH_LIFT, e.ability().dashLift(), 1e-6);
    }

    @Test
    void enforcesPriorityOrderBlacklistOverDatapackOverBuiltInOverTagFallback() {
        MobProfile zombie = ProjectionMobRegistry.findById("zombie").orElseThrow();
        CustomProfileEntry override = DatapackProjectionProfile.parseJson("z.json", """
                {
                  "entityType": "minecraft:zombie",
                  "energyCostPerSecond": 42,
                  "ability": { "type": "DASH", "dashSpeed": 1.2 }
                }
                """).entry();

        // 1. Blacklist beats everything
        assertTrue(ProjectionMobRegistry.resolveProfile(
                true, override, Optional.of(zombie), true, true,
                "minecraft:zombie", ZombieEntity.class, false, false, false, false, 0.25, 0.25
        ).isEmpty());

        // 2. Datapack overrides built-in & tag fallback
        MobProfile dpWin = ProjectionMobRegistry.resolveProfile(
                false, override, Optional.of(zombie), true, false,
                "minecraft:zombie", ZombieEntity.class, false, false, false, false, 0.25, 0.25
        ).orElseThrow();
        assertEquals(42, dpWin.energyCostPerSecond());
        assertEquals(CockpitAbilityInput.USE, dpWin.abilityInput());

        // 3. Built-in beats tag fallback when no datapack entry exists
        MobProfile builtInWin = ProjectionMobRegistry.resolveProfile(
                false, null, Optional.of(zombie), true, false,
                "minecraft:zombie", ZombieEntity.class, false, false, false, false, 0.25, 0.25
        ).orElseThrow();
        assertEquals(zombie.energyCostPerSecond(), builtInWin.energyCostPerSecond());
        assertEquals(zombie.id(), builtInWin.id());

        // 4. Tag fallback used when neither datapack nor built-in exists
        MobProfile fallbackWin = ProjectionMobRegistry.resolveProfile(
                false, null, Optional.empty(), false, true,
                "mod:mob", ZombieEntity.class, false, false, false, false, 0.25, 0.25
        ).orElseThrow();
        assertTrue(ProjectionMobRegistry.isGenericFallbackProfile(fallbackWin));
        assertEquals(NeuralChipType.ASSAULT_HIJACK, fallbackWin.requiredChip());

        // 5. Missing requiredChip on brand-new mob fails gracefully to empty
        CustomProfileEntry noChip = DatapackProjectionProfile.parseJson("nc.json",
                "{\"entityType\":\"mod:no_chip\",\"energyCostPerSecond\":10}").entry();
        assertTrue(ProjectionMobRegistry.resolveProfile(
                false, noChip, Optional.empty(), false, false,
                "mod:no_chip", ZombieEntity.class, false, false, false, false, 0.25, 0.25
        ).isEmpty());
    }

    @Test
    void packetCodecRoundTripsProfilesAndMatchesAbilityInputRules() {
        CustomProfileEntry entry = new CustomProfileEntry(
                "twilightforest:naga",
                "assault_hijack",
                20,
                MovementKind.GROUND_AGILE.name(),
                0.45,
                0.2,
                0.5,
                true,
                25,
                "hud.neurolink.cockpit.skill_datapack_lunge",
                CockpitAbilityInput.ATTACK_OR_USE.name(),
                new AbilitySpec(AbilityType.LUNGE.name(), 3.0, 1.5, 0.8, 1.3, 0.3)
        );
        PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());
        try {
            DatapackProjectionProfile.writeProfilesToBuf(buf, List.of(entry));
            Map<String, CustomProfileEntry> decoded = DatapackProjectionProfile.readProfilesFromBuf(buf);
            assertEquals(0, buf.readableBytes());
            assertEquals(entry, decoded.get("twilightforest:naga"));

            ProjectionMobRegistry.setDatapackProfilesForTesting(decoded);
            assertEquals(1, ProjectionMobRegistry.getDatapackProfiles().size());
            ProjectionMobRegistry.clearDatapackProfiles();
            assertTrue(ProjectionMobRegistry.getDatapackProfiles().isEmpty());
        } finally {
            buf.release();
        }

        assertFalse(DatapackProjectionProfile.matchesAbilityInput(CockpitAbilityInput.PASSIVE, true, true));
        assertTrue(DatapackProjectionProfile.matchesAbilityInput(CockpitAbilityInput.ATTACK, true, false));
        assertFalse(DatapackProjectionProfile.matchesAbilityInput(CockpitAbilityInput.ATTACK, false, true));
        assertTrue(DatapackProjectionProfile.matchesAbilityInput(CockpitAbilityInput.USE, false, true));
        assertTrue(DatapackProjectionProfile.matchesAbilityInput(CockpitAbilityInput.ATTACK_OR_USE, true, false));
        assertTrue(DatapackProjectionProfile.matchesAbilityInput(CockpitAbilityInput.ATTACK_OR_USE, false, true));
    }
}
