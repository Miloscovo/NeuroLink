package com.neurolink.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import net.minecraft.network.PacketByteBuf;

import java.util.ArrayList;
import java.util.List;

/**
 * Immutable NeuroLink configuration model organized into six sections, with pure JSON parsing,
 * missing-field completion, safe bounds clamping, and server gameplay snapshot serialization
 * (server-only {@code aiBuilder} credentials are never synchronized to clients).
 */
public record NeuroLinkConfig(
        InterfacesConfig interfaces,
        EnergyConfig energy,
        OverloadConfig overload,
        AbilitiesConfig abilities,
        ClientConfig client,
        AiBuilderConfig aiBuilder
) {
    public static final NeuroLinkConfig DEFAULTS = new NeuroLinkConfig(
            InterfacesConfig.DEFAULTS,
            EnergyConfig.DEFAULTS,
            OverloadConfig.DEFAULTS,
            AbilitiesConfig.DEFAULTS,
            ClientConfig.DEFAULTS,
            AiBuilderConfig.DEFAULTS
    );

    public NeuroLinkConfig(
            InterfacesConfig interfaces,
            EnergyConfig energy,
            OverloadConfig overload,
            AbilitiesConfig abilities,
            ClientConfig client
    ) {
        this(interfaces, energy, overload, abilities, client, AiBuilderConfig.DEFAULTS);
    }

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
        aiBuilder = aiBuilder != null ? aiBuilder.sanitized() : AiBuilderConfig.DEFAULTS;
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
                this.client,
                this.aiBuilder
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
        root.add("aiBuilder", aiBuilder.toJson());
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
        AiBuilderConfig aiBuilderCfg = AiBuilderConfig.fromJson(ctx.section(root, "aiBuilder"), ctx);
        ctx.checkUnexpectedKeys(root, "root", List.of("interfaces", "energy", "overload", "abilities", "client", "aiBuilder"));

        NeuroLinkConfig result = new NeuroLinkConfig(ifaces, energyCfg, overloadCfg, abilitiesCfg, clientCfg, aiBuilderCfg);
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

        public void writeToBuf(PacketByteBuf buf) {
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
            buf.writeVarInt(abilities.virtualSpaceRadius());
        }

        public static ServerSyncSnapshot readFromBuf(PacketByteBuf buf) {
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
            EnergyConfig energyCfg = new EnergyConfig(
                    buf.readDouble(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readDouble()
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
                    buf.readDouble(), buf.isReadable() ? buf.readVarInt() : 96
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
            t1MaxEnergy = clampInt(t1MaxEnergy, MIN_ENERGY, MAX_ENERGY);
            t2MaxEnergy = clampInt(t2MaxEnergy, MIN_ENERGY, MAX_ENERGY);
            t3MaxEnergy = clampInt(t3MaxEnergy, MIN_ENERGY, MAX_ENERGY);
            t1SignalRadius = clampInt(t1SignalRadius, MIN_RADIUS, MAX_RADIUS);
            t2SignalRadius = clampInt(t2SignalRadius, MIN_RADIUS, MAX_RADIUS);
            t3SignalRadius = clampInt(t3SignalRadius, MIN_RADIUS, MAX_RADIUS);
            chargerMaxBuffer = clampInt(chargerMaxBuffer, MIN_ENERGY, MAX_ENERGY);
            chargerRatePerTick = clampInt(chargerRatePerTick, MIN_CHARGER_RATE, MAX_CHARGER_RATE);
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
            double projectionEnergyMultiplier
    ) {
        public static final double MIN_MULTIPLIER = 0.0;
        public static final double MAX_MULTIPLIER = 10.0;
        public static final int MIN_COST = 0;
        public static final int MAX_COST = 1_000;

        public static final EnergyConfig DEFAULTS = new EnergyConfig(1.0, 10, 10, 20, 4, 8, 1.0);

        public EnergyConfig {
            energyCostMultiplier = clampDouble(energyCostMultiplier, 1.0, MIN_MULTIPLIER, MAX_MULTIPLIER);
            remotePullCost = clampInt(remotePullCost, MIN_COST, MAX_COST);
            remoteInteractCost = clampInt(remoteInteractCost, MIN_COST, MAX_COST);
            projectileTrackingCost = clampInt(projectileTrackingCost, MIN_COST, MAX_COST);
            telekineticHoverCost = clampInt(telekineticHoverCost, MIN_COST, MAX_COST);
            telekineticActionCost = clampInt(telekineticActionCost, MIN_COST, MAX_COST);
            projectionEnergyMultiplier = clampDouble(projectionEnergyMultiplier, 1.0, MIN_MULTIPLIER, MAX_MULTIPLIER);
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
            return obj;
        }

        static EnergyConfig fromJson(JsonObject obj, ValidationContext ctx) {
            EnergyConfig d = DEFAULTS;
            ctx.checkUnexpectedKeys(obj, "energy", List.of(
                    "energyCostMultiplier", "remotePullCost", "remoteInteractCost",
                    "projectileTrackingCost", "telekineticHoverCost", "telekineticActionCost",
                    "projectionEnergyMultiplier"
            ));
            return new EnergyConfig(
                    ctx.readDouble(obj, "energy", "energyCostMultiplier", d.energyCostMultiplier, MIN_MULTIPLIER, MAX_MULTIPLIER),
                    ctx.readInt(obj, "energy", "remotePullCost", d.remotePullCost, MIN_COST, MAX_COST),
                    ctx.readInt(obj, "energy", "remoteInteractCost", d.remoteInteractCost, MIN_COST, MAX_COST),
                    ctx.readInt(obj, "energy", "projectileTrackingCost", d.projectileTrackingCost, MIN_COST, MAX_COST),
                    ctx.readInt(obj, "energy", "telekineticHoverCost", d.telekineticHoverCost, MIN_COST, MAX_COST),
                    ctx.readInt(obj, "energy", "telekineticActionCost", d.telekineticActionCost, MIN_COST, MAX_COST),
                    ctx.readDouble(obj, "energy", "projectionEnergyMultiplier", d.projectionEnergyMultiplier, MIN_MULTIPLIER, MAX_MULTIPLIER)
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
            naturalDecayPerSecond = clampDouble(naturalDecayPerSecond, 3.0, MIN_DECAY, MAX_DECAY);
            damageOverloadMultiplier = clampDouble(damageOverloadMultiplier, 4.0, MIN_DAMAGE_MULT, MAX_DAMAGE_MULT);
            outOfRangeDisconnectSeconds = clampDouble(outOfRangeDisconnectSeconds, 3.0, MIN_OOR_SECONDS, MAX_OOR_SECONDS);
            backlashCooldownSeconds = clampDouble(backlashCooldownSeconds, 15.0, MIN_COOLDOWN_SECONDS, MAX_COOLDOWN_SECONDS);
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
            int virtualSpaceRadius
    ) {
        public AbilitiesConfig(double pull,double t1,double t2,double t3,double interact,int bindings,double track,double cone) {
            this(pull,t1,t2,t3,interact,bindings,track,cone,96);
        }
        public static final double MIN_RANGE = 4.0;
        public static final double MAX_RANGE = 64.0;
        public static final double MIN_TRACK_RANGE = 8.0;
        public static final double MAX_TRACK_RANGE = 128.0;
        public static final int MIN_BINDINGS = 1;
        public static final int MAX_BINDINGS = 12;
        public static final double MIN_CONE_ANGLE = 5.0;
        public static final double MAX_CONE_ANGLE = 90.0;

        public static final AbilitiesConfig DEFAULTS = new AbilitiesConfig(
                20.0,
                16.0, 22.0, 28.0,
                24.0, 6,
                48.0, 45.0
        );

        public AbilitiesConfig {
            virtualSpaceRadius=clampInt(virtualSpaceRadius,96,224);
            remotePullMaxRange = clampDouble(remotePullMaxRange, 20.0, MIN_RANGE, MAX_RANGE);
            telekineticWorkT1Range = clampDouble(telekineticWorkT1Range, 16.0, MIN_RANGE, MAX_RANGE);
            telekineticWorkT2Range = clampDouble(telekineticWorkT2Range, 22.0, MIN_RANGE, MAX_RANGE);
            telekineticWorkT3Range = clampDouble(telekineticWorkT3Range, 28.0, MIN_RANGE, MAX_RANGE);
            remoteInteractMaxRange = clampDouble(remoteInteractMaxRange, 24.0, MIN_RANGE, MAX_RANGE);
            remoteInteractMaxBindings = clampInt(remoteInteractMaxBindings, MIN_BINDINGS, MAX_BINDINGS);
            projectileTrackingMaxRange = clampDouble(projectileTrackingMaxRange, 48.0, MIN_TRACK_RANGE, MAX_TRACK_RANGE);
            projectileTrackingConeHalfAngle = clampDouble(projectileTrackingConeHalfAngle, 45.0, MIN_CONE_ANGLE, MAX_CONE_ANGLE);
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
            obj.addProperty("virtualSpaceRadius",virtualSpaceRadius);
            return obj;
        }

        static AbilitiesConfig fromJson(JsonObject obj, ValidationContext ctx) {
            AbilitiesConfig d = DEFAULTS;
            ctx.checkUnexpectedKeys(obj, "abilities", List.of(
                    "remotePullMaxRange",
                    "telekineticWorkT1Range", "telekineticWorkT2Range", "telekineticWorkT3Range",
                    "remoteInteractMaxRange", "remoteInteractMaxBindings",
                    "projectileTrackingMaxRange", "projectileTrackingConeHalfAngle", "virtualSpaceRadius"
            ));
            return new AbilitiesConfig(
                    ctx.readDouble(obj, "abilities", "remotePullMaxRange", d.remotePullMaxRange, MIN_RANGE, MAX_RANGE),
                    ctx.readDouble(obj, "abilities", "telekineticWorkT1Range", d.telekineticWorkT1Range, MIN_RANGE, MAX_RANGE),
                    ctx.readDouble(obj, "abilities", "telekineticWorkT2Range", d.telekineticWorkT2Range, MIN_RANGE, MAX_RANGE),
                    ctx.readDouble(obj, "abilities", "telekineticWorkT3Range", d.telekineticWorkT3Range, MIN_RANGE, MAX_RANGE),
                    ctx.readDouble(obj, "abilities", "remoteInteractMaxRange", d.remoteInteractMaxRange, MIN_RANGE, MAX_RANGE),
                    ctx.readInt(obj, "abilities", "remoteInteractMaxBindings", d.remoteInteractMaxBindings, MIN_BINDINGS, MAX_BINDINGS),
                    ctx.readDouble(obj, "abilities", "projectileTrackingMaxRange", d.projectileTrackingMaxRange, MIN_TRACK_RANGE, MAX_TRACK_RANGE),
                    ctx.readDouble(obj, "abilities", "projectileTrackingConeHalfAngle", d.projectileTrackingConeHalfAngle, MIN_CONE_ANGLE, MAX_CONE_ANGLE),
                    ctx.readInt(obj,"abilities","virtualSpaceRadius",96,96,224)
            );
        }
    }

    public record ClientConfig(
            boolean enableArHud,
            double hudOpacity,
            boolean showCrosshairActionCards
    ) {
        public static final double MIN_OPACITY = 0.2;
        public static final double MAX_OPACITY = 1.0;

        public static final ClientConfig DEFAULTS = new ClientConfig(true, 1.0, true);

        public ClientConfig {
            hudOpacity = clampDouble(hudOpacity, 1.0, MIN_OPACITY, MAX_OPACITY);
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
            return obj;
        }

        static ClientConfig fromJson(JsonObject obj, ValidationContext ctx) {
            ClientConfig d = DEFAULTS;
            ctx.checkUnexpectedKeys(obj, "client", List.of(
                    "enableArHud", "hudOpacity", "showCrosshairActionCards"
            ));
            return new ClientConfig(
                    ctx.readBoolean(obj, "client", "enableArHud", d.enableArHud),
                    ctx.readDouble(obj, "client", "hudOpacity", d.hudOpacity, MIN_OPACITY, MAX_OPACITY),
                    ctx.readBoolean(obj, "client", "showCrosshairActionCards", d.showCrosshairActionCards)
            );
        }
    }

    public record AiBuilderConfig(
            boolean enabled,
            String apiBaseUrl,
            String apiKey,
            String model,
            int timeoutSeconds,
            int maxBuildSize,
            int maxPrimitivesPerRequest,
            int maxBlocksPerBuild,
            int blocksPerTick,
            int cooldownSeconds,
            int energyCost,
            int blocksPerEnergy,
            int globalBlocksPerTick,
            int maxConcurrentRequests,
            int dailyCallLimit,
            boolean allowVision,
            String allowedModBlocks,
            int maxProjectSize
    ) {
        public AiBuilderConfig(boolean enabled, String url, String key, String model,
                               int timeout, int size, int primitives, int blocks, int speed, int cooldown, int cost) {
            this(enabled,url,key,model,timeout,size,primitives,blocks,speed,cooldown,cost,200,128,4,0,false,"",0);
        }

        public int costForChanges(int changes) {
            return energyCost==0 || blocksPerEnergy==0 ? energyCost :
                    energyCost + (Math.max(0,changes)+blocksPerEnergy-1)/blocksPerEnergy;
        }

        public static final String DEFAULT_BASE_URL = "https://api.openai.com/v1";
        public static final String DEFAULT_MODEL = "gpt-4o-mini";

        public static final int MIN_TIMEOUT_SECONDS = 10;
        public static final int MAX_TIMEOUT_SECONDS = 120;
        public static final int MIN_BUILD_SIZE = 4;
        public static final int MAX_BUILD_SIZE = 48;
        public static final int MIN_PRIMITIVES = 1;
        public static final int MAX_PRIMITIVES = 256;
        public static final int MIN_BLOCKS_PER_BUILD = 64;
        public static final int MAX_BLOCKS_PER_BUILD = 65_536;
        public static final int MIN_BLOCKS_PER_TICK = 1;
        public static final int MAX_BLOCKS_PER_TICK = 512;
        public static final int MIN_COOLDOWN_SECONDS = 0;
        public static final int MAX_COOLDOWN_SECONDS = 300;
        public static final int MIN_ENERGY_COST = 0;
        public static final int MAX_ENERGY_COST = 1_000;

        public static final AiBuilderConfig DEFAULTS = new AiBuilderConfig(
                true,
                DEFAULT_BASE_URL,
                "",
                DEFAULT_MODEL,
                45,
                24,
                80,
                12_000,
                32,
                10,
                80
        );

        public AiBuilderConfig {
            apiBaseUrl = (apiBaseUrl == null || apiBaseUrl.isBlank()) ? DEFAULT_BASE_URL : apiBaseUrl.trim();
            apiKey = apiKey == null ? "" : apiKey.trim();
            model = (model == null || model.isBlank()) ? DEFAULT_MODEL : model.trim();
            timeoutSeconds = clampInt(timeoutSeconds, MIN_TIMEOUT_SECONDS, MAX_TIMEOUT_SECONDS);
            maxBuildSize = clampInt(maxBuildSize, MIN_BUILD_SIZE, MAX_BUILD_SIZE);
            maxPrimitivesPerRequest = clampInt(maxPrimitivesPerRequest, MIN_PRIMITIVES, MAX_PRIMITIVES);
            maxBlocksPerBuild = clampInt(maxBlocksPerBuild, MIN_BLOCKS_PER_BUILD, MAX_BLOCKS_PER_BUILD);
            blocksPerTick = clampInt(blocksPerTick, MIN_BLOCKS_PER_TICK, MAX_BLOCKS_PER_TICK);
            cooldownSeconds = clampInt(cooldownSeconds, MIN_COOLDOWN_SECONDS, MAX_COOLDOWN_SECONDS);
            energyCost = clampInt(energyCost, MIN_ENERGY_COST, MAX_ENERGY_COST);
            blocksPerEnergy = clampInt(blocksPerEnergy,0,65536);
            globalBlocksPerTick = clampInt(globalBlocksPerTick,1,4096);
            maxConcurrentRequests = clampInt(maxConcurrentRequests,1,128);
            dailyCallLimit = clampInt(dailyCallLimit,0,100000);
            maxProjectSize=clampInt(maxProjectSize,0,128);
            allowedModBlocks = allowedModBlocks==null ? "" : allowedModBlocks.trim();
        }

        public AiBuilderConfig sanitized() {
            return this;
        }

        public String resolvedCompletionsUrl() {
            String trimmed = apiBaseUrl.trim();
            while (trimmed.endsWith("/")) {
                trimmed = trimmed.substring(0, trimmed.length() - 1);
            }
            if (trimmed.endsWith("/chat/completions")) {
                return trimmed;
            }
            return trimmed + "/chat/completions";
        }

        public String resolvedModelsUrl() {
            String trimmed = apiBaseUrl.trim();
            while (trimmed.endsWith("/")) {
                trimmed = trimmed.substring(0, trimmed.length() - 1);
            }
            if (trimmed.endsWith("/chat/completions")) {
                trimmed = trimmed.substring(0, trimmed.length() - "/chat/completions".length());
                while (trimmed.endsWith("/")) {
                    trimmed = trimmed.substring(0, trimmed.length() - 1);
                }
            }
            if (trimmed.endsWith("/models")) {
                return trimmed;
            }
            return trimmed + "/models";
        }

        public boolean isLocalEndpoint() {
            try {
                java.net.URI uri = java.net.URI.create(resolvedCompletionsUrl());
                String host = uri.getHost();
                if (host == null) {
                    return false;
                }
                String lower = host.toLowerCase(java.util.Locale.ROOT);
                return lower.equals("localhost")
                        || lower.equals("127.0.0.1")
                        || lower.equals("::1")
                        || lower.equals("[::1]");
            } catch (Exception ignored) {
                return false;
            }
        }

        public boolean hasUsableAuth() {
            return isLocalEndpoint() || !apiKey.isBlank();
        }

        JsonObject toJson() {
            JsonObject obj = new JsonObject();
            obj.addProperty("enabled", enabled);
            obj.addProperty("apiBaseUrl", apiBaseUrl);
            obj.addProperty("apiKey", apiKey);
            obj.addProperty("model", model);
            obj.addProperty("timeoutSeconds", timeoutSeconds);
            obj.addProperty("maxBuildSize", maxBuildSize);
            obj.addProperty("maxPrimitivesPerRequest", maxPrimitivesPerRequest);
            obj.addProperty("maxBlocksPerBuild", maxBlocksPerBuild);
            obj.addProperty("blocksPerTick", blocksPerTick);
            obj.addProperty("cooldownSeconds", cooldownSeconds);
            obj.addProperty("energyCost", energyCost);
            obj.addProperty("blocksPerEnergy",blocksPerEnergy);
            obj.addProperty("globalBlocksPerTick",globalBlocksPerTick);
            obj.addProperty("maxConcurrentRequests",maxConcurrentRequests);
            obj.addProperty("dailyCallLimit",dailyCallLimit);
            obj.addProperty("allowVision",allowVision);
            obj.addProperty("allowedModBlocks",allowedModBlocks);
            obj.addProperty("maxProjectSize",maxProjectSize);
            return obj;
        }

        static AiBuilderConfig fromJson(JsonObject obj, ValidationContext ctx) {
            AiBuilderConfig d = DEFAULTS;
            ctx.checkUnexpectedKeys(obj, "aiBuilder", List.of(
                    "enabled", "apiBaseUrl", "apiKey", "model",
                    "timeoutSeconds", "maxBuildSize", "maxPrimitivesPerRequest",
                    "maxBlocksPerBuild", "blocksPerTick", "cooldownSeconds", "energyCost",
                    "blocksPerEnergy", "globalBlocksPerTick", "maxConcurrentRequests", "dailyCallLimit", "allowVision", "allowedModBlocks", "maxProjectSize"
            ));
            return new AiBuilderConfig(
                    ctx.readBoolean(obj, "aiBuilder", "enabled", d.enabled),
                    ctx.readString(obj, "aiBuilder", "apiBaseUrl", d.apiBaseUrl),
                    ctx.readString(obj, "aiBuilder", "apiKey", d.apiKey),
                    ctx.readString(obj, "aiBuilder", "model", d.model),
                    ctx.readInt(obj, "aiBuilder", "timeoutSeconds", d.timeoutSeconds, MIN_TIMEOUT_SECONDS, MAX_TIMEOUT_SECONDS),
                    ctx.readInt(obj, "aiBuilder", "maxBuildSize", d.maxBuildSize, MIN_BUILD_SIZE, MAX_BUILD_SIZE),
                    ctx.readInt(obj, "aiBuilder", "maxPrimitivesPerRequest", d.maxPrimitivesPerRequest, MIN_PRIMITIVES, MAX_PRIMITIVES),
                    ctx.readInt(obj, "aiBuilder", "maxBlocksPerBuild", d.maxBlocksPerBuild, MIN_BLOCKS_PER_BUILD, MAX_BLOCKS_PER_BUILD),
                    ctx.readInt(obj, "aiBuilder", "blocksPerTick", d.blocksPerTick, MIN_BLOCKS_PER_TICK, MAX_BLOCKS_PER_TICK),
                    ctx.readInt(obj, "aiBuilder", "cooldownSeconds", d.cooldownSeconds, MIN_COOLDOWN_SECONDS, MAX_COOLDOWN_SECONDS),
                    ctx.readInt(obj, "aiBuilder", "energyCost", d.energyCost, MIN_ENERGY_COST, MAX_ENERGY_COST),
                    ctx.readInt(obj,"aiBuilder","blocksPerEnergy",d.blocksPerEnergy,0,65536),
                    ctx.readInt(obj,"aiBuilder","globalBlocksPerTick",d.globalBlocksPerTick,1,4096),
                    ctx.readInt(obj,"aiBuilder","maxConcurrentRequests",d.maxConcurrentRequests,1,128),
                    ctx.readInt(obj,"aiBuilder","dailyCallLimit",d.dailyCallLimit,0,100000),
                    ctx.readBoolean(obj,"aiBuilder","allowVision",d.allowVision),
                    ctx.readString(obj,"aiBuilder","allowedModBlocks",d.allowedModBlocks),
                    ctx.readInt(obj,"aiBuilder","maxProjectSize",d.maxProjectSize,0,128)
            );
        }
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
            for (String key : obj.keySet()) {
                if (!allowedKeys.contains(key)) {
                    warnings.add("Removing unrecognized key '" + sectionName + "." + key + "'.");
                    modified = true;
                }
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
    }
}
