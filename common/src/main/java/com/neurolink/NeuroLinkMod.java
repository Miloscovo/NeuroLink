package com.neurolink;

import com.neurolink.config.NeuroLinkConfig;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.logic.ConsciousnessStealthManager;
import com.neurolink.logic.NeuralProjectionManager;
import com.neurolink.logic.ProjectionMobRegistry;
import com.neurolink.logic.RemoteInteractManager;
import com.neurolink.network.ModNetworking;
import com.neurolink.screen.NeuralInterfaceScreenHandler;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Shared mod constants, initialization, and server lifecycle callbacks for NeuroLink.
 */
public final class NeuroLinkMod {
    public static final String MOD_ID = "neurolink";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private NeuroLinkMod() {
    }

    public static void init() {
        NeuroLinkConfigManager.loadLocal();
        NeuralInterfaceScreenHandler.setEquipmentChangeListener(player -> {
            NeuralProjectionManager.onEquipmentChanged(player);
            ConsciousnessStealthManager.onEquipmentChanged(player);
            RemoteInteractManager.onEquipmentChanged(player);
        });
        LOGGER.info("NeuroLink common module initialized.");
    }

    public static void onPlayerJoinSync(ServerPlayer player) {
        if (player == null || player.hasDisconnected()) {
            return;
        }
        ModNetworking.sendConfigSync(
                player, NeuroLinkConfigManager.getLocal().toServerSyncSnapshot()
        );
        ModNetworking.sendProjectionProfilesSync(
                player, ProjectionMobRegistry.getDatapackProfiles()
        );
    }

    public static void onDatapackReloadEnd(MinecraftServer server) {
        NeuroLinkConfig reloaded = NeuroLinkConfigManager.loadLocal();
        ModNetworking.broadcastConfigSync(server, reloaded.toServerSyncSnapshot());
        ModNetworking.broadcastProjectionProfilesSync(server, ProjectionMobRegistry.getDatapackProfiles());
    }
}
