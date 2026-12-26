package com.neurolink.config;

import com.neurolink.logic.NeuralEnergyRules;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;

import static org.junit.jupiter.api.Assertions.*;

class NeuroLinkConfigTest {
    @AfterEach
    void resetConfigManager() {
        NeuroLinkConfigManager.setActiveForTesting(null);
    }

    @Test
    void defaultConfigMatchesOriginalModBalances() {
        NeuroLinkConfig def = NeuroLinkConfig.DEFAULTS;
        assertEquals(1000, def.interfaces().t1MaxEnergy());
        assertEquals(2500, def.interfaces().t2MaxEnergy());
        assertEquals(6000, def.interfaces().t3MaxEnergy());
        assertEquals(24, def.interfaces().t1SignalRadius());
        assertEquals(48, def.interfaces().t2SignalRadius());
        assertEquals(80, def.interfaces().t3SignalRadius());
        assertEquals(2000, def.interfaces().chargerMaxBuffer());
        assertEquals(1, def.interfaces().chargerRatePerTick());

        assertEquals(1.0, def.energy().energyCostMultiplier(), 1e-6);
        assertEquals(10, def.energy().remotePullCost());
        assertEquals(10, def.energy().remoteInteractCost());
        assertEquals(20, def.energy().projectileTrackingCost());
        assertEquals(4, def.energy().telekineticHoverCost());
        assertEquals(8, def.energy().telekineticActionCost());
        assertEquals(1.0, def.energy().projectionEnergyMultiplier(), 1e-6);
        assertEquals(25, def.energy().stealthStartCost());
        assertEquals(12, def.energy().stealthCostPerSecond());
        assertEquals(3, def.energy().dangerScanCost());
        assertEquals(100, def.energy().chargerFuels().get("minecraft:redstone"));
        assertEquals(150, def.energy().chargerFuels().get("minecraft:amethyst_shard"));
        assertEquals(900, def.energy().chargerFuels().get("minecraft:redstone_block"));
        assertEquals(3, def.energy().chargerFuels().size());

        assertEquals(3.0, def.overload().naturalDecayPerSecond(), 1e-6);
        assertEquals(4.0, def.overload().damageOverloadMultiplier(), 1e-6);
        assertEquals(3.0, def.overload().outOfRangeDisconnectSeconds(), 1e-6);
        assertEquals(15.0, def.overload().backlashCooldownSeconds(), 1e-6);
        assertEquals(60, def.overload().outOfRangeMaxTicks());
        assertEquals(300, def.overload().backlashCooldownTicks());

        assertEquals(20.0, def.abilities().remotePullMaxRange(), 1e-6);
        assertEquals(16.0, def.abilities().telekineticWorkT1Range(), 1e-6);
        assertEquals(22.0, def.abilities().telekineticWorkT2Range(), 1e-6);
        assertEquals(28.0, def.abilities().telekineticWorkT3Range(), 1e-6);
        assertEquals(24.0, def.abilities().remoteInteractMaxRange(), 1e-6);
        assertEquals(6, def.abilities().remoteInteractMaxBindings());
        assertEquals(48.0, def.abilities().projectileTrackingMaxRange(), 1e-6);
        assertEquals(64.0, def.abilities().projectileFlightMaxRange(), 1e-6);
        assertEquals(45.0, def.abilities().projectileTrackingConeHalfAngle(), 1e-6);
        assertEquals(64.0, def.abilities().stealthMaxRange(), 1e-6);
        assertEquals(200, def.abilities().stealthCooldownTicks());
        assertEquals(24.0, def.abilities().dangerScanRadius(), 1e-6);
        assertEquals(200, def.abilities().dangerScanCooldownTicks());

        assertTrue(def.client().enableArHud());
        assertEquals(1.0, def.client().hudOpacity(), 1e-6);
        assertTrue(def.client().showCrosshairActionCards());
        assertTrue(def.client().showInventoryTerminalTabs());
        assertEquals(0, def.client().inventoryTerminalTabOffsetX());
        assertEquals(0, def.client().inventoryTerminalTabOffsetY());
    }

    @Test
    void partialJsonCompletesMissingFieldsWithDefaults() {
        String partial = """
                {
                  "energy": {
                    "energyCostMultiplier": 0.5
                  },
                  "client": {
                    "hudOpacity": 0.6
                  }
                }
                """;
        NeuroLinkConfig.ParseResult parsed = NeuroLinkConfig.parseJson(partial);
        assertTrue(parsed.modified());
        assertEquals(0.5, parsed.config().energy().energyCostMultiplier(), 1e-6);
        assertEquals(10, parsed.config().energy().remotePullCost());
        assertEquals(25, parsed.config().energy().stealthStartCost());
        assertEquals(12, parsed.config().energy().stealthCostPerSecond());
        assertEquals(3, parsed.config().energy().dangerScanCost());
        assertEquals(64.0, parsed.config().abilities().stealthMaxRange(), 1e-6);
        assertEquals(200, parsed.config().abilities().stealthCooldownTicks());
        assertEquals(24.0, parsed.config().abilities().dangerScanRadius(), 1e-6);
        assertEquals(200, parsed.config().abilities().dangerScanCooldownTicks());
        assertEquals(NeuroLinkConfig.EnergyConfig.DEFAULT_CHARGER_FUELS, parsed.config().energy().chargerFuels());
        assertEquals(1000, parsed.config().interfaces().t1MaxEnergy());
        assertEquals(0.6, parsed.config().client().hudOpacity(), 1e-6);
        assertTrue(parsed.config().client().enableArHud());
        assertTrue(parsed.config().client().showInventoryTerminalTabs());
        assertEquals(0, parsed.config().client().inventoryTerminalTabOffsetX());
        assertEquals(0, parsed.config().client().inventoryTerminalTabOffsetY());
    }

    @Test
    void invalidAndOutOfBoundsValuesClampSafelyAndPreserveValidSiblings() {
        String dirty = """
                {
                  "interfaces": {
                    "t1MaxEnergy": -500,
                    "t2MaxEnergy": 4200,
                    "chargerMaxBuffer": 9999999
                  },
                  "energy": {
                    "energyCostMultiplier": 99.0,
                    "remotePullCost": "bad_value",
                    "stealthStartCost": 9999,
                    "stealthCostPerSecond": -10,
                    "dangerScanCost": 99
                  },
                  "overload": {
                    "naturalDecayPerSecond": 0.0,
                    "damageOverloadMultiplier": -5.0
                  },
                  "abilities": {
                    "remoteInteractMaxBindings": 99,
                    "projectileTrackingMaxRange": 100.0,
                    "stealthMaxRange": 999.0,
                    "stealthCooldownTicks": 5000,
                    "dangerScanRadius": 100.0,
                    "dangerScanCooldownTicks": 5
                  },
                  "client": {
                    "enableArHud": "not_a_boolean",
                    "hudOpacity": 0.01,
                    "showInventoryTerminalTabs": false,
                    "inventoryTerminalTabOffsetX": 500,
                    "inventoryTerminalTabOffsetY": -999
                  },
                  "extraUnknownKey": 123
                }
                """;
        NeuroLinkConfig.ParseResult parsed = NeuroLinkConfig.parseJson(dirty);
        assertTrue(parsed.modified());
        assertFalse(parsed.warnings().isEmpty());

        NeuroLinkConfig cfg = parsed.config();
        assertEquals(NeuroLinkConfig.InterfacesConfig.MIN_ENERGY, cfg.interfaces().t1MaxEnergy());
        assertEquals(4200, cfg.interfaces().t2MaxEnergy());
        assertEquals(NeuroLinkConfig.InterfacesConfig.MAX_ENERGY, cfg.interfaces().chargerMaxBuffer());

        assertEquals(NeuroLinkConfig.EnergyConfig.MAX_MULTIPLIER, cfg.energy().energyCostMultiplier(), 1e-6);
        assertEquals(10, cfg.energy().remotePullCost());
        assertEquals(NeuroLinkConfig.EnergyConfig.MAX_STEALTH_START_COST, cfg.energy().stealthStartCost());
        assertEquals(NeuroLinkConfig.EnergyConfig.MIN_STEALTH_PER_SEC_COST, cfg.energy().stealthCostPerSecond());
        assertEquals(NeuroLinkConfig.EnergyConfig.MAX_DANGER_SCAN_COST, cfg.energy().dangerScanCost());

        assertEquals(NeuroLinkConfig.OverloadConfig.MIN_DECAY, cfg.overload().naturalDecayPerSecond(), 1e-6);
        assertEquals(NeuroLinkConfig.OverloadConfig.MIN_DAMAGE_MULT, cfg.overload().damageOverloadMultiplier(), 1e-6);

        assertEquals(NeuroLinkConfig.AbilitiesConfig.MAX_BINDINGS, cfg.abilities().remoteInteractMaxBindings());
        assertEquals(100.0, cfg.abilities().projectileTrackingMaxRange(), 1e-6);
        assertEquals(116.0, cfg.abilities().projectileFlightMaxRange(), 1e-6);
        assertEquals(NeuroLinkConfig.AbilitiesConfig.MAX_STEALTH_RANGE, cfg.abilities().stealthMaxRange(), 1e-6);
        assertEquals(NeuroLinkConfig.AbilitiesConfig.MAX_STEALTH_COOLDOWN_TICKS, cfg.abilities().stealthCooldownTicks());
        assertEquals(NeuroLinkConfig.AbilitiesConfig.MAX_DANGER_SCAN_RADIUS, cfg.abilities().dangerScanRadius(), 1e-6);
        assertEquals(NeuroLinkConfig.AbilitiesConfig.MIN_DANGER_SCAN_COOLDOWN_TICKS, cfg.abilities().dangerScanCooldownTicks());

        assertTrue(cfg.client().enableArHud());
        assertEquals(NeuroLinkConfig.ClientConfig.MIN_OPACITY, cfg.client().hudOpacity(), 1e-6);
        assertFalse(cfg.client().showInventoryTerminalTabs());
        assertEquals(NeuroLinkConfig.ClientConfig.MAX_TAB_OFFSET_X, cfg.client().inventoryTerminalTabOffsetX());
        assertEquals(NeuroLinkConfig.ClientConfig.MIN_TAB_OFFSET_Y, cfg.client().inventoryTerminalTabOffsetY());

        // Clean serialized output parses back cleanly with modified == false
        NeuroLinkConfig.ParseResult roundTrip = NeuroLinkConfig.parseJson(cfg.toJson());
        assertFalse(roundTrip.modified());
        assertEquals(cfg, roundTrip.config());
    }

    @Test
    void diskLoadOrCreateWritesDefaultsAndRepairsDirtyConfig(@TempDir Path tempDir) throws Exception {
        Path cfgPath = tempDir.resolve("neurolink.json");
        assertFalse(Files.exists(cfgPath));

        NeuroLinkConfig created = NeuroLinkConfigManager.loadOrCreate(cfgPath);
        assertTrue(Files.exists(cfgPath));
        assertEquals(NeuroLinkConfig.DEFAULTS, created);

        Files.writeString(cfgPath, "{\"abilities\":{\"remoteInteractMaxBindings\":0}}", StandardCharsets.UTF_8);
        NeuroLinkConfig repaired = NeuroLinkConfigManager.loadOrCreate(cfgPath);
        assertEquals(1, repaired.abilities().remoteInteractMaxBindings());

        String rewritten = Files.readString(cfgPath, StandardCharsets.UTF_8);
        NeuroLinkConfig.ParseResult verifiedClean = NeuroLinkConfig.parseJson(rewritten);
        assertFalse(verifiedClean.modified());
        assertEquals(repaired, verifiedClean.config());
    }

    @Test
    void serverSyncSnapshotRoundTripsAndRestoresLocalConfigOnDisconnect() {
        NeuroLinkConfig localCustom = new NeuroLinkConfig(
                new NeuroLinkConfig.InterfacesConfig(1200, 3000, 7000, 30, 55, 90, 2500, 2),
                new NeuroLinkConfig.EnergyConfig(1.0, 10, 10, 20, 4, 8, 1.0),
                new NeuroLinkConfig.OverloadConfig(3.0, 4.0, 3.0, 15.0),
                NeuroLinkConfig.AbilitiesConfig.DEFAULTS,
                new NeuroLinkConfig.ClientConfig(false, 0.55, false)
        );
        NeuroLinkConfigManager.setActiveForTesting(localCustom);
        assertEquals(1200, NeuralEnergyRules.getMaxEnergyForTier(1));
        assertFalse(NeuroLinkConfigManager.getActive().client().enableArHud());

        Map<String, Integer> customFuels = new LinkedHashMap<>();
        customFuels.put("minecraft:redstone", 120);
        customFuels.put("custom:energy_cell", 750);
        NeuroLinkConfig serverSource = new NeuroLinkConfig(
                new NeuroLinkConfig.InterfacesConfig(2000, 5000, 9000, 32, 64, 128, 4000, 3),
                new NeuroLinkConfig.EnergyConfig(2.0, 15, 12, 30, 6, 10, 1.5, 40, 18, 7, customFuels),
                new NeuroLinkConfig.OverloadConfig(5.0, 2.5, 5.0, 20.0),
                new NeuroLinkConfig.AbilitiesConfig(32.0, 20.0, 28.0, 36.0, 32.0, 10, 72.0, 60.0, 48.0, 240, 32.0, 140),
                new NeuroLinkConfig.ClientConfig(true, 1.0, true)
        );
        NeuroLinkConfig.ServerSyncSnapshot expectedSync = serverSource.toServerSyncSnapshot();

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            expectedSync.writeToBuf(buf);
            NeuroLinkConfig.ServerSyncSnapshot decoded = NeuroLinkConfig.ServerSyncSnapshot.readFromBuf(buf);
            assertEquals(expectedSync, decoded);
            assertEquals(0, buf.readableBytes());

            NeuroLinkConfigManager.applyServerSync(decoded);
            assertEquals(2000, NeuralEnergyRules.getMaxEnergyForTier(1));
            assertEquals(64, NeuralEnergyRules.getSignalRadiusForTier(2));
            assertEquals(10, NeuroLinkConfigManager.getActive().abilities().remoteInteractMaxBindings());
            assertEquals(40, NeuroLinkConfigManager.getActive().energy().stealthStartCost());
            assertEquals(18, NeuroLinkConfigManager.getActive().energy().stealthCostPerSecond());
            assertEquals(7, NeuroLinkConfigManager.getActive().energy().dangerScanCost());
            assertEquals(48.0, NeuroLinkConfigManager.getActive().abilities().stealthMaxRange(), 1e-6);
            assertEquals(240, NeuroLinkConfigManager.getActive().abilities().stealthCooldownTicks());
            assertEquals(32.0, NeuroLinkConfigManager.getActive().abilities().dangerScanRadius(), 1e-6);
            assertEquals(140, NeuroLinkConfigManager.getActive().abilities().dangerScanCooldownTicks());
            assertEquals(customFuels, NeuroLinkConfigManager.getActive().energy().chargerFuels());
            assertEquals(List.copyOf(customFuels.keySet()), List.copyOf(decoded.energy().chargerFuels().keySet()));
            // Client section must remain driven by local preferences while server sync is active
            assertFalse(NeuroLinkConfigManager.getActive().client().enableArHud());
            assertEquals(0.55, NeuroLinkConfigManager.getActive().client().hudOpacity(), 1e-6);

            // Disconnecting restores local gameplay config immediately
            NeuroLinkConfigManager.clearServerSync();
            assertEquals(1200, NeuralEnergyRules.getMaxEnergyForTier(1));
            assertEquals(6, NeuroLinkConfigManager.getActive().abilities().remoteInteractMaxBindings());
            assertEquals(NeuroLinkConfig.EnergyConfig.DEFAULT_CHARGER_FUELS, NeuroLinkConfigManager.getActive().energy().chargerFuels());
        } finally {
            buf.release();
        }
    }

    @Test
    void legacyStealthMaxDurationKeyIsSilentlyStripped() {
        String legacy = NeuroLinkConfig.DEFAULTS.toJson();
        legacy = legacy.replace("\"stealthCooldownTicks\": 200", "\"stealthMaxDurationTicks\": 600,\n    \"stealthCooldownTicks\": 200");
        NeuroLinkConfig.ParseResult parsed = NeuroLinkConfig.parseJson(legacy);
        assertTrue(parsed.modified());
        assertTrue(parsed.warnings().isEmpty(), () -> "Expected no warnings, got: " + parsed.warnings());
        assertFalse(parsed.config().toJson().contains("stealthMaxDurationTicks"));
    }

    @Test
    void energyCostMultipliersStackAndEnforceMinimumFloorWhenNonZero() {
        assertEquals(0, NeuralEnergyRules.scaleEnergyCost(10, 0.0));
        assertEquals(0, NeuralEnergyRules.scaleEnergyCost(0, 2.5));
        assertEquals(1, NeuralEnergyRules.scaleEnergyCost(4, 0.05));
        assertEquals(20, NeuralEnergyRules.scaleEnergyCost(10, 2.0));

        assertEquals(0, NeuralEnergyRules.scaleProjectionEnergyCost(25, 0.0, 2.0));
        assertEquals(0, NeuralEnergyRules.scaleProjectionEnergyCost(25, 2.0, 0.0));
        assertEquals(1, NeuralEnergyRules.scaleProjectionEnergyCost(2, 0.1, 0.1));
        assertEquals(30, NeuralEnergyRules.scaleProjectionEnergyCost(15, 2.0, 1.0));
        assertEquals(45, NeuralEnergyRules.scaleProjectionEnergyCost(15, 1.5, 2.0));
    }

    @Test
    void removedLegacySectionsAreStrippedWithWarningsOnLoad() {
        String legacy = """
                {
                  "abilities": {
                    "remotePullMaxRange": 20.0,
                    "virtualSpaceRadius": 160
                  },
                  "aiBuilder": {
                    "enabled": true,
                    "apiKey": "sk-legacy"
                  }
                }
                """;
        NeuroLinkConfig.ParseResult parsed = NeuroLinkConfig.parseJson(legacy);
        assertTrue(parsed.modified());
        assertTrue(parsed.warnings().stream().anyMatch(w -> w.contains("abilities.virtualSpaceRadius")));
        assertTrue(parsed.warnings().stream().anyMatch(w -> w.contains("root.aiBuilder")));
        assertFalse(parsed.config().toJson().contains("aiBuilder"));
        assertFalse(parsed.config().toJson().contains("virtualSpaceRadius"));
    }

    @Test
    void chargerFuelsParseValidateClampAndPreserveOrder() {
        String raw = """
                {
                  "energy": {
                    "chargerFuels": {
                      "minecraft:coal": 0,
                      "thermal:redstone_servo": 500,
                      "mod_a:sub/item-1.2": 200000,
                      "BadUpper:coal": 50,
                      "no_namespace": 50,
                      "minecraft:diamond": "lots"
                    }
                  }
                }
                """;
        NeuroLinkConfig.ParseResult parsed = NeuroLinkConfig.parseJson(raw);
        assertTrue(parsed.modified());
        assertTrue(parsed.warnings().stream().anyMatch(w -> w.contains("BadUpper:coal")));
        assertTrue(parsed.warnings().stream().anyMatch(w -> w.contains("no_namespace")));
        assertTrue(parsed.warnings().stream().anyMatch(w -> w.contains("minecraft:diamond")));

        Map<String, Integer> fuels = parsed.config().energy().chargerFuels();
        assertEquals(List.of("minecraft:coal", "thermal:redstone_servo", "mod_a:sub/item-1.2"), List.copyOf(fuels.keySet()));
        assertEquals(NeuroLinkConfig.EnergyConfig.MIN_FUEL_VALUE, fuels.get("minecraft:coal"));
        assertEquals(500, fuels.get("thermal:redstone_servo"));
        assertEquals(NeuroLinkConfig.EnergyConfig.MAX_FUEL_VALUE, fuels.get("mod_a:sub/item-1.2"));

        assertThrows(UnsupportedOperationException.class, () -> fuels.put("minecraft:stick", 10));

        NeuroLinkConfig.ParseResult clean = NeuroLinkConfig.parseJson(parsed.config().toJson());
        assertFalse(clean.modified());
        assertEquals(fuels, clean.config().energy().chargerFuels());

        // Explicit empty object remains empty rather than silently restoring defaults
        NeuroLinkConfig emptyFuels = new NeuroLinkConfig(
                NeuroLinkConfig.InterfacesConfig.DEFAULTS,
                new NeuroLinkConfig.EnergyConfig(1.0, 10, 10, 20, 4, 8, 1.0, Map.of()),
                NeuroLinkConfig.OverloadConfig.DEFAULTS,
                NeuroLinkConfig.AbilitiesConfig.DEFAULTS,
                NeuroLinkConfig.ClientConfig.DEFAULTS
        );
        NeuroLinkConfig.ParseResult parsedEmpty = NeuroLinkConfig.parseJson(emptyFuels.toJson());
        assertFalse(parsedEmpty.modified());
        assertTrue(parsedEmpty.config().energy().chargerFuels().isEmpty());
    }
}
