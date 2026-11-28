package com.neurolink.registry;

import com.neurolink.NeuroLinkMod;
import com.neurolink.screen.NeuralChargerScreenHandler;
import com.neurolink.screen.NeuralInterfaceScreenHandler;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.resource.featuretoggle.FeatureFlags;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.util.Identifier;

/**
 * Registers custom ScreenHandlerTypes.
 */
public final class ModScreenHandlers {
    public static final ScreenHandlerType<NeuralInterfaceScreenHandler> NEURAL_INTERFACE = Registry.register(
            Registries.SCREEN_HANDLER,
            new Identifier(NeuroLinkMod.MOD_ID, "neural_interface"),
            new ScreenHandlerType<>(NeuralInterfaceScreenHandler::new, FeatureFlags.VANILLA_FEATURES)
    );

    public static final ScreenHandlerType<NeuralChargerScreenHandler> NEURAL_CHARGER = Registry.register(
            Registries.SCREEN_HANDLER,
            new Identifier(NeuroLinkMod.MOD_ID, "neural_charger"),
            new ScreenHandlerType<>(NeuralChargerScreenHandler::new, FeatureFlags.VANILLA_FEATURES)
    );

    private ModScreenHandlers() {
    }

    public static void register() {
    }
}
