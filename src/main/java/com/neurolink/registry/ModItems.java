package com.neurolink.registry;

import com.neurolink.NeuroLinkMod;
import com.neurolink.item.NeuralChipItem;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.item.NeuralLinkConnectorItem;
import com.neurolink.item.SpatialScannerItem;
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

    public static final NeuralChipItem CHIP_REMOTE_PULL = register(
            NeuralChipType.REMOTE_PULL.id(),
            new NeuralChipItem(NeuralChipType.REMOTE_PULL, new Item.Settings())
    );

    public static final NeuralChipItem CHIP_REMOTE_WORK = register(
            NeuralChipType.REMOTE_WORK.id(),
            new NeuralChipItem(NeuralChipType.REMOTE_WORK, new Item.Settings())
    );

    public static final NeuralChipItem CHIP_DANGER_WARNING = register(
            NeuralChipType.DANGER_WARNING.id(),
            new NeuralChipItem(NeuralChipType.DANGER_WARNING, new Item.Settings())
    );

    public static final NeuralChipItem CHIP_LIGHT_LINK = register(
            NeuralChipType.LIGHT_LINK.id(),
            new NeuralChipItem(NeuralChipType.LIGHT_LINK, new Item.Settings())
    );

    public static final NeuralChipItem CHIP_REMOTE_INTERACT = register(
            NeuralChipType.REMOTE_INTERACT.id(),
            new NeuralChipItem(NeuralChipType.REMOTE_INTERACT, new Item.Settings())
    );

    public static final NeuralChipItem CHIP_NEURAL_DIVE = register(
            NeuralChipType.NEURAL_DIVE.id(),
            new NeuralChipItem(NeuralChipType.NEURAL_DIVE, new Item.Settings())
    );

    public static final NeuralChipItem CHIP_SPATIAL_IMPRINT = register(
            NeuralChipType.SPATIAL_IMPRINT.id(),
            new NeuralChipItem(NeuralChipType.SPATIAL_IMPRINT, new Item.Settings())
    );

    public static final NeuralChipItem CHIP_ASSAULT_HIJACK = register(
            NeuralChipType.ASSAULT_HIJACK.id(),
            new NeuralChipItem(NeuralChipType.ASSAULT_HIJACK, new Item.Settings())
    );

    public static final NeuralChipItem CHIP_PROJECTILE_TRACKING = register(
            NeuralChipType.PROJECTILE_TRACKING.id(),
            new NeuralChipItem(NeuralChipType.PROJECTILE_TRACKING, new Item.Settings())
    );

    public static final NeuralLinkConnectorItem NEURAL_LINK_CONNECTOR = register(
            "neural_link_connector",
            new NeuralLinkConnectorItem(new Item.Settings())
    );

    public static final SpatialScannerItem SPATIAL_SCANNER = register(
            "spatial_scanner",
            new SpatialScannerItem(new Item.Settings())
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
                        entries.add(ModBlocks.NEURAL_CHARGER);
                        entries.add(NEURAL_LINK_CONNECTOR);
                        entries.add(SPATIAL_SCANNER);
                        entries.add(CHIP_REMOTE_PULL);
                        entries.add(CHIP_REMOTE_WORK);
                        entries.add(CHIP_DANGER_WARNING);
                        entries.add(CHIP_LIGHT_LINK);
                        entries.add(CHIP_REMOTE_INTERACT);
                        entries.add(CHIP_NEURAL_DIVE);
                        entries.add(CHIP_SPATIAL_IMPRINT);
                        entries.add(CHIP_ASSAULT_HIJACK);
                        entries.add(CHIP_PROJECTILE_TRACKING);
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
