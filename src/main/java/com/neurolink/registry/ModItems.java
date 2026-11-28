package com.neurolink.registry;

import com.neurolink.NeuroLinkMod;
import com.neurolink.item.NeuralChipItem;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.item.NeuralProbeItem;
import com.neurolink.logic.NeuralChipType;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroup;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/**
 * Registers all NeuroLink items and creative item group.
 */
public final class ModItems {
    public static final NeuralInterfaceItem BASIC_NEURAL_INTERFACE = register(
            "basic_neural_interface",
            new NeuralInterfaceItem(1, 3, 24, new Item.Settings())
    );

    public static final NeuralInterfaceItem INTERMEDIATE_NEURAL_INTERFACE = register(
            "intermediate_neural_interface",
            new NeuralInterfaceItem(2, 5, 48, new Item.Settings())
    );

    public static final NeuralInterfaceItem ADVANCED_NEURAL_INTERFACE = register(
            "advanced_neural_interface",
            new NeuralInterfaceItem(3, 8, 80, new Item.Settings())
    );

    public static final NeuralProbeItem NEURAL_PROBE = register(
            "neural_probe",
            new NeuralProbeItem(new Item.Settings())
    );

    public static final NeuralChipItem CHIP_GAZE_REDSTONE = register(
            NeuralChipType.GAZE_REDSTONE.id(),
            new NeuralChipItem(NeuralChipType.GAZE_REDSTONE, new Item.Settings())
    );

    public static final NeuralChipItem CHIP_TELEKINETIC_PULL = register(
            NeuralChipType.TELEKINETIC_PULL.id(),
            new NeuralChipItem(NeuralChipType.TELEKINETIC_PULL, new Item.Settings())
    );

    public static final NeuralChipItem CHIP_TELEKINETIC_OPERATION = register(
            NeuralChipType.TELEKINETIC_OPERATION.id(),
            new NeuralChipItem(NeuralChipType.TELEKINETIC_OPERATION, new Item.Settings())
    );

    public static final NeuralChipItem CHIP_LIGHT_LINK = register(
            NeuralChipType.LIGHT_LINK.id(),
            new NeuralChipItem(NeuralChipType.LIGHT_LINK, new Item.Settings())
    );

    public static final NeuralChipItem CHIP_ASSAULT_HIJACK = register(
            NeuralChipType.ASSAULT_HIJACK.id(),
            new NeuralChipItem(NeuralChipType.ASSAULT_HIJACK, new Item.Settings())
    );

    public static final ItemGroup NEUROLINK_GROUP = Registry.register(
            Registries.ITEM_GROUP,
            new Identifier(NeuroLinkMod.MOD_ID, "main"),
            FabricItemGroup.builder()
                    .displayName(Text.translatable("itemGroup.neurolink.main"))
                    .icon(() -> new ItemStack(ADVANCED_NEURAL_INTERFACE))
                    .entries((context, entries) -> {
                        entries.add(BASIC_NEURAL_INTERFACE);
                        entries.add(INTERMEDIATE_NEURAL_INTERFACE);
                        entries.add(ADVANCED_NEURAL_INTERFACE);
                        entries.add(NEURAL_PROBE);
                        entries.add(ModBlocks.COPPER_AMETHYST_RELAY);
                        entries.add(ModBlocks.NEURAL_CHARGER);
                        entries.add(CHIP_GAZE_REDSTONE);
                        entries.add(CHIP_TELEKINETIC_PULL);
                        entries.add(CHIP_TELEKINETIC_OPERATION);
                        entries.add(CHIP_LIGHT_LINK);
                        entries.add(CHIP_ASSAULT_HIJACK);
                    })
                    .build()
    );

    private ModItems() {
    }

    private static <T extends Item> T register(String id, T item) {
        return Registry.register(Registries.ITEM, new Identifier(NeuroLinkMod.MOD_ID, id), item);
    }

    public static void register() {
    }
}
