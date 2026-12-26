package com.neurolink.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.neurolink.logic.DangerScanRules;
import com.neurolink.logic.NeuralEnergyRules;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import net.minecraft.network.FriendlyByteBuf;

/**
 * Immutable NeuroLink configuration model organized into five sections, with pure JSON parsing,
 * missing-field completion, safe bounds clamping, and server gameplay snapshot serialization.
 */
public record NeuroLinkConfig(
        InterfacesConfig interfaces,
        EnergyConfig energy,
        OverloadConfig overload,
        AbilitiesConfig abilities,
        ClientConfig client
) {
    public static final NeuroLinkConfig DEFAULTS = new NeuroLinkConfig(
            InterfacesConfig.DEFAULTS,
            EnergyConfig.DEFAULTS,
            OverloadConfig.DEFAULTS,
            AbilitiesConfig.DEFAULTS,
            ClientConfig.DEFAULTS
    );

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    public NeuroLinkConfig {
        interfaces = interfaces != null ? interfaces.sanitized() : InterfacesConfig.DEFAULTS;
        energy = energy != null ? energy.sanitized() : EnergyConfig.DEFAULTS;
        overload = overload != null ? overload.sanitized() : OverloadConfig.DEFAULTS;
        abilities = abilities != null ? abilities.sanitized() : AbilitiesConfig.DEFAULTS;
        client = client != null ? client.sanitized() : ClientConfig.DEFAULTS;
    }

    public NeuroLinkConfig withServerSync(ServerSyncSnapshot snapshot) {
        if (snapshot == null) {
            return this;
        }
        return new NeuroLinkConfig(
                snapshot.interfaces(),
                snapshot.energy(),
                snapshot.overload(),
                snapshot.abilities(),
                this.client
        );
    }

    public ServerSyncSnapshot toServerSyncSnapshot() {
        return new ServerSyncSnapshot(interfaces, energy, overload, abilities);
    }

    public String toJson() {
        JsonObject root = new JsonObject();
        root.add("interfaces", interfaces.toJson());
        root.add("energy", energy.toJson());
        root.add("overload", overload.toJson());
        root.add("abilities", abilities.toJson());
        root.add("client", client.toJson());
        return GSON.toJson(root) + System.lineSeparator();
    }

    public static ParseResult parseJson(String rawJson) {
        List<String> warnings = new ArrayList<>();
        if (rawJson == null || rawJson.isBlank()) {
            warnings.add("Empty or missing config content; using defaults.");
            return new ParseResult(DEFAULTS, true, List.copyOf(warnings));
        }
        JsonObject root;
        try {
            JsonElement parsed = JsonParser.parseString(rawJson);
            if (!parsed.isJsonObject()) {
                warnings.add("Root JSON value is not an object; resetting to defaults.");
                return new ParseResult(DEFAULTS, true, List.copyOf(warnings));
            }
            root = parsed.getAsJsonObject();
        } catch (Exception ex) {
            warnings.add("Malformed JSON (" + ex.getMessage() + "); resetting to defaults.");
            return new ParseResult(DEFAULTS, true, List.copyOf(warnings));
        }

        ValidationContext ctx = new ValidationContext(warnings);
        InterfacesConfig ifaces = InterfacesConfig.fromJson(ctx.section(root, "interfaces"), ctx);
        EnergyConfig energyCfg = EnergyConfig.fromJson(ctx.section(root, "energy"), ctx);
        OverloadConfig overloadCfg = OverloadConfig.fromJson(ctx.section(root, "overload"), ctx);
        AbilitiesConfig abilitiesCfg = AbilitiesConfig.fromJson(ctx.section(root, "abilities"), ctx);
        ClientConfig clientCfg = ClientConfig.fromJson(ctx.section(root, "client"), ctx);
        ctx.checkUnexpectedKeys(root, "root", List.of("interfaces", "energy", "overload", "abilities", "client"));

        NeuroLinkConfig result = new NeuroLinkConfig(ifaces, energyCfg, overloadCfg, abilitiesCfg, clientCfg);
        return new ParseResult(result, ctx.modified, List.copyOf(warnings));
    }

    public record ParseResult(NeuroLinkConfig config, boolean modified, List<String> warnings) {
    }

    public record ServerSyncSnapshot(
            InterfacesConfig interfaces,
            EnergyConfig energy,
            OverloadConfig overload,
            AbilitiesConfig abilities
    ) {
        public ServerSyncSnapshot {
            interfaces = interfaces != null ? interfaces.sanitized() : InterfacesConfig.DEFAULTS;
            energy = energy != null ? energy.sanitized() : EnergyConfig.DEFAULTS;
            overload = overload != null ? overload.sanitized() : OverloadConfig.DEFAULTS;
            abilities = abilities != null ? abilities.sanitized() : AbilitiesConfig.DEFAULTS;
        }

        public void writeToBuf(FriendlyByteBuf buf) {
            buf.writeVarInt(interfaces.t1MaxEnergy());
            buf.writeVarInt(interfaces.t2MaxEnergy());
            buf.writeVarInt(interfaces.t3MaxEnergy());
            buf.writeVarInt(interfaces.t1SignalRadius());
            buf.writeVarInt(interfaces.t2SignalRadius());
            buf.writeVarInt(interfaces.t3SignalRadius());
            buf.writeVarInt(interfaces.chargerMaxBuffer());
            buf.writeVarInt(interfaces.chargerRatePerTick());

            buf.writeDouble(energy.energyCostMultiplier());
            buf.writeVarInt(energy.remotePullCost());
            buf.writeVarInt(energy.remoteInteractCost());
            buf.writeVarInt(energy.projectileTrackingCost());
            buf.writeVarInt(energy.telekineticHoverCost());
            buf.writeVarInt(energy.telekineticActionCost());
            buf.writeDouble(energy.projectionEnergyMultiplier());
            buf.writeVarInt(energy.stealthStartCost());
            buf.writeVarInt(energy.stealthCostPerSecond());
            buf.writeVarInt(energy.dangerScanCost());
            Map<String, Integer> fuels = energy.chargerFuels();
            buf.writeVarInt(fuels.size());
            for (Map.Entry<String, Integer> entry : fuels.entrySet()) {
                buf.writeUtf(entry.getKey());
                buf.writeVarInt(entry.getValue());
            }

            buf.writeDouble(overload.naturalDecayPerSecond());
            buf.writeDouble(overload.damageOverloadMultiplier());
            buf.writeDouble(overload.outOfRangeDisconnectSeconds());
            buf.writeDouble(overload.backlashCooldownSeconds());

            buf.writeDouble(abilities.remotePullMaxRange());
            buf.writeDouble(abilities.telekineticWorkT1Range());
            buf.writeDouble(abilities.telekineticWorkT2Range());
            buf.writeDouble(abilities.telekineticWorkT3Range());
            buf.writeDouble(abilities.remoteInteractMaxRange());
            buf.writeVarInt(abilities.remoteInteractMaxBindings());
            buf.writeDouble(abilities.projectileTrackingMaxRange());
            buf.writeDouble(abilities.projectileTrackingConeHalfAngle());
            buf.writeDouble(abilities.stealthMaxRange());
            buf.writeVarInt(abilities.stealthCooldownTicks());
            buf.writeDouble(abilities.dangerScanRadius());
            buf.writeVarInt(abilities.dangerScanCooldownTicks());
        }

        public static ServerSyncSnapshot readFromBuf(FriendlyByteBuf buf) {
            InterfacesConfig ifaces = new InterfacesConfig(
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt()
            );
            double energyCostMultiplier = buf.readDouble();
            int remotePullCost = buf.readVarInt();
            int remoteInteractCost = buf.readVarInt();
            int projectileTrackingCost = buf.readVarInt();
            int telekineticHoverCost = buf.readVarInt();
            int telekineticActionCost = buf.readVarInt();
            double projectionEnergyMultiplier = buf.readDouble();
            int stealthStartCost = buf.readVarInt();
            int stealthCostPerSecond = buf.readVarInt();
            int dangerScanCost = buf.readVarInt();
            int fuelCount = Math.max(0, buf.readVarInt());
            Map<String, Integer> chargerFuels = new LinkedHashMap<>();
            for (int i = 0; i < fuelCount; i++) {
                String itemId = buf.readUtf();
                int value = buf.readVarInt();
                chargerFuels.put(itemId, value);
            }
            EnergyConfig energyCfg = new EnergyConfig(
                    energyCostMultiplier,
                    remotePullCost,
                    remoteInteractCost,
                    projectileTrackingCost,
                    telekineticHoverCost,
                    telekineticActionCost,
                    projectionEnergyMultiplier,
                    stealthStartCost,
                    stealthCostPerSecond,
                    dangerScanCost,
                    chargerFuels
            );
            OverloadConfig overloadCfg = new OverloadConfig(
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble()
            );
            AbilitiesConfig abilitiesCfg = new AbilitiesConfig(
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readVarInt(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readVarInt(),
                    buf.readDouble(),
                    buf.readVarInt()
            );
            return new ServerSyncSnapshot(ifaces, energyCfg, overloadCfg, abilitiesCfg);
        }
    }

    public record InterfacesConfig(
            int t1MaxEnergy,
            int t2MaxEnergy,
            int t3MaxEnergy,
            int t1SignalRadius,
            int t2SignalRadius,
            int t3SignalRadius,
            int chargerMaxBuffer,
            int chargerRatePerTick
    ) {
        public static final int MIN_ENERGY = 100;
        public static final int MAX_ENERGY = 100_000;
        public static final int MIN_RADIUS = 8;
        public static final int MAX_RADIUS = 256;
        public static final int MIN_CHARGER_RATE = 1;
        public static final int MAX_CHARGER_RATE = 1_000;

        public static final InterfacesConfig DEFAULTS = new InterfacesConfig(
                1_000, 2_500, 6_000,
                24, 48, 80,
                2_000, 1
        );

        public InterfacesConfig {
            t1MaxEnergy = Bounds.clampInt(t1MaxEnergy, MIN_ENERGY, MAX_ENERGY);
            t2MaxEnergy = Bounds.clampInt(t2MaxEnergy, MIN_ENERGY, MAX_ENERGY);
            t3MaxEnergy = Bounds.clampInt(t3MaxEnergy, MIN_ENERGY, MAX_ENERGY);
            t1SignalRadius = Bounds.clampInt(t1SignalRadius, MIN_RADIUS, MAX_RADIUS);
            t2SignalRadius = Bounds.clampInt(t2SignalRadius, MIN_RADIUS, MAX_RADIUS);
            t3SignalRadius = Bounds.clampInt(t3SignalRadius, MIN_RADIUS, MAX_RADIUS);
            chargerMaxBuffer = Bounds.clampInt(chargerMaxBuffer, MIN_ENERGY, MAX_ENERGY);
            chargerRatePerTick = Bounds.clampInt(chargerRatePerTick, MIN_CHARGER_RATE, MAX_CHARGER_RATE);
        }

        public InterfacesConfig sanitized() {
            return this;
        }

        public int maxEnergyForTier(int tier) {
            if (tier >= 3) {
                return t3MaxEnergy;
            }
            return tier >= 2 ? t2MaxEnergy : t1MaxEnergy;
        }

        public int signalRadiusForTier(int tier) {
            if (tier >= 3) {
                return t3SignalRadius;
            }
            return tier >= 2 ? t2SignalRadius : t1SignalRadius;
        }

        JsonObject toJson() {
            JsonObject obj = new JsonObject();
            obj.addProperty("t1MaxEnergy", t1MaxEnergy);
            obj.addProperty("t2MaxEnergy", t2MaxEnergy);
            obj.addProperty("t3MaxEnergy", t3MaxEnergy);
            obj.addProperty("t1SignalRadius", t1SignalRadius);
            obj.addProperty("t2SignalRadius", t2SignalRadius);
            obj.addProperty("t3SignalRadius", t3SignalRadius);
            obj.addProperty("chargerMaxBuffer", chargerMaxBuffer);
            obj.addProperty("chargerRatePerTick", chargerRatePerTick);
            return obj;
        }

        static InterfacesConfig fromJson(JsonObject obj, ValidationContext ctx) {
            InterfacesConfig d = DEFAULTS;
            ctx.checkUnexpectedKeys(obj, "interfaces", List.of(
                    "t1MaxEnergy", "t2MaxEnergy", "t3MaxEnergy",
                    "t1SignalRadius", "t2SignalRadius", "t3SignalRadius",
                    "chargerMaxBuffer", "chargerRatePerTick"
            ));
            return new InterfacesConfig(
                    ctx.readInt(obj, "interfaces", "t1MaxEnergy", d.t1MaxEnergy, MIN_ENERGY, MAX_ENERGY),
                    ctx.readInt(obj, "interfaces", "t2MaxEnergy", d.t2MaxEnergy, MIN_ENERGY, MAX_ENERGY),
                    ctx.readInt(obj, "interfaces", "t3MaxEnergy", d.t3MaxEnergy, MIN_ENERGY, MAX_ENERGY),
                    ctx.readInt(obj, "interfaces", "t1SignalRadius", d.t1SignalRadius, MIN_RADIUS, MAX_RADIUS),
                    ctx.readInt(obj, "interfaces", "t2SignalRadius", d.t2SignalRadius, MIN_RADIUS, MAX_RADIUS),
                    ctx.readInt(obj, "interfaces", "t3SignalRadius", d.t3SignalRadius, MIN_RADIUS, MAX_RADIUS),
                    ctx.readInt(obj, "interfaces", "chargerMaxBuffer", d.chargerMaxBuffer, MIN_ENERGY, MAX_ENERGY),
                    ctx.readInt(obj, "interfaces", "chargerRatePerTick", d.chargerRatePerTick, MIN_CHARGER_RATE, MAX_CHARGER_RATE)
            );
        }
    }

    public record EnergyConfig(
            double energyCostMultiplier,
            int remotePullCost,
            int remoteInteractCost,
            int projectileTrackingCost,
            int telekineticHoverCost,
            int telekineticActionCost,
            double projectionEnergyMultiplier,
            int stealthStartCost,
            int stealthCostPerSecond,
            int dangerScanCost,
            Map<String, Integer> chargerFuels
    ) {
        public static final double MIN_MULTIPLIER = 0.0;
        public static final double MAX_MULTIPLIER = 10.0;
        public static final int MIN_COST = 0;
        public static final int MAX_COST = 1_000;
        public static final int MIN_STEALTH_START_COST = 0;
        public static final int MAX_STEALTH_START_COST = 500;
        public static final int MIN_STEALTH_PER_SEC_COST = 0;
        public static final int MAX_STEALTH_PER_SEC_COST = 200;
        public static final int MIN_DANGER_SCAN_COST = 0;
        public static final int MAX_DANGER_SCAN_COST = 32;
        public static final int MIN_FUEL_VALUE = 1;
        public static final int MAX_FUEL_VALUE = 100_000;
        private static final Pattern FUEL_ID_PATTERN = Pattern.compile("^[a-z0-9_.-]+:[a-z0-9_./-]+$");

        public static final Map<String, Integer> DEFAULT_CHARGER_FUELS = buildDefaultChargerFuels();
        public static final EnergyConfig DEFAULTS = new EnergyConfig(
                1.0, 10, 10, 20, 4, 8, 1.0, 25, 12, DangerScanRules.DEFAULT_ENERGY_COST, DEFAULT_CHARGER_FUELS
        );

        public EnergyConfig(
                double energyCostMultiplier,
                int remotePullCost,
                int remoteInteractCost,
                int projectileTrackingCost,
                int telekineticHoverCost,
                int telekineticActionCost,
                double projectionEnergyMultiplier
        ) {
            this(
                    energyCostMultiplier,
                    remotePullCost,
                    remoteInteractCost,
                    projectileTrackingCost,
                    telekineticHoverCost,
                    telekineticActionCost,
                    projectionEnergyMultiplier,
                    25,
                    12,
                    DangerScanRules.DEFAULT_ENERGY_COST,
                    DEFAULT_CHARGER_FUELS
            );
        }

        public EnergyConfig(
                double energyCostMultiplier,
                int remotePullCost,
                int remoteInteractCost,
                int projectileTrackingCost,
                int telekineticHoverCost,
                int telekineticActionCost,
                double projectionEnergyMultiplier,
                Map<String, Integer> chargerFuels
        ) {
            this(
                    energyCostMultiplier,
                    remotePullCost,
                    remoteInteractCost,
                    projectileTrackingCost,
                    telekineticHoverCost,
                    telekineticActionCost,
                    projectionEnergyMultiplier,
                    25,
                    12,
                    DangerScanRules.DEFAULT_ENERGY_COST,
                    chargerFuels
            );
        }

        public EnergyConfig(
                double energyCostMultiplier,
                int remotePullCost,
                int remoteInteractCost,
                int projectileTrackingCost,
                int telekineticHoverCost,
                int telekineticActionCost,
                double projectionEnergyMultiplier,
                int stealthStartCost,
                int stealthCostPerSecond,
                Map<String, Integer> chargerFuels
        ) {
            this(
                    energyCostMultiplier,
                    remotePullCost,
                    remoteInteractCost,
                    projectileTrackingCost,
                    telekineticHoverCost,
                    telekineticActionCost,
                    projectionEnergyMultiplier,
                    stealthStartCost,
                    stealthCostPerSecond,
                    DangerScanRules.DEFAULT_ENERGY_COST,
                    chargerFuels
            );
        }

        public EnergyConfig {
            energyCostMultiplier = Bounds.clampDouble(energyCostMultiplier, 1.0, MIN_MULTIPLIER, MAX_MULTIPLIER);
            remotePullCost = Bounds.clampInt(remotePullCost, MIN_COST, MAX_COST);
            remoteInteractCost = Bounds.clampInt(remoteInteractCost, MIN_COST, MAX_COST);
            projectileTrackingCost = Bounds.clampInt(projectileTrackingCost, MIN_COST, MAX_COST);
            telekineticHoverCost = Bounds.clampInt(telekineticHoverCost, MIN_COST, MAX_COST);
            telekineticActionCost = Bounds.clampInt(telekineticActionCost, MIN_COST, MAX_COST);
            projectionEnergyMultiplier = Bounds.clampDouble(projectionEnergyMultiplier, 1.0, MIN_MULTIPLIER, MAX_MULTIPLIER);
            stealthStartCost = Bounds.clampInt(stealthStartCost, MIN_STEALTH_START_COST, MAX_STEALTH_START_COST);
            stealthCostPerSecond = Bounds.clampInt(stealthCostPerSecond, MIN_STEALTH_PER_SEC_COST, MAX_STEALTH_PER_SEC_COST);
            dangerScanCost = Bounds.clampInt(dangerScanCost, MIN_DANGER_SCAN_COST, MAX_DANGER_SCAN_COST);
            chargerFuels = sanitizeFuelMap(chargerFuels);
        }

        private static Map<String, Integer> buildDefaultChargerFuels() {
            Map<String, Integer> defaults = new LinkedHashMap<>();
            defaults.put("minecraft:redstone", NeuralEnergyRules.FUEL_REDSTONE_VALUE);
            defaults.put("minecraft:amethyst_shard", NeuralEnergyRules.FUEL_AMETHYST_VALUE);
            defaults.put("minecraft:redstone_block", NeuralEnergyRules.FUEL_REDSTONE_BLOCK_VALUE);
            return Collections.unmodifiableMap(defaults);
        }

        private static Map<String, Integer> sanitizeFuelMap(Map<String, Integer> raw) {
            if (raw == null) {
                return DEFAULT_CHARGER_FUELS;
            }
            Map<String, Integer> cleaned = new LinkedHashMap<>();
            for (Map.Entry<String, Integer> entry : raw.entrySet()) {
                String key = entry.getKey();
                Integer val = entry.getValue();
                if (isValidFuelItemId(key) && val != null) {
                    cleaned.put(key, Bounds.clampInt(val, MIN_FUEL_VALUE, MAX_FUEL_VALUE));
                }
            }
            return Collections.unmodifiableMap(cleaned);
        }

        public static boolean isValidFuelItemId(String itemId) {
            return itemId != null && FUEL_ID_PATTERN.matcher(itemId).matches();
        }

        public EnergyConfig sanitized() {
            return this;
        }

        JsonObject toJson() {
            JsonObject obj = new JsonObject();
            obj.addProperty("energyCostMultiplier", energyCostMultiplier);
            obj.addProperty("remotePullCost", remotePullCost);
            obj.addProperty("remoteInteractCost", remoteInteractCost);
            obj.addProperty("projectileTrackingCost", projectileTrackingCost);
            obj.addProperty("telekineticHoverCost", telekineticHoverCost);
            obj.addProperty("telekineticActionCost", telekineticActionCost);
            obj.addProperty("projectionEnergyMultiplier", projectionEnergyMultiplier);
            obj.addProperty("stealthStartCost", stealthStartCost);
            obj.addProperty("stealthCostPerSecond", stealthCostPerSecond);
            obj.addProperty("dangerScanCost", dangerScanCost);
            JsonObject fuelsObj = new JsonObject();
            for (Map.Entry<String, Integer> entry : chargerFuels.entrySet()) {
                fuelsObj.addProperty(entry.getKey(), entry.getValue());
            }
            obj.add("chargerFuels", fuelsObj);
            return obj;
        }

        static EnergyConfig fromJson(JsonObject obj, ValidationContext ctx) {
            EnergyConfig d = DEFAULTS;
            ctx.checkUnexpectedKeys(obj, "energy", List.of(
                    "energyCostMultiplier", "remotePullCost", "remoteInteractCost",
                    "projectileTrackingCost", "telekineticHoverCost", "telekineticActionCost",
                    "projectionEnergyMultiplier", "stealthStartCost", "stealthCostPerSecond",
                    "dangerScanCost", "chargerFuels"
            ));
            return new EnergyConfig(
                    ctx.readDouble(obj, "energy", "energyCostMultiplier", d.energyCostMultiplier, MIN_MULTIPLIER, MAX_MULTIPLIER),
                    ctx.readInt(obj, "energy", "remotePullCost", d.remotePullCost, MIN_COST, MAX_COST),
                    ctx.readInt(obj, "energy", "remoteInteractCost", d.remoteInteractCost, MIN_COST, MAX_COST),
                    ctx.readInt(obj, "energy", "projectileTrackingCost", d.projectileTrackingCost, MIN_COST, MAX_COST),
                    ctx.readInt(obj, "energy", "telekineticHoverCost", d.telekineticHoverCost, MIN_COST, MAX_COST),
                    ctx.readInt(obj, "energy", "telekineticActionCost", d.telekineticActionCost, MIN_COST, MAX_COST),
                    ctx.readDouble(obj, "energy", "projectionEnergyMultiplier", d.projectionEnergyMultiplier, MIN_MULTIPLIER, MAX_MULTIPLIER),
                    ctx.readInt(obj, "energy", "stealthStartCost", d.stealthStartCost, MIN_STEALTH_START_COST, MAX_STEALTH_START_COST),
                    ctx.readInt(obj, "energy", "stealthCostPerSecond", d.stealthCostPerSecond, MIN_STEALTH_PER_SEC_COST, MAX_STEALTH_PER_SEC_COST),
                    ctx.readInt(obj, "energy", "dangerScanCost", d.dangerScanCost, MIN_DANGER_SCAN_COST, MAX_DANGER_SCAN_COST),
                    ctx.readFuelMap(obj, "energy", "chargerFuels", d.chargerFuels, MIN_FUEL_VALUE, MAX_FUEL_VALUE)
            );
        }
    }

    public record OverloadConfig(
            double naturalDecayPerSecond,
            double damageOverloadMultiplier,
            double outOfRangeDisconnectSeconds,
            double backlashCooldownSeconds
    ) {
        public static final double MIN_DECAY = 0.1;
        public static final double MAX_DECAY = 50.0;
        public static final double MIN_DAMAGE_MULT = 0.0;
        public static final double MAX_DAMAGE_MULT = 25.0;
        public static final double MIN_OOR_SECONDS = 0.5;
        public static final double MAX_OOR_SECONDS = 30.0;
        public static final double MIN_COOLDOWN_SECONDS = 0.0;
        public static final double MAX_COOLDOWN_SECONDS = 300.0;

        public static final OverloadConfig DEFAULTS = new OverloadConfig(3.0, 4.0, 3.0, 15.0);

        public OverloadConfig {
            naturalDecayPerSecond = Bounds.clampDouble(naturalDecayPerSecond, 3.0, MIN_DECAY, MAX_DECAY);
            damageOverloadMultiplier = Bounds.clampDouble(damageOverloadMultiplier, 4.0, MIN_DAMAGE_MULT, MAX_DAMAGE_MULT);
            outOfRangeDisconnectSeconds = Bounds.clampDouble(outOfRangeDisconnectSeconds, 3.0, MIN_OOR_SECONDS, MAX_OOR_SECONDS);
            backlashCooldownSeconds = Bounds.clampDouble(backlashCooldownSeconds, 15.0, MIN_COOLDOWN_SECONDS, MAX_COOLDOWN_SECONDS);
        }

        public OverloadConfig sanitized() {
            return this;
        }

        public int outOfRangeMaxTicks() {
            return Math.max(1, (int) Math.round(outOfRangeDisconnectSeconds * 20.0));
        }

        public int backlashCooldownTicks() {
            return Math.max(0, (int) Math.round(backlashCooldownSeconds * 20.0));
        }

        JsonObject toJson() {
            JsonObject obj = new JsonObject();
            obj.addProperty("naturalDecayPerSecond", naturalDecayPerSecond);
            obj.addProperty("damageOverloadMultiplier", damageOverloadMultiplier);
            obj.addProperty("outOfRangeDisconnectSeconds", outOfRangeDisconnectSeconds);
            obj.addProperty("backlashCooldownSeconds", backlashCooldownSeconds);
            return obj;
        }

        static OverloadConfig fromJson(JsonObject obj, ValidationContext ctx) {
            OverloadConfig d = DEFAULTS;
            ctx.checkUnexpectedKeys(obj, "overload", List.of(
                    "naturalDecayPerSecond", "damageOverloadMultiplier",
                    "outOfRangeDisconnectSeconds", "backlashCooldownSeconds"
            ));
            return new OverloadConfig(
                    ctx.readDouble(obj, "overload", "naturalDecayPerSecond", d.naturalDecayPerSecond, MIN_DECAY, MAX_DECAY),
                    ctx.readDouble(obj, "overload", "damageOverloadMultiplier", d.damageOverloadMultiplier, MIN_DAMAGE_MULT, MAX_DAMAGE_MULT),
                    ctx.readDouble(obj, "overload", "outOfRangeDisconnectSeconds", d.outOfRangeDisconnectSeconds, MIN_OOR_SECONDS, MAX_OOR_SECONDS),
                    ctx.readDouble(obj, "overload", "backlashCooldownSeconds", d.backlashCooldownSeconds, MIN_COOLDOWN_SECONDS, MAX_COOLDOWN_SECONDS)
            );
        }
    }

    public record AbilitiesConfig(
            double remotePullMaxRange,
            double telekineticWorkT1Range,
            double telekineticWorkT2Range,
            double telekineticWorkT3Range,
            double remoteInteractMaxRange,
            int remoteInteractMaxBindings,
            double projectileTrackingMaxRange,
            double projectileTrackingConeHalfAngle,
            double stealthMaxRange,
            int stealthCooldownTicks,
            double dangerScanRadius,
            int dangerScanCooldownTicks
    ) {
        public static final double MIN_RANGE = 4.0;
        public static final double MAX_RANGE = 64.0;
        public static final double MIN_TRACK_RANGE = 8.0;
        public static final double MAX_TRACK_RANGE = 128.0;
        public static final int MIN_BINDINGS = 1;
        public static final int MAX_BINDINGS = 12;
        public static final double MIN_CONE_ANGLE = 5.0;
        public static final double MAX_CONE_ANGLE = 90.0;
        public static final double MIN_STEALTH_RANGE = 8.0;
        public static final double MAX_STEALTH_RANGE = 512.0;
        public static final int MIN_STEALTH_COOLDOWN_TICKS = 20;
        public static final int MAX_STEALTH_COOLDOWN_TICKS = 1_200;
        public static final double MIN_DANGER_SCAN_RADIUS = 8.0;
        public static final double MAX_DANGER_SCAN_RADIUS = 48.0;
        public static final int MIN_DANGER_SCAN_COOLDOWN_TICKS = 20;
        public static final int MAX_DANGER_SCAN_COOLDOWN_TICKS = 1_200;

        public static final AbilitiesConfig DEFAULTS = new AbilitiesConfig(
                20.0,
                16.0, 22.0, 28.0,
                24.0, 6,
                48.0, 45.0,
                64.0, 200,
                DangerScanRules.DEFAULT_RADIUS, DangerScanRules.DEFAULT_COOLDOWN_TICKS
        );

        public AbilitiesConfig(
                double remotePullMaxRange,
                double telekineticWorkT1Range,
                double telekineticWorkT2Range,
                double telekineticWorkT3Range,
                double remoteInteractMaxRange,
                int remoteInteractMaxBindings,
                double projectileTrackingMaxRange,
                double projectileTrackingConeHalfAngle
        ) {
            this(
                    remotePullMaxRange,
                    telekineticWorkT1Range,
                    telekineticWorkT2Range,
                    telekineticWorkT3Range,
                    remoteInteractMaxRange,
                    remoteInteractMaxBindings,
                    projectileTrackingMaxRange,
                    projectileTrackingConeHalfAngle,
                    64.0,
                    200,
                    DangerScanRules.DEFAULT_RADIUS,
                    DangerScanRules.DEFAULT_COOLDOWN_TICKS
            );
        }

        public AbilitiesConfig(
                double remotePullMaxRange,
                double telekineticWorkT1Range,
                double telekineticWorkT2Range,
                double telekineticWorkT3Range,
                double remoteInteractMaxRange,
                int remoteInteractMaxBindings,
                double projectileTrackingMaxRange,
                double projectileTrackingConeHalfAngle,
                double stealthMaxRange,
                int stealthCooldownTicks
        ) {
            this(
                    remotePullMaxRange,
                    telekineticWorkT1Range,
                    telekineticWorkT2Range,
                    telekineticWorkT3Range,
                    remoteInteractMaxRange,
                    remoteInteractMaxBindings,
                    projectileTrackingMaxRange,
                    projectileTrackingConeHalfAngle,
                    stealthMaxRange,
                    stealthCooldownTicks,
                    DangerScanRules.DEFAULT_RADIUS,
                    DangerScanRules.DEFAULT_COOLDOWN_TICKS
            );
        }

        public AbilitiesConfig {
            remotePullMaxRange = Bounds.clampDouble(remotePullMaxRange, 20.0, MIN_RANGE, MAX_RANGE);
            telekineticWorkT1Range = Bounds.clampDouble(telekineticWorkT1Range, 16.0, MIN_RANGE, MAX_RANGE);
            telekineticWorkT2Range = Bounds.clampDouble(telekineticWorkT2Range, 22.0, MIN_RANGE, MAX_RANGE);
            telekineticWorkT3Range = Bounds.clampDouble(telekineticWorkT3Range, 28.0, MIN_RANGE, MAX_RANGE);
            remoteInteractMaxRange = Bounds.clampDouble(remoteInteractMaxRange, 24.0, MIN_RANGE, MAX_RANGE);
            remoteInteractMaxBindings = Bounds.clampInt(remoteInteractMaxBindings, MIN_BINDINGS, MAX_BINDINGS);
            projectileTrackingMaxRange = Bounds.clampDouble(projectileTrackingMaxRange, 48.0, MIN_TRACK_RANGE, MAX_TRACK_RANGE);
            projectileTrackingConeHalfAngle = Bounds.clampDouble(projectileTrackingConeHalfAngle, 45.0, MIN_CONE_ANGLE, MAX_CONE_ANGLE);
            stealthMaxRange = Bounds.clampDouble(stealthMaxRange, 64.0, MIN_STEALTH_RANGE, MAX_STEALTH_RANGE);
            stealthCooldownTicks = Bounds.clampInt(stealthCooldownTicks, MIN_STEALTH_COOLDOWN_TICKS, MAX_STEALTH_COOLDOWN_TICKS);
            dangerScanRadius = Bounds.clampDouble(dangerScanRadius, DangerScanRules.DEFAULT_RADIUS, MIN_DANGER_SCAN_RADIUS, MAX_DANGER_SCAN_RADIUS);
            dangerScanCooldownTicks = Bounds.clampInt(dangerScanCooldownTicks, MIN_DANGER_SCAN_COOLDOWN_TICKS, MAX_DANGER_SCAN_COOLDOWN_TICKS);
        }

        public AbilitiesConfig sanitized() {
            return this;
        }

        public double telekineticWorkRangeForTier(int tier) {
            if (tier >= 3) {
                return telekineticWorkT3Range;
            }
            return tier >= 2 ? telekineticWorkT2Range : telekineticWorkT1Range;
        }

        public double projectileFlightMaxRange() {
            return Math.max(64.0, projectileTrackingMaxRange + 16.0);
        }

        JsonObject toJson() {
            JsonObject obj = new JsonObject();
            obj.addProperty("remotePullMaxRange", remotePullMaxRange);
            obj.addProperty("telekineticWorkT1Range", telekineticWorkT1Range);
            obj.addProperty("telekineticWorkT2Range", telekineticWorkT2Range);
            obj.addProperty("telekineticWorkT3Range", telekineticWorkT3Range);
            obj.addProperty("remoteInteractMaxRange", remoteInteractMaxRange);
            obj.addProperty("remoteInteractMaxBindings", remoteInteractMaxBindings);
            obj.addProperty("projectileTrackingMaxRange", projectileTrackingMaxRange);
            obj.addProperty("projectileTrackingConeHalfAngle", projectileTrackingConeHalfAngle);
            obj.addProperty("stealthMaxRange", stealthMaxRange);
            obj.addProperty("stealthCooldownTicks", stealthCooldownTicks);
            obj.addProperty("dangerScanRadius", dangerScanRadius);
            obj.addProperty("dangerScanCooldownTicks", dangerScanCooldownTicks);
            return obj;
        }

        static AbilitiesConfig fromJson(JsonObject obj, ValidationContext ctx) {
            AbilitiesConfig d = DEFAULTS;
            ctx.checkUnexpectedKeys(
                    obj,
                    "abilities",
                    List.of(
                            "remotePullMaxRange",
                            "telekineticWorkT1Range", "telekineticWorkT2Range", "telekineticWorkT3Range",
                            "remoteInteractMaxRange", "remoteInteractMaxBindings",
                            "projectileTrackingMaxRange", "projectileTrackingConeHalfAngle",
                            "stealthMaxRange", "stealthCooldownTicks",
                            "dangerScanRadius", "dangerScanCooldownTicks"
                    ),
                    List.of("stealthMaxDurationTicks")
            );
            return new AbilitiesConfig(
                    ctx.readDouble(obj, "abilities", "remotePullMaxRange", d.remotePullMaxRange, MIN_RANGE, MAX_RANGE),
                    ctx.readDouble(obj, "abilities", "telekineticWorkT1Range", d.telekineticWorkT1Range, MIN_RANGE, MAX_RANGE),
                    ctx.readDouble(obj, "abilities", "telekineticWorkT2Range", d.telekineticWorkT2Range, MIN_RANGE, MAX_RANGE),
                    ctx.readDouble(obj, "abilities", "telekineticWorkT3Range", d.telekineticWorkT3Range, MIN_RANGE, MAX_RANGE),
                    ctx.readDouble(obj, "abilities", "remoteInteractMaxRange", d.remoteInteractMaxRange, MIN_RANGE, MAX_RANGE),
                    ctx.readInt(obj, "abilities", "remoteInteractMaxBindings", d.remoteInteractMaxBindings, MIN_BINDINGS, MAX_BINDINGS),
                    ctx.readDouble(obj, "abilities", "projectileTrackingMaxRange", d.projectileTrackingMaxRange, MIN_TRACK_RANGE, MAX_TRACK_RANGE),
                    ctx.readDouble(obj, "abilities", "projectileTrackingConeHalfAngle", d.projectileTrackingConeHalfAngle, MIN_CONE_ANGLE, MAX_CONE_ANGLE),
                    ctx.readDouble(obj, "abilities", "stealthMaxRange", d.stealthMaxRange, MIN_STEALTH_RANGE, MAX_STEALTH_RANGE),
                    ctx.readInt(obj, "abilities", "stealthCooldownTicks", d.stealthCooldownTicks, MIN_STEALTH_COOLDOWN_TICKS, MAX_STEALTH_COOLDOWN_TICKS),
                    ctx.readDouble(obj, "abilities", "dangerScanRadius", d.dangerScanRadius, MIN_DANGER_SCAN_RADIUS, MAX_DANGER_SCAN_RADIUS),
                    ctx.readInt(obj, "abilities", "dangerScanCooldownTicks", d.dangerScanCooldownTicks, MIN_DANGER_SCAN_COOLDOWN_TICKS, MAX_DANGER_SCAN_COOLDOWN_TICKS)
            );
        }
    }

    public record ClientConfig(
            boolean enableArHud,
            double hudOpacity,
            boolean showCrosshairActionCards,
            boolean showInventoryTerminalTabs,
            int inventoryTerminalTabOffsetX,
            int inventoryTerminalTabOffsetY
    ) {
        public static final double MIN_OPACITY = 0.2;
        public static final double MAX_OPACITY = 1.0;
        public static final int MIN_TAB_OFFSET_X = -120;
        public static final int MAX_TAB_OFFSET_X = 120;
        public static final int MIN_TAB_OFFSET_Y = -60;
        public static final int MAX_TAB_OFFSET_Y = 60;

        public static final ClientConfig DEFAULTS = new ClientConfig(true, 1.0, true, true, 0, 0);

        public ClientConfig(
                boolean enableArHud,
                double hudOpacity,
                boolean showCrosshairActionCards
        ) {
            this(enableArHud, hudOpacity, showCrosshairActionCards, true, 0, 0);
        }

        public ClientConfig {
            hudOpacity = Bounds.clampDouble(hudOpacity, 1.0, MIN_OPACITY, MAX_OPACITY);
            inventoryTerminalTabOffsetX = Bounds.clampInt(inventoryTerminalTabOffsetX, MIN_TAB_OFFSET_X, MAX_TAB_OFFSET_X);
            inventoryTerminalTabOffsetY = Bounds.clampInt(inventoryTerminalTabOffsetY, MIN_TAB_OFFSET_Y, MAX_TAB_OFFSET_Y);
        }

        public ClientConfig sanitized() {
            return this;
        }

        public float hudOpacityFloat() {
            return (float) hudOpacity;
        }

        JsonObject toJson() {
            JsonObject obj = new JsonObject();
            obj.addProperty("enableArHud", enableArHud);
            obj.addProperty("hudOpacity", hudOpacity);
            obj.addProperty("showCrosshairActionCards", showCrosshairActionCards);
            obj.addProperty("showInventoryTerminalTabs", showInventoryTerminalTabs);
            obj.addProperty("inventoryTerminalTabOffsetX", inventoryTerminalTabOffsetX);
            obj.addProperty("inventoryTerminalTabOffsetY", inventoryTerminalTabOffsetY);
            return obj;
        }

        static ClientConfig fromJson(JsonObject obj, ValidationContext ctx) {
            ClientConfig d = DEFAULTS;
            ctx.checkUnexpectedKeys(obj, "client", List.of(
                    "enableArHud", "hudOpacity", "showCrosshairActionCards",
                    "showInventoryTerminalTabs", "inventoryTerminalTabOffsetX", "inventoryTerminalTabOffsetY"
            ));
            return new ClientConfig(
                    ctx.readBoolean(obj, "client", "enableArHud", d.enableArHud),
                    ctx.readDouble(obj, "client", "hudOpacity", d.hudOpacity, MIN_OPACITY, MAX_OPACITY),
                    ctx.readBoolean(obj, "client", "showCrosshairActionCards", d.showCrosshairActionCards),
                    ctx.readBoolean(obj, "client", "showInventoryTerminalTabs", d.showInventoryTerminalTabs),
                    ctx.readInt(obj, "client", "inventoryTerminalTabOffsetX", d.inventoryTerminalTabOffsetX, MIN_TAB_OFFSET_X, MAX_TAB_OFFSET_X),
                    ctx.readInt(obj, "client", "inventoryTerminalTabOffsetY", d.inventoryTerminalTabOffsetY, MIN_TAB_OFFSET_Y, MAX_TAB_OFFSET_Y)
            );
        }
    }

    private static final class Bounds {
        private Bounds() {
        }

        static int clampInt(int value, int min, int max) {
            return Math.max(min, Math.min(max, value));
        }

        static double clampDouble(double value, double fallback, double min, double max) {
            if (!Double.isFinite(value)) {
                return fallback;
            }
            return Math.max(min, Math.min(max, value));
        }
    }

    private static final class ValidationContext {
        final List<String> warnings;
        boolean modified = false;

        ValidationContext(List<String> warnings) {
            this.warnings = warnings;
        }

        JsonObject section(JsonObject root, String key) {
            JsonElement el = root.get(key);
            if (el == null || el.isJsonNull()) {
                modified = true;
                return new JsonObject();
            }
            if (!el.isJsonObject()) {
                warnings.add("Section '" + key + "' is not a JSON object; using defaults.");
                modified = true;
                return new JsonObject();
            }
            return el.getAsJsonObject();
        }

        void checkUnexpectedKeys(JsonObject obj, String sectionName, List<String> allowedKeys) {
            checkUnexpectedKeys(obj, sectionName, allowedKeys, List.of());
        }

        void checkUnexpectedKeys(
                JsonObject obj,
                String sectionName,
                List<String> allowedKeys,
                List<String> legacyIgnoredKeys
        ) {
            for (String key : obj.keySet()) {
                if (allowedKeys.contains(key)) {
                    continue;
                }
                if (legacyIgnoredKeys.contains(key)) {
                    modified = true;
                    continue;
                }
                warnings.add("Removing unrecognized key '" + sectionName + "." + key + "'.");
                modified = true;
            }
        }

        int readInt(JsonObject obj, String section, String key, int defaultValue, int min, int max) {
            JsonElement el = obj.get(key);
            if (el == null || el.isJsonNull()) {
                modified = true;
                return defaultValue;
            }
            if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber()) {
                warnings.add("Invalid integer for '" + section + "." + key + "'; resetting to " + defaultValue + ".");
                modified = true;
                return defaultValue;
            }
            double raw;
            try {
                raw = el.getAsDouble();
            } catch (Exception ex) {
                warnings.add("Unparseable number for '" + section + "." + key + "'; resetting to " + defaultValue + ".");
                modified = true;
                return defaultValue;
            }
            if (!Double.isFinite(raw)) {
                warnings.add("Non-finite number for '" + section + "." + key + "'; resetting to " + defaultValue + ".");
                modified = true;
                return defaultValue;
            }
            long rounded = Math.round(raw);
            if (Math.abs(raw - rounded) > 1.0E-6) {
                warnings.add("Fractional value " + raw + " for '" + section + "." + key + "'; rounded to " + rounded + ".");
                modified = true;
            }
            if (rounded < min || rounded > max) {
                int clamped = (int) Math.max(min, Math.min(max, rounded));
                warnings.add("Out-of-bounds value " + rounded + " for '" + section + "." + key + "' (" + min + ".." + max + "); clamped to " + clamped + ".");
                modified = true;
                return clamped;
            }
            return (int) rounded;
        }

        double readDouble(JsonObject obj, String section, String key, double defaultValue, double min, double max) {
            JsonElement el = obj.get(key);
            if (el == null || el.isJsonNull()) {
                modified = true;
                return defaultValue;
            }
            if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber()) {
                warnings.add("Invalid number for '" + section + "." + key + "'; resetting to " + defaultValue + ".");
                modified = true;
                return defaultValue;
            }
            double raw;
            try {
                raw = el.getAsDouble();
            } catch (Exception ex) {
                warnings.add("Unparseable number for '" + section + "." + key + "'; resetting to " + defaultValue + ".");
                modified = true;
                return defaultValue;
            }
            if (!Double.isFinite(raw)) {
                warnings.add("Non-finite value for '" + section + "." + key + "'; resetting to " + defaultValue + ".");
                modified = true;
                return defaultValue;
            }
            if (raw < min || raw > max) {
                double clamped = Math.max(min, Math.min(max, raw));
                warnings.add("Out-of-bounds value " + raw + " for '" + section + "." + key + "' (" + min + ".." + max + "); clamped to " + clamped + ".");
                modified = true;
                return clamped;
            }
            return raw;
        }

        boolean readBoolean(JsonObject obj, String section, String key, boolean defaultValue) {
            JsonElement el = obj.get(key);
            if (el == null || el.isJsonNull()) {
                modified = true;
                return defaultValue;
            }
            JsonPrimitive prim = el.isJsonPrimitive() ? el.getAsJsonPrimitive() : null;
            if (prim == null || !prim.isBoolean()) {
                warnings.add("Invalid boolean for '" + section + "." + key + "'; resetting to " + defaultValue + ".");
                modified = true;
                return defaultValue;
            }
            return prim.getAsBoolean();
        }

        String readString(JsonObject obj, String section, String key, String defaultValue) {
            JsonElement el = obj.get(key);
            if (el == null || el.isJsonNull()) {
                modified = true;
                return defaultValue;
            }
            JsonPrimitive prim = el.isJsonPrimitive() ? el.getAsJsonPrimitive() : null;
            if (prim == null || !prim.isString()) {
                warnings.add("Invalid string for '" + section + "." + key + "'; resetting to default.");
                modified = true;
                return defaultValue;
            }
            return prim.getAsString();
        }

        Map<String, Integer> readFuelMap(
                JsonObject obj,
                String section,
                String key,
                Map<String, Integer> defaultMap,
                int min,
                int max
        ) {
            JsonElement el = obj.get(key);
            if (el == null || el.isJsonNull()) {
                modified = true;
                return defaultMap;
            }
            if (!el.isJsonObject()) {
                warnings.add("Invalid fuel map for '" + section + "." + key + "'; resetting to defaults.");
                modified = true;
                return defaultMap;
            }
            Map<String, Integer> result = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> entry : el.getAsJsonObject().entrySet()) {
                String itemId = entry.getKey();
                JsonElement val = entry.getValue();
                if (!EnergyConfig.isValidFuelItemId(itemId)) {
                    warnings.add("Skipping invalid fuel item ID '" + itemId + "' in '" + section + "." + key + "'.");
                    modified = true;
                    continue;
                }
                if (val == null || !val.isJsonPrimitive() || !val.getAsJsonPrimitive().isNumber()) {
                    warnings.add("Skipping non-numeric fuel value for '" + itemId + "' in '" + section + "." + key + "'.");
                    modified = true;
                    continue;
                }
                double raw;
                try {
                    raw = val.getAsDouble();
                } catch (Exception ex) {
                    warnings.add("Skipping unparseable fuel value for '" + itemId + "' in '" + section + "." + key + "'.");
                    modified = true;
                    continue;
                }
                if (!Double.isFinite(raw)) {
                    warnings.add("Skipping non-finite fuel value for '" + itemId + "' in '" + section + "." + key + "'.");
                    modified = true;
                    continue;
                }
                long rounded = Math.round(raw);
                if (Math.abs(raw - rounded) > 1.0E-6) {
                    warnings.add("Fractional fuel value " + raw + " for '" + section + "." + key + "." + itemId + "'; rounded to " + rounded + ".");
                    modified = true;
                }
                int clamped = (int) Math.max(min, Math.min(max, rounded));
                if (rounded < min || rounded > max) {
                    warnings.add("Out-of-bounds fuel value " + rounded + " for '" + section + "." + key + "." + itemId + "' (" + min + ".." + max + "); clamped to " + clamped + ".");
                    modified = true;
                }
                result.put(itemId, clamped);
            }
            return Collections.unmodifiableMap(result);
        }
    }
}
