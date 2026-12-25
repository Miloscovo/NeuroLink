package com.neurolink.registry;

import com.neurolink.item.NeuralChipItem;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.item.NeuralLinkConnectorItem;
import com.neurolink.logic.NeuralChipType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;

import java.util.function.Supplier;

/**
 * Holds common item suppliers bound during platform-specific registration.
 */
public final class ModItems {
    @FunctionalInterface
    public interface Registrar {
        <T extends Item> Supplier<T> register(String path, Supplier<T> factory);
    }

    public static Supplier<NeuralInterfaceItem> BASIC_NEURAL_INTERFACE;
    public static Supplier<NeuralInterfaceItem> INTERMEDIATE_NEURAL_INTERFACE;
    public static Supplier<NeuralInterfaceItem> ADVANCED_NEURAL_INTERFACE;

    public static Supplier<NeuralChipItem> CHIP_REMOTE_PULL;
    public static Supplier<NeuralChipItem> CHIP_REMOTE_WORK;
    public static Supplier<NeuralChipItem> CHIP_DANGER_WARNING;
    public static Supplier<NeuralChipItem> CHIP_LIGHT_LINK;
    public static Supplier<NeuralChipItem> CHIP_REMOTE_INTERACT;
    public static Supplier<NeuralChipItem> CHIP_ASSAULT_HIJACK;
    public static Supplier<NeuralChipItem> CHIP_PROJECTILE_TRACKING;
    public static Supplier<NeuralChipItem> CHIP_CONSCIOUSNESS_STEALTH;

    public static Supplier<NeuralLinkConnectorItem> NEURAL_LINK_CONNECTOR;
    public static Supplier<CreativeModeTab> NEUROLINK_GROUP;

    private ModItems() {
    }

    public static void register(Registrar registrar) {
        BASIC_NEURAL_INTERFACE = registrar.register(
                "basic_neural_interface",
                () -> new NeuralInterfaceItem(1, 3, 24, new Item.Properties())
        );
        INTERMEDIATE_NEURAL_INTERFACE = registrar.register(
                "intermediate_neural_interface",
                () -> new NeuralInterfaceItem(2, 5, 48, new Item.Properties())
        );
        ADVANCED_NEURAL_INTERFACE = registrar.register(
                "advanced_neural_interface",
                () -> new NeuralInterfaceItem(3, 8, 80, new Item.Properties())
        );

        CHIP_REMOTE_PULL = registrar.register(
                NeuralChipType.REMOTE_PULL.id(),
                () -> new NeuralChipItem(NeuralChipType.REMOTE_PULL, new Item.Properties())
        );
        CHIP_REMOTE_WORK = registrar.register(
                NeuralChipType.REMOTE_WORK.id(),
                () -> new NeuralChipItem(NeuralChipType.REMOTE_WORK, new Item.Properties())
        );
        CHIP_DANGER_WARNING = registrar.register(
                NeuralChipType.DANGER_WARNING.id(),
                () -> new NeuralChipItem(NeuralChipType.DANGER_WARNING, new Item.Properties())
        );
        CHIP_LIGHT_LINK = registrar.register(
                NeuralChipType.LIGHT_LINK.id(),
                () -> new NeuralChipItem(NeuralChipType.LIGHT_LINK, new Item.Properties())
        );
        CHIP_REMOTE_INTERACT = registrar.register(
                NeuralChipType.REMOTE_INTERACT.id(),
                () -> new NeuralChipItem(NeuralChipType.REMOTE_INTERACT, new Item.Properties())
        );
        CHIP_ASSAULT_HIJACK = registrar.register(
                NeuralChipType.ASSAULT_HIJACK.id(),
                () -> new NeuralChipItem(NeuralChipType.ASSAULT_HIJACK, new Item.Properties())
        );
        CHIP_PROJECTILE_TRACKING = registrar.register(
                NeuralChipType.PROJECTILE_TRACKING.id(),
                () -> new NeuralChipItem(NeuralChipType.PROJECTILE_TRACKING, new Item.Properties())
        );
        CHIP_CONSCIOUSNESS_STEALTH = registrar.register(
                NeuralChipType.CONSCIOUSNESS_STEALTH.id(),
                () -> new NeuralChipItem(NeuralChipType.CONSCIOUSNESS_STEALTH, new Item.Properties())
        );

        NEURAL_LINK_CONNECTOR = registrar.register(
                "neural_link_connector",
                () -> new NeuralLinkConnectorItem(new Item.Properties())
        );
    }

    public static void fillCreativeTab(CreativeModeTab.Output output) {
        output.accept(BASIC_NEURAL_INTERFACE.get());
        output.accept(INTERMEDIATE_NEURAL_INTERFACE.get());
        output.accept(ADVANCED_NEURAL_INTERFACE.get());
        output.accept(ModBlocks.NEURAL_CHARGER.get());
        output.accept(NEURAL_LINK_CONNECTOR.get());
        output.accept(CHIP_REMOTE_PULL.get());
        output.accept(CHIP_REMOTE_WORK.get());
        output.accept(CHIP_DANGER_WARNING.get());
        output.accept(CHIP_LIGHT_LINK.get());
        output.accept(CHIP_REMOTE_INTERACT.get());
        output.accept(CHIP_ASSAULT_HIJACK.get());
        output.accept(CHIP_PROJECTILE_TRACKING.get());
        output.accept(CHIP_CONSCIOUSNESS_STEALTH.get());
    }
}
