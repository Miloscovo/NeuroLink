package com.neurolink.registry;

import com.neurolink.block.NeuralChargerBlock;
import com.neurolink.block.NeuralChargerBlockEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

import java.util.function.Supplier;

/**
 * Holds common block and block entity suppliers bound during platform-specific registration.
 */
public final class ModBlocks {
    @FunctionalInterface
    public interface BlockRegistrar {
        <T extends Block> Supplier<T> register(String path, Supplier<T> factory);
    }

    @FunctionalInterface
    public interface BlockEntityFactory<T extends net.minecraft.world.level.block.entity.BlockEntity> {
        T create(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state);
    }

    @FunctionalInterface
    public interface BlockEntityRegistrar {
        <T extends net.minecraft.world.level.block.entity.BlockEntity> Supplier<BlockEntityType<T>> register(
                String path,
                BlockEntityFactory<T> factory,
                Supplier<Block> block
        );
    }

    public static Supplier<Block> NEURAL_CHARGER;
    public static Supplier<Item> NEURAL_CHARGER_ITEM;
    public static Supplier<BlockEntityType<NeuralChargerBlockEntity>> CHARGER_BLOCK_ENTITY;

    private ModBlocks() {
    }

    public static void register(
            BlockRegistrar blockRegistrar,
            ModItems.Registrar itemRegistrar,
            BlockEntityRegistrar blockEntityRegistrar
    ) {
        NEURAL_CHARGER = blockRegistrar.register(
                "neural_charger",
                () -> new NeuralChargerBlock(BlockBehaviour.Properties.of()
                        .mapColor(MapColor.DEEPSLATE)
                        .strength(3.5f, 6.0f)
                        .requiresCorrectToolForDrops()
                        .noOcclusion()
                        .sound(SoundType.METAL)
                        .lightLevel(state -> state.getValue(NeuralChargerBlock.CHARGING) ? 10 : 0))
        );
        NEURAL_CHARGER_ITEM = itemRegistrar.register(
                "neural_charger",
                () -> new BlockItem(NEURAL_CHARGER.get(), new Item.Properties())
        );
        CHARGER_BLOCK_ENTITY = blockEntityRegistrar.register(
                "neural_charger",
                NeuralChargerBlockEntity::new,
                NEURAL_CHARGER
        );
    }
}
