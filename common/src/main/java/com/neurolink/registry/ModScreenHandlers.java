package com.neurolink.registry;

import com.neurolink.screen.NeuralChargerScreenHandler;
import com.neurolink.screen.NeuralInterfaceScreenHandler;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;

import java.util.function.Supplier;

/**
 * Holds common menu type suppliers bound during platform-specific registration.
 */
public final class ModScreenHandlers {
    @FunctionalInterface
    public interface MenuFactory<T extends AbstractContainerMenu> {
        T create(int containerId, net.minecraft.world.entity.player.Inventory inventory);
    }

    @FunctionalInterface
    public interface Registrar {
        <T extends AbstractContainerMenu> Supplier<MenuType<T>> register(String path, MenuFactory<T> factory);
    }

    public static Supplier<MenuType<NeuralInterfaceScreenHandler>> NEURAL_INTERFACE;
    public static Supplier<MenuType<NeuralChargerScreenHandler>> NEURAL_CHARGER;

    private ModScreenHandlers() {
    }

    public static void register(Registrar registrar) {
        NEURAL_INTERFACE = registrar.register("neural_interface", NeuralInterfaceScreenHandler::new);
        NEURAL_CHARGER = registrar.register("neural_charger", NeuralChargerScreenHandler::new);
    }
}
