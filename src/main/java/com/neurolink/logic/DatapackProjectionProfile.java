package com.neurolink.logic;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.neurolink.logic.ProjectionMobRegistry.CockpitAbilityInput;
import com.neurolink.logic.ProjectionMobRegistry.MobProfile;
import com.neurolink.logic.ProjectionMobRegistry.MovementKind;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.network.PacketByteBuf;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Pure datapack schema, JSON parser, bounds clamping, packet codec, and merge rules for
 * {@code data/<namespace>/neurolink/projection_profiles/*.json}.
 */
public final class DatapackProjectionProfile {
    public static final String DATAPACK_ID_PREFIX = "datapack:";
    public static final int MAX_SYNC_ENTRIES = 512;
    public static final int MAX_ID_LENGTH = 128;
    public static final int MAX_KEY_LENGTH = 128;

    public static final int MIN_ENERGY_COST = 1;
    public static final int MAX_ENERGY_COST = 500;
    public static final double MIN_MOVE_SPEED = 0.05;
    public static final double MAX_MOVE_SPEED = 1.5;
    public static final double MIN_VERTICAL_SPEED = 0.0;
    public static final double MAX_VERTICAL_SPEED = 1.0;
    public static final double MIN_JUMP_VELOCITY = 0.0;
    public static final double MAX_JUMP_VELOCITY = 1.5;
    public static final int MIN_COOLDOWN_TICKS = 0;
    public static final int MAX_COOLDOWN_TICKS = 1200;

    public static final double DEFAULT_REACH = 2.2;
    public static final double MIN_REACH = 1.0;
    public static final double MAX_REACH = 6.0;
    public static final double DEFAULT_DAMAGE_MULTIPLIER = 1.0;
    public static final double MIN_DAMAGE_MULTIPLIER = 0.1;
    public static final double MAX_DAMAGE_MULTIPLIER = 5.0;
    public static final double DEFAULT_KNOCKBACK = 0.4;
    public static final double MIN_KNOCKBACK = 0.0;
    public static final double MAX_KNOCKBACK = 2.5;
    public static final double DEFAULT_DASH_SPEED = 0.85;
    public static final double MIN_DASH_SPEED = 0.2;
    public static final double MAX_DASH_SPEED = 2.5;
    public static final double DEFAULT_DASH_LIFT = 0.25;
    public static final double MIN_DASH_LIFT = 0.0;
    public static final double MAX_DASH_LIFT = 1.0;

    public static final int DEFAULT_MELEE_COOLDOWN_TICKS = 14;
    public static final int DEFAULT_LUNGE_COOLDOWN_TICKS = 30;
    public static final int DEFAULT_DASH_COOLDOWN_TICKS = 30;

    public static final String KEY_DATAPACK_MELEE = "hud.neurolink.cockpit.skill_datapack_melee";
    public static final String KEY_DATAPACK_LUNGE = "hud.neurolink.cockpit.skill_datapack_lunge";
    public static final String KEY_DATAPACK_DASH = "hud.neurolink.cockpit.skill_datapack_dash";
    public static final String KEY_GENERIC_FALLBACK = "hud.neurolink.cockpit.skill_generic_modded";

    private static final Pattern ENTITY_ID_PATTERN = Pattern.compile("^[a-z0-9_.-]+:[a-z0-9_./-]+$");

    private DatapackProjectionProfile() {
    }

    public enum AbilityType {
        BUILTIN,
        NONE,
        MELEE,
        LUNGE,
        DASH;

        public static @Nullable AbilityType parse(String raw) {
            if (raw == null || raw.isBlank()) {
                return null;
            }
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                return null;
            }
        }
    }

    public record AbilitySpec(
            String type,
            double reach,
            double damageMultiplier,
            double knockback,
            double dashSpeed,
            double dashLift
    ) {
        public static final AbilitySpec BUILTIN_DEFAULT = new AbilitySpec(
                AbilityType.BUILTIN.name(),
                DEFAULT_REACH,
                DEFAULT_DAMAGE_MULTIPLIER,
                DEFAULT_KNOCKBACK,
                DEFAULT_DASH_SPEED,
                DEFAULT_DASH_LIFT
        );

        public AbilitySpec {
            AbilityType parsed = AbilityType.parse(type);
            type = (parsed != null ? parsed : AbilityType.BUILTIN).name();
            reach = clampDouble(reach, DEFAULT_REACH, MIN_REACH, MAX_REACH);
            damageMultiplier = clampDouble(damageMultiplier, DEFAULT_DAMAGE_MULTIPLIER, MIN_DAMAGE_MULTIPLIER, MAX_DAMAGE_MULTIPLIER);
            knockback = clampDouble(knockback, DEFAULT_KNOCKBACK, MIN_KNOCKBACK, MAX_KNOCKBACK);
            dashSpeed = clampDouble(dashSpeed, DEFAULT_DASH_SPEED, MIN_DASH_SPEED, MAX_DASH_SPEED);
            dashLift = clampDouble(dashLift, DEFAULT_DASH_LIFT, MIN_DASH_LIFT, MAX_DASH_LIFT);
        }

        public AbilityType abilityType() {
            AbilityType parsed = AbilityType.parse(type);
            return parsed != null ? parsed : AbilityType.BUILTIN;
        }
    }

    public record CustomProfileEntry(
            String entityType,
            @Nullable String requiredChip,
            @Nullable Integer energyCostPerSecond,
            @Nullable String movementKind,
            @Nullable Double moveSpeed,
            @Nullable Double verticalSpeed,
            @Nullable Double jumpVelocity,
            @Nullable Boolean immuneToFallDamage,
            @Nullable Integer abilityCooldownTicks,
            @Nullable String abilityKey,
            @Nullable String abilityInput,
            @Nullable AbilitySpec ability
    ) {
        public @Nullable NeuralChipType parseRequiredChip() {
            return DatapackProjectionProfile.parseChip(requiredChip);
        }

        public @Nullable MovementKind parseMovementKind() {
            if (movementKind == null || movementKind.isBlank()) {
                return null;
            }
            try {
                return MovementKind.valueOf(movementKind.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                return null;
            }
        }

        public @Nullable CockpitAbilityInput parseAbilityInput() {
            if (abilityInput == null || abilityInput.isBlank()) {
                return null;
            }
            try {
                return CockpitAbilityInput.valueOf(abilityInput.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                return null;
            }
        }
    }

    public record ParseResult(
            boolean success,
            @Nullable CustomProfileEntry entry,
            @Nullable String error,
            List<String> warnings
    ) {
    }

    public static boolean isValidEntityId(String entityId) {
        return entityId != null
                && entityId.length() <= MAX_ID_LENGTH
                && ENTITY_ID_PATTERN.matcher(entityId).matches();
    }

    public static @Nullable NeuralChipType parseChip(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "light_link" -> NeuralChipType.LIGHT_LINK;
            case "assault_hijack" -> NeuralChipType.ASSAULT_HIJACK;
            default -> null;
        };
    }

    public static ParseResult parseJson(String sourceId, String rawJson) {
        List<String> warnings = new ArrayList<>();
        if (rawJson == null || rawJson.isBlank()) {
            return new ParseResult(false, null, sourceId + ": empty JSON content", List.copyOf(warnings));
        }
        JsonObject root;
        try {
            JsonElement parsed = JsonParser.parseString(rawJson);
            if (!parsed.isJsonObject()) {
                return new ParseResult(false, null, sourceId + ": root JSON must be an object", List.copyOf(warnings));
            }
            root = parsed.getAsJsonObject();
        } catch (Exception ex) {
            return new ParseResult(false, null, sourceId + ": invalid JSON (" + ex.getMessage() + ")", List.copyOf(warnings));
        }

        String entityType = readOptionalString(root, "entityType", warnings, sourceId);
        if (entityType == null || entityType.isBlank()) {
            return new ParseResult(false, null, sourceId + ": missing required field 'entityType'", List.copyOf(warnings));
        }
        if (!isValidEntityId(entityType)) {
            return new ParseResult(false, null, sourceId + ": invalid 'entityType' '" + entityType + "'", List.copyOf(warnings));
        }

        String requiredChipRaw = readOptionalString(root, "requiredChip", warnings, sourceId);
        String requiredChip = null;
        if (requiredChipRaw != null) {
            if (parseChip(requiredChipRaw) == null) {
                return new ParseResult(false, null,
                        sourceId + ": invalid 'requiredChip' '" + requiredChipRaw + "' (expected 'light_link' or 'assault_hijack')",
                        List.copyOf(warnings));
            }
            requiredChip = requiredChipRaw.trim().toLowerCase(Locale.ROOT);
        }

        Integer energyCost = readOptionalInt(root, "energyCostPerSecond", MIN_ENERGY_COST, MAX_ENERGY_COST, warnings, sourceId);

        String movementKindRaw = readOptionalString(root, "movementKind", warnings, sourceId);
        String movementKind = null;
        if (movementKindRaw != null) {
            try {
                movementKind = MovementKind.valueOf(movementKindRaw.trim().toUpperCase(Locale.ROOT)).name();
            } catch (IllegalArgumentException ex) {
                warnings.add(sourceId + ": unknown movementKind '" + movementKindRaw + "'; ignoring.");
            }
        }

        Double moveSpeed = readOptionalDouble(root, "moveSpeed", MIN_MOVE_SPEED, MAX_MOVE_SPEED, warnings, sourceId);
        Double verticalSpeed = readOptionalDouble(root, "verticalSpeed", MIN_VERTICAL_SPEED, MAX_VERTICAL_SPEED, warnings, sourceId);
        Double jumpVelocity = readOptionalDouble(root, "jumpVelocity", MIN_JUMP_VELOCITY, MAX_JUMP_VELOCITY, warnings, sourceId);
        Boolean immuneToFall = readOptionalBoolean(root, "immuneToFallDamage", warnings, sourceId);
        Integer cooldownTicks = readOptionalInt(root, "abilityCooldownTicks", MIN_COOLDOWN_TICKS, MAX_COOLDOWN_TICKS, warnings, sourceId);

        String abilityKey = readOptionalString(root, "abilityKey", warnings, sourceId);
        if (abilityKey != null) {
            if (abilityKey.isBlank()) {
                abilityKey = null;
            } else if (abilityKey.length() > MAX_KEY_LENGTH) {
                warnings.add(sourceId + ": abilityKey exceeds " + MAX_KEY_LENGTH + " chars; truncating.");
                abilityKey = abilityKey.substring(0, MAX_KEY_LENGTH);
            }
        }

        String abilityInputRaw = readOptionalString(root, "abilityInput", warnings, sourceId);
        String abilityInput = null;
        if (abilityInputRaw != null) {
            try {
                abilityInput = CockpitAbilityInput.valueOf(abilityInputRaw.trim().toUpperCase(Locale.ROOT)).name();
            } catch (IllegalArgumentException ex) {
                warnings.add(sourceId + ": unknown abilityInput '" + abilityInputRaw + "'; ignoring.");
            }
        }

        AbilitySpec abilitySpec = parseAbilitySpec(root, warnings, sourceId);

        CustomProfileEntry entry = new CustomProfileEntry(
                entityType,
                requiredChip,
                energyCost,
                movementKind,
                moveSpeed,
                verticalSpeed,
                jumpVelocity,
                immuneToFall,
                cooldownTicks,
                abilityKey,
                abilityInput,
                abilitySpec
        );
        return new ParseResult(true, entry, null, List.copyOf(warnings));
    }

    private static @Nullable AbilitySpec parseAbilitySpec(JsonObject root, List<String> warnings, String sourceId) {
        JsonElement el = root.get("ability");
        if (el == null || el.isJsonNull()) {
            return null;
        }
        if (!el.isJsonObject()) {
            warnings.add(sourceId + ": field 'ability' must be an object; ignoring.");
            return null;
        }
        JsonObject obj = el.getAsJsonObject();
        String typeRaw = readOptionalString(obj, "type", warnings, sourceId + ".ability");
        AbilityType parsedType = AbilityType.BUILTIN;
        if (typeRaw != null) {
            AbilityType candidate = AbilityType.parse(typeRaw);
            if (candidate == null) {
                warnings.add(sourceId + ": unknown ability.type '" + typeRaw + "'; defaulting to BUILTIN.");
            } else {
                parsedType = candidate;
            }
        }
        double reach = valueOrDefault(
                readOptionalDouble(obj, "reach", MIN_REACH, MAX_REACH, warnings, sourceId + ".ability"),
                DEFAULT_REACH
        );
        double dmgMult = valueOrDefault(
                readOptionalDouble(obj, "damageMultiplier", MIN_DAMAGE_MULTIPLIER, MAX_DAMAGE_MULTIPLIER, warnings, sourceId + ".ability"),
                DEFAULT_DAMAGE_MULTIPLIER
        );
        double knockback = valueOrDefault(
                readOptionalDouble(obj, "knockback", MIN_KNOCKBACK, MAX_KNOCKBACK, warnings, sourceId + ".ability"),
                DEFAULT_KNOCKBACK
        );
        double dashSpeed = valueOrDefault(
                readOptionalDouble(obj, "dashSpeed", MIN_DASH_SPEED, MAX_DASH_SPEED, warnings, sourceId + ".ability"),
                DEFAULT_DASH_SPEED
        );
        double dashLift = valueOrDefault(
                readOptionalDouble(obj, "dashLift", MIN_DASH_LIFT, MAX_DASH_LIFT, warnings, sourceId + ".ability"),
                DEFAULT_DASH_LIFT
        );
        return new AbilitySpec(parsedType.name(), reach, dmgMult, knockback, dashSpeed, dashLift);
    }

    /**
     * Merges a datapack entry on top of an existing built-in profile or attribute-inferred base profile.
     * When {@code preserveBaseId} is true (built-in override), the built-in {@code id} is preserved.
     */
    public static Optional<MobProfile> mergeProfile(
            CustomProfileEntry entry,
            @Nullable MobProfile baseProfile,
            @Nullable Class<? extends MobEntity> mobClass,
            boolean preserveBaseId
    ) {
        if (entry == null) {
            return Optional.ofNullable(baseProfile);
        }
        if (baseProfile == null) {
            return Optional.empty();
        }
        NeuralChipType chip = entry.parseRequiredChip();
        if (chip == null) {
            chip = baseProfile.requiredChip();
        }
        if (chip == null) {
            return Optional.empty();
        }
        String id = preserveBaseId ? baseProfile.id() : (DATAPACK_ID_PREFIX + entry.entityType());
        Class<? extends MobEntity> resolvedClass = mobClass != null ? mobClass : baseProfile.mobClass();
        int energyCost = entry.energyCostPerSecond() != null
                ? clampInt(entry.energyCostPerSecond(), MIN_ENERGY_COST, MAX_ENERGY_COST)
                : baseProfile.energyCostPerSecond();
        MovementKind movementKind = entry.parseMovementKind() != null
                ? entry.parseMovementKind()
                : baseProfile.movementKind();
        double moveSpeed = entry.moveSpeed() != null
                ? clampDouble(entry.moveSpeed(), baseProfile.moveSpeed(), MIN_MOVE_SPEED, MAX_MOVE_SPEED)
                : baseProfile.moveSpeed();
        double verticalSpeed = entry.verticalSpeed() != null
                ? clampDouble(entry.verticalSpeed(), baseProfile.verticalSpeed(), MIN_VERTICAL_SPEED, MAX_VERTICAL_SPEED)
                : baseProfile.verticalSpeed();
        double jumpVelocity = entry.jumpVelocity() != null
                ? clampDouble(entry.jumpVelocity(), baseProfile.jumpVelocity(), MIN_JUMP_VELOCITY, MAX_JUMP_VELOCITY)
                : baseProfile.jumpVelocity();
        boolean immuneToFall = entry.immuneToFallDamage() != null
                ? entry.immuneToFallDamage()
                : baseProfile.immuneToFallDamage();

        AbilityType abilityType = entry.ability() != null ? entry.ability().abilityType() : AbilityType.BUILTIN;
        int defaultCooldown;
        CockpitAbilityInput defaultInput;
        String defaultKey;
        if (abilityType == AbilityType.BUILTIN) {
            defaultCooldown = baseProfile.abilityCooldownTicks();
            defaultInput = baseProfile.abilityInput();
            defaultKey = baseProfile.abilityKey();
        } else {
            defaultCooldown = defaultCooldownForAbility(abilityType);
            defaultInput = defaultInputForAbility(abilityType);
            defaultKey = defaultKeyForAbility(abilityType);
        }

        int cooldown = entry.abilityCooldownTicks() != null
                ? clampInt(entry.abilityCooldownTicks(), MIN_COOLDOWN_TICKS, MAX_COOLDOWN_TICKS)
                : defaultCooldown;
        CockpitAbilityInput abilityInput = entry.parseAbilityInput() != null
                ? entry.parseAbilityInput()
                : defaultInput;
        String abilityKey = (entry.abilityKey() != null && !entry.abilityKey().isBlank())
                ? entry.abilityKey()
                : defaultKey;

        return Optional.of(new MobProfile(
                id,
                resolvedClass,
                chip,
                energyCost,
                movementKind,
                moveSpeed,
                verticalSpeed,
                jumpVelocity,
                immuneToFall,
                cooldown,
                abilityKey,
                abilityInput
        ));
    }

    public static int defaultCooldownForAbility(AbilityType type) {
        return switch (type) {
            case MELEE -> DEFAULT_MELEE_COOLDOWN_TICKS;
            case LUNGE -> DEFAULT_LUNGE_COOLDOWN_TICKS;
            case DASH -> DEFAULT_DASH_COOLDOWN_TICKS;
            case BUILTIN, NONE -> 0;
        };
    }

    public static CockpitAbilityInput defaultInputForAbility(AbilityType type) {
        return switch (type) {
            case MELEE -> CockpitAbilityInput.ATTACK;
            case LUNGE -> CockpitAbilityInput.ATTACK_OR_USE;
            case DASH -> CockpitAbilityInput.USE;
            case BUILTIN, NONE -> CockpitAbilityInput.PASSIVE;
        };
    }

    public static String defaultKeyForAbility(AbilityType type) {
        return switch (type) {
            case MELEE -> KEY_DATAPACK_MELEE;
            case LUNGE -> KEY_DATAPACK_LUNGE;
            case DASH -> KEY_DATAPACK_DASH;
            case BUILTIN, NONE -> KEY_GENERIC_FALLBACK;
        };
    }

    public static boolean matchesAbilityInput(CockpitAbilityInput inputMode, boolean attackPressed, boolean abilityHeld) {
        if (inputMode == null) {
            return false;
        }
        return switch (inputMode) {
            case PASSIVE -> false;
            case ATTACK -> attackPressed;
            case USE -> abilityHeld;
            case ATTACK_OR_USE -> attackPressed || abilityHeld;
        };
    }

    public static void writeProfilesToBuf(PacketByteBuf buf, Collection<CustomProfileEntry> entries) {
        List<CustomProfileEntry> safeList = new ArrayList<>();
        if (entries != null) {
            for (CustomProfileEntry entry : entries) {
                if (entry != null && isValidEntityId(entry.entityType())) {
                    safeList.add(entry);
                    if (safeList.size() >= MAX_SYNC_ENTRIES) {
                        break;
                    }
                }
            }
        }
        buf.writeVarInt(safeList.size());
        for (CustomProfileEntry e : safeList) {
            buf.writeString(e.entityType(), MAX_ID_LENGTH);
            writeOptionalString(buf, e.requiredChip(), 32);
            writeOptionalInt(buf, e.energyCostPerSecond());
            writeOptionalString(buf, e.movementKind(), 32);
            writeOptionalDouble(buf, e.moveSpeed());
            writeOptionalDouble(buf, e.verticalSpeed());
            writeOptionalDouble(buf, e.jumpVelocity());
            writeOptionalBoolean(buf, e.immuneToFallDamage());
            writeOptionalInt(buf, e.abilityCooldownTicks());
            writeOptionalString(buf, e.abilityKey(), MAX_KEY_LENGTH);
            writeOptionalString(buf, e.abilityInput(), 32);
            boolean hasAbility = e.ability() != null;
            buf.writeBoolean(hasAbility);
            if (hasAbility) {
                AbilitySpec a = e.ability();
                buf.writeString(a.type(), 16);
                buf.writeDouble(a.reach());
                buf.writeDouble(a.damageMultiplier());
                buf.writeDouble(a.knockback());
                buf.writeDouble(a.dashSpeed());
                buf.writeDouble(a.dashLift());
            }
        }
    }

    public static Map<String, CustomProfileEntry> readProfilesFromBuf(PacketByteBuf buf) {
        int rawCount = buf.readVarInt();
        int count = Math.max(0, Math.min(rawCount, MAX_SYNC_ENTRIES));
        Map<String, CustomProfileEntry> result = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            String entityType = buf.readString(MAX_ID_LENGTH);
            String requiredChip = readBufOptionalString(buf, 32);
            Integer energyCost = readBufOptionalInt(buf);
            String movementKind = readBufOptionalString(buf, 32);
            Double moveSpeed = readBufOptionalDouble(buf);
            Double verticalSpeed = readBufOptionalDouble(buf);
            Double jumpVelocity = readBufOptionalDouble(buf);
            Boolean immuneToFall = readBufOptionalBoolean(buf);
            Integer cooldownTicks = readBufOptionalInt(buf);
            String abilityKey = readBufOptionalString(buf, MAX_KEY_LENGTH);
            String abilityInput = readBufOptionalString(buf, 32);
            AbilitySpec abilitySpec = null;
            if (buf.readBoolean()) {
                abilitySpec = new AbilitySpec(
                        buf.readString(16),
                        buf.readDouble(),
                        buf.readDouble(),
                        buf.readDouble(),
                        buf.readDouble(),
                        buf.readDouble()
                );
            }
            if (isValidEntityId(entityType)) {
                result.put(entityType, new CustomProfileEntry(
                        entityType,
                        requiredChip != null && parseChip(requiredChip) != null ? requiredChip : null,
                        energyCost != null ? clampInt(energyCost, MIN_ENERGY_COST, MAX_ENERGY_COST) : null,
                        movementKind,
                        moveSpeed != null ? clampDouble(moveSpeed, 0.25, MIN_MOVE_SPEED, MAX_MOVE_SPEED) : null,
                        verticalSpeed != null ? clampDouble(verticalSpeed, 0.14, MIN_VERTICAL_SPEED, MAX_VERTICAL_SPEED) : null,
                        jumpVelocity != null ? clampDouble(jumpVelocity, 0.42, MIN_JUMP_VELOCITY, MAX_JUMP_VELOCITY) : null,
                        immuneToFall,
                        cooldownTicks != null ? clampInt(cooldownTicks, MIN_COOLDOWN_TICKS, MAX_COOLDOWN_TICKS) : null,
                        abilityKey,
                        abilityInput,
                        abilitySpec
                ));
            }
        }
        return Collections.unmodifiableMap(result);
    }

    private static void writeOptionalString(PacketByteBuf buf, @Nullable String value, int maxLen) {
        buf.writeBoolean(value != null);
        if (value != null) {
            buf.writeString(value, maxLen);
        }
    }

    private static @Nullable String readBufOptionalString(PacketByteBuf buf, int maxLen) {
        return buf.readBoolean() ? buf.readString(maxLen) : null;
    }

    private static void writeOptionalInt(PacketByteBuf buf, @Nullable Integer value) {
        buf.writeBoolean(value != null);
        if (value != null) {
            buf.writeVarInt(value);
        }
    }

    private static @Nullable Integer readBufOptionalInt(PacketByteBuf buf) {
        return buf.readBoolean() ? buf.readVarInt() : null;
    }

    private static void writeOptionalDouble(PacketByteBuf buf, @Nullable Double value) {
        buf.writeBoolean(value != null);
        if (value != null) {
            buf.writeDouble(value);
        }
    }

    private static @Nullable Double readBufOptionalDouble(PacketByteBuf buf) {
        return buf.readBoolean() ? buf.readDouble() : null;
    }

    private static void writeOptionalBoolean(PacketByteBuf buf, @Nullable Boolean value) {
        buf.writeBoolean(value != null);
        if (value != null) {
            buf.writeBoolean(value);
        }
    }

    private static @Nullable Boolean readBufOptionalBoolean(PacketByteBuf buf) {
        return buf.readBoolean() ? buf.readBoolean() : null;
    }

    private static @Nullable String readOptionalString(JsonObject obj, String key, List<String> warnings, String ctx) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull()) {
            return null;
        }
        JsonPrimitive prim = el.isJsonPrimitive() ? el.getAsJsonPrimitive() : null;
        if (prim == null || !prim.isString()) {
            warnings.add(ctx + ": field '" + key + "' must be a string; ignoring.");
            return null;
        }
        return prim.getAsString().trim();
    }

    private static @Nullable Integer readOptionalInt(
            JsonObject obj, String key, int min, int max, List<String> warnings, String ctx
    ) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull()) {
            return null;
        }
        if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber()) {
            warnings.add(ctx + ": field '" + key + "' must be a number; ignoring.");
            return null;
        }
        double raw;
        try {
            raw = el.getAsDouble();
        } catch (Exception ex) {
            warnings.add(ctx + ": unparseable number for '" + key + "'; ignoring.");
            return null;
        }
        if (!Double.isFinite(raw)) {
            warnings.add(ctx + ": non-finite value for '" + key + "'; ignoring.");
            return null;
        }
        long rounded = Math.round(raw);
        if (Math.abs(raw - rounded) > 1.0E-6) {
            warnings.add(ctx + ": fractional value " + raw + " for '" + key + "'; rounded to " + rounded + ".");
        }
        int clamped = (int) Math.max(min, Math.min(max, rounded));
        if (rounded < min || rounded > max) {
            warnings.add(ctx + ": out-of-bounds value " + rounded + " for '" + key + "' (" + min + ".." + max + "); clamped to " + clamped + ".");
        }
        return clamped;
    }

    private static @Nullable Double readOptionalDouble(
            JsonObject obj, String key, double min, double max, List<String> warnings, String ctx
    ) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull()) {
            return null;
        }
        if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber()) {
            warnings.add(ctx + ": field '" + key + "' must be a number; ignoring.");
            return null;
        }
        double raw;
        try {
            raw = el.getAsDouble();
        } catch (Exception ex) {
            warnings.add(ctx + ": unparseable number for '" + key + "'; ignoring.");
            return null;
        }
        if (!Double.isFinite(raw)) {
            warnings.add(ctx + ": non-finite value for '" + key + "'; ignoring.");
            return null;
        }
        if (raw < min || raw > max) {
            double clamped = Math.max(min, Math.min(max, raw));
            warnings.add(ctx + ": out-of-bounds value " + raw + " for '" + key + "' (" + min + ".." + max + "); clamped to " + clamped + ".");
            return clamped;
        }
        return raw;
    }

    private static @Nullable Boolean readOptionalBoolean(JsonObject obj, String key, List<String> warnings, String ctx) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull()) {
            return null;
        }
        JsonPrimitive prim = el.isJsonPrimitive() ? el.getAsJsonPrimitive() : null;
        if (prim == null || !prim.isBoolean()) {
            warnings.add(ctx + ": field '" + key + "' must be a boolean; ignoring.");
            return null;
        }
        return prim.getAsBoolean();
    }

    private static double valueOrDefault(@Nullable Double value, double fallback) {
        return value != null ? value : fallback;
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double clampDouble(double value, double fallback, double min, double max) {
        if (!Double.isFinite(value)) {
            return fallback;
        }
        return Math.max(min, Math.min(max, value));
    }
}
