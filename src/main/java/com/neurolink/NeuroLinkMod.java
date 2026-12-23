package com.neurolink;

import com.neurolink.block.NeuralChargerBlock;
import com.neurolink.command.NeuroLinkCommands;
import com.neurolink.config.NeuroLinkConfig;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.logic.ConsciousnessStealthManager;
import com.neurolink.logic.NeuralProjectionManager;
import com.neurolink.logic.ProjectileTrackingManager;
import com.neurolink.logic.ProjectionMobRegistry;
import com.neurolink.logic.ProjectionProfileReloader;
import com.neurolink.logic.RemoteInteractManager;
import com.neurolink.logic.TelekinesisPullManager;
import com.neurolink.logic.TelekineticOperationManager;
import com.neurolink.network.ModNetworking;
import com.neurolink.registry.ModBlocks;
import com.neurolink.registry.ModEntities;
import com.neurolink.registry.ModItems;
import com.neurolink.registry.ModRecipes;
import com.neurolink.registry.ModScreenHandlers;
import com.neurolink.registry.ModSounds;
import com.neurolink.screen.NeuralInterfaceScreenHandler;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.minecraft.resource.ResourceType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entry point for the NeuroLink mod.
 */
public class NeuroLinkMod implements ModInitializer {
    public static final String MOD_ID = "neurolink";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        NeuroLinkConfigManager.loadLocal();
        ModItems.register();
        ModBlocks.register();
        ModSounds.register();
        ModEntities.register();
        ModRecipes.register();
        ModScreenHandlers.register();
        ModNetworking.registerServerReceivers();
        NeuroLinkCommands.register();
        NeuralChargerBlock.registerEvents();
        NeuralProjectionManager.registerEvents();
        ConsciousnessStealthManager.registerEvents();
        TelekinesisPullManager.registerEvents();
        TelekineticOperationManager.registerEvents();
        RemoteInteractManager.registerEvents();
        ProjectileTrackingManager.registerEvents();
        NeuralInterfaceScreenHandler.setEquipmentChangeListener(player -> {
            NeuralProjectionManager.onEquipmentChanged(player);
            ConsciousnessStealthManager.onEquipmentChanged(player);
            RemoteInteractManager.onEquipmentChanged(player);
        });
        ResourceManagerHelper.get(ResourceType.SERVER_DATA).registerReloadListener(new ProjectionProfileReloader());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                server.execute(() -> {
                    ModNetworking.sendConfigSync(
                            handler.player, NeuroLinkConfigManager.getLocal().toServerSyncSnapshot()
                    );
                    ModNetworking.sendProjectionProfilesSync(
                            handler.player, ProjectionMobRegistry.getDatapackProfiles()
                    );
                })
        );
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resourceManager, success) -> {
            NeuroLinkConfig reloaded = NeuroLinkConfigManager.loadLocal();
            ModNetworking.broadcastConfigSync(server, reloaded.toServerSyncSnapshot());
            ModNetworking.broadcastProjectionProfilesSync(server, ProjectionMobRegistry.getDatapackProfiles());
        });
        LOGGER.info("NeuroLink initialized.");
    }
}
