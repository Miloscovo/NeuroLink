package com.neurolink.registry;

import com.neurolink.NeuroLinkMod;
import com.neurolink.block.CopperAmethystRelayBlock;
import com.neurolink.block.NeuralChargerBlock;
import com.neurolink.block.NeuralChargerBlockEntity;
import com.neurolink.block.RelayBlockEntity;
import com.neurolink.logic.RelayNetworkService;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.FabricBlockSettings;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.block.Block;
import net.minecraft.block.MapColor;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.util.Identifier;

/**
 * Registers mod blocks and block entities.
 */
public final class ModBlocks {
    public static final Block COPPER_AMETHYST_RELAY = registerBlock(
            "copper_amethyst_relay",
            new CopperAmethystRelayBlock(FabricBlockSettings.create()
                    .mapColor(MapColor.ORANGE)
                    .strength(3.0f, 6.0f)
                    .requiresTool()
                    .sounds(BlockSoundGroup.COPPER))
    );

    public static final BlockEntityType<RelayBlockEntity> RELAY_BLOCK_ENTITY = Registry.register(
            Registries.BLOCK_ENTITY_TYPE,
            new Identifier(NeuroLinkMod.MOD_ID, "copper_amethyst_relay"),
            FabricBlockEntityTypeBuilder.create(RelayBlockEntity::new, COPPER_AMETHYST_RELAY).build()
    );

    public static final Block NEURAL_CHARGER = registerBlock(
            "neural_charger",
            new NeuralChargerBlock(FabricBlockSettings.create()
                    .mapColor(MapColor.DEEPSLATE_GRAY)
                    .strength(3.5f, 6.0f)
                    .requiresTool()
                    .sounds(BlockSoundGroup.COPPER)
                    .luminance(state -> state.get(NeuralChargerBlock.CHARGING) ? 10 : 0))
    );

    public static final BlockEntityType<NeuralChargerBlockEntity> CHARGER_BLOCK_ENTITY = Registry.register(
            Registries.BLOCK_ENTITY_TYPE,
            new Identifier(NeuroLinkMod.MOD_ID, "neural_charger"),
            FabricBlockEntityTypeBuilder.create(NeuralChargerBlockEntity::new, NEURAL_CHARGER).build()
    );

    private ModBlocks() {
    }

    private static Block registerBlock(String name, Block block) {
        Identifier id = new Identifier(NeuroLinkMod.MOD_ID, name);
        Registry.register(Registries.ITEM, id, new BlockItem(block, new Item.Settings()));
        return Registry.register(Registries.BLOCK, id, block);
    }

    public static void register() {
        ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((blockEntity, world) -> {
            if (blockEntity instanceof RelayBlockEntity) {
                RelayNetworkService.registerRelay(world.getRegistryKey(), blockEntity.getPos());
            }
        });
        ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((blockEntity, world) -> {
            if (blockEntity instanceof RelayBlockEntity) {
                RelayNetworkService.unregisterRelay(world.getRegistryKey(), blockEntity.getPos());
            }
        });
        ServerWorldEvents.UNLOAD.register((server, world) ->
                RelayNetworkService.clearDimension(world.getRegistryKey())
        );
    }
}
