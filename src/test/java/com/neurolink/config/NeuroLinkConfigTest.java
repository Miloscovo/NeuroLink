package com.neurolink.config;

import com.neurolink.logic.NeuralEnergyRules;
import io.netty.buffer.Unpooled;
import net.minecraft.network.PacketByteBuf;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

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

        assertTrue(def.client().enableArHud());
        assertEquals(1.0, def.client().hudOpacity(), 1e-6);
        assertTrue(def.client().showCrosshairActionCards());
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
        assertEquals(1000, parsed.config().interfaces().t1MaxEnergy());
        assertEquals(0.6, parsed.config().client().hudOpacity(), 1e-6);
        assertTrue(parsed.config().client().enableArHud());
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
                    "remotePullCost": "bad_value"
                  },
                  "overload": {
                    "naturalDecayPerSecond": 0.0,
                    "damageOverloadMultiplier": -5.0
                  },
                  "abilities": {
                    "remoteInteractMaxBindings": 99,
                    "projectileTrackingMaxRange": 100.0
                  },
                  "client": {
                    "enableArHud": "not_a_boolean",
                    "hudOpacity": 0.01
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

        assertEquals(NeuroLinkConfig.OverloadConfig.MIN_DECAY, cfg.overload().naturalDecayPerSecond(), 1e-6);
        assertEquals(NeuroLinkConfig.OverloadConfig.MIN_DAMAGE_MULT, cfg.overload().damageOverloadMultiplier(), 1e-6);

        assertEquals(NeuroLinkConfig.AbilitiesConfig.MAX_BINDINGS, cfg.abilities().remoteInteractMaxBindings());
        assertEquals(100.0, cfg.abilities().projectileTrackingMaxRange(), 1e-6);
        assertEquals(116.0, cfg.abilities().projectileFlightMaxRange(), 1e-6);

        assertTrue(cfg.client().enableArHud());
        assertEquals(NeuroLinkConfig.ClientConfig.MIN_OPACITY, cfg.client().hudOpacity(), 1e-6);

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

        NeuroLinkConfig serverSource = new NeuroLinkConfig(
                new NeuroLinkConfig.InterfacesConfig(2000, 5000, 9000, 32, 64, 128, 4000, 3),
                new NeuroLinkConfig.EnergyConfig(2.0, 15, 12, 30, 6, 10, 1.5),
                new NeuroLinkConfig.OverloadConfig(5.0, 2.5, 5.0, 20.0),
                new NeuroLinkConfig.AbilitiesConfig(32.0, 20.0, 28.0, 36.0, 32.0, 10, 72.0, 60.0),
                new NeuroLinkConfig.ClientConfig(true, 1.0, true)
        );
        NeuroLinkConfig.ServerSyncSnapshot expectedSync = serverSource.toServerSyncSnapshot();

        PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());
        try {
            expectedSync.writeToBuf(buf);
            NeuroLinkConfig.ServerSyncSnapshot decoded = NeuroLinkConfig.ServerSyncSnapshot.readFromBuf(buf);
            assertEquals(expectedSync, decoded);
            assertEquals(0, buf.readableBytes());

            NeuroLinkConfigManager.applyServerSync(decoded);
            assertEquals(2000, NeuralEnergyRules.getMaxEnergyForTier(1));
            assertEquals(64, NeuralEnergyRules.getSignalRadiusForTier(2));
            assertEquals(10, NeuroLinkConfigManager.getActive().abilities().remoteInteractMaxBindings());
            // Client section must remain driven by local preferences while server sync is active
            assertFalse(NeuroLinkConfigManager.getActive().client().enableArHud());
            assertEquals(0.55, NeuroLinkConfigManager.getActive().client().hudOpacity(), 1e-6);

            // Disconnecting restores local gameplay config immediately
            NeuroLinkConfigManager.clearServerSync();
            assertEquals(1200, NeuralEnergyRules.getMaxEnergyForTier(1));
            assertEquals(6, NeuroLinkConfigManager.getActive().abilities().remoteInteractMaxBindings());
        } finally {
            buf.release();
        }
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
    void aiBuilderConfigDefaultsClampUrlResolutionAndNeverSyncsOverWire() {
        NeuroLinkConfig.AiBuilderConfig def = NeuroLinkConfig.DEFAULTS.aiBuilder();
        assertTrue(def.enabled());
        assertEquals("https://api.openai.com/v1", def.apiBaseUrl());
        assertEquals("https://api.openai.com/v1/chat/completions", def.resolvedCompletionsUrl());
        assertEquals("", def.apiKey());
        assertEquals("gpt-4o-mini", def.model());
        assertEquals(45, def.timeoutSeconds());
        assertEquals(24, def.maxBuildSize());
        assertEquals(80, def.maxPrimitivesPerRequest());
        assertEquals(12000, def.maxBlocksPerBuild());
        assertEquals(32, def.blocksPerTick());
        assertEquals(10, def.cooldownSeconds());
        assertEquals(80, def.energyCost());
        assertFalse(def.hasUsableAuth());

        String dirty = """
                {
                  "aiBuilder": {
                    "enabled": true,
                    "apiBaseUrl": "http://localhost:11434/v1/",
                    "apiKey": "",
                    "model": "qwen2.5-coder:14b",
                    "timeoutSeconds": 999,
                    "maxBuildSize": 2,
                    "maxPrimitivesPerRequest": 500,
                    "maxBlocksPerBuild": 10,
                    "blocksPerTick": 9999,
                    "cooldownSeconds": -5,
                    "energyCost": 5000
                  }
                }
                """;
        NeuroLinkConfig.ParseResult parsed = NeuroLinkConfig.parseJson(dirty);
        assertTrue(parsed.modified());
        NeuroLinkConfig.AiBuilderConfig ai = parsed.config().aiBuilder();
        assertEquals("http://localhost:11434/v1/chat/completions", ai.resolvedCompletionsUrl());
        assertTrue(ai.isLocalEndpoint());
        assertTrue(ai.hasUsableAuth());
        assertEquals(120, ai.timeoutSeconds());
        assertEquals(4, ai.maxBuildSize());
        assertEquals(256, ai.maxPrimitivesPerRequest());
        assertEquals(64, ai.maxBlocksPerBuild());
        assertEquals(512, ai.blocksPerTick());
        assertEquals(0, ai.cooldownSeconds());
        assertEquals(1000, ai.energyCost());

        NeuroLinkConfig.AiBuilderConfig alreadyComplete = new NeuroLinkConfig.AiBuilderConfig(
                true, "https://example.com/custom/chat/completions/", "sk-secret", "m", 30, 24, 80, 12000, 32, 10, 80
        );
        assertEquals("https://example.com/custom/chat/completions", alreadyComplete.resolvedCompletionsUrl());
        assertFalse(alreadyComplete.isLocalEndpoint());
        assertTrue(alreadyComplete.hasUsableAuth());

        // Sync snapshot must keep local aiBuilder untouched (never overwriting with server secret)
        NeuroLinkConfig localWithSecret = new NeuroLinkConfig(
                NeuroLinkConfig.InterfacesConfig.DEFAULTS,
                NeuroLinkConfig.EnergyConfig.DEFAULTS,
                NeuroLinkConfig.OverloadConfig.DEFAULTS,
                NeuroLinkConfig.AbilitiesConfig.DEFAULTS,
                NeuroLinkConfig.ClientConfig.DEFAULTS,
                alreadyComplete
        );
        NeuroLinkConfig synced = localWithSecret.withServerSync(NeuroLinkConfig.DEFAULTS.toServerSyncSnapshot());
        assertEquals("sk-secret", synced.aiBuilder().apiKey());
    }
}
