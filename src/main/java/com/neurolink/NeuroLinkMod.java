package com.neurolink;

import com.neurolink.block.NeuralChargerBlock;
import com.neurolink.logic.NeuralProjectionManager;
import com.neurolink.logic.ProjectileTrackingManager;
import com.neurolink.logic.RemoteInteractManager;
import com.neurolink.logic.TelekinesisPullManager;
import com.neurolink.logic.TelekineticOperationManager;
import com.neurolink.network.ModNetworking;
import com.neurolink.registry.ModBlocks;
import com.neurolink.registry.ModEntities;
import com.neurolink.registry.ModItems;
import com.neurolink.registry.ModRecipes;
import com.neurolink.registry.ModScreenHandlers;
import com.neurolink.screen.NeuralInterfaceScreenHandler;
import net.fabricmc.api.ModInitializer;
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
        ModItems.register();
        ModBlocks.register();
        ModEntities.register();
        ModRecipes.register();
        ModScreenHandlers.register();
        ModNetworking.registerServerReceivers();
        NeuralChargerBlock.registerEvents();
        NeuralProjectionManager.registerEvents();
        TelekinesisPullManager.registerEvents();
        TelekineticOperationManager.registerEvents();
        RemoteInteractManager.registerEvents();
        ProjectileTrackingManager.registerEvents();
        NeuralInterfaceScreenHandler.setEquipmentChangeListener(player -> {
            NeuralProjectionManager.onEquipmentChanged(player);
            RemoteInteractManager.onEquipmentChanged(player);
        });
        LOGGER.info("NeuroLink initialized.");
    }
}
