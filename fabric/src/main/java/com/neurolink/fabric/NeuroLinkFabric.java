package com.neurolink.fabric;

import com.neurolink.NeuroLinkMod;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.network.ModNetworking;
import com.neurolink.registry.ModBlocks;
import com.neurolink.registry.ModEntities;
import com.neurolink.registry.ModItems;
import com.neurolink.registry.ModRecipes;
import com.neurolink.registry.ModScreenHandlers;
import com.neurolink.registry.ModSounds;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.function.Supplier;

/**
 * Fabric entry point for NeuroLink.
 */
public final class NeuroLinkFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        NeuroLinkMod.init();

        ModItems.Registrar itemRegistrar = new ModItems.Registrar() {
            @Override
            public <T extends Item> Supplier<T> register(String path, Supplier<T> factory) {
                return NeuroLinkFabric.register(BuiltInRegistries.ITEM, path, factory);
            }
        };
        ModItems.register(itemRegistrar);

        ModBlocks.register(
                new ModBlocks.BlockRegistrar() {
                    @Override
                    public <T extends Block> Supplier<T> register(String path, Supplier<T> factory) {
                        return NeuroLinkFabric.register(BuiltInRegistries.BLOCK, path, factory);
                    }
                },
                itemRegistrar,
                new ModBlocks.BlockEntityRegistrar() {
                    @Override
                    public <T extends BlockEntity> Supplier<BlockEntityType<T>> register(
                            String path,
                            ModBlocks.BlockEntityFactory<T> factory,
                            Supplier<Block> block
                    ) {
                        return NeuroLinkFabric.register(
                                BuiltInRegistries.BLOCK_ENTITY_TYPE,
                                path,
                                () -> FabricBlockEntityTypeBuilder.create(factory::create, block.get()).build()
                        );
                    }
                }
        );

        CreativeModeTab tab = Registry.register(
                BuiltInRegistries.CREATIVE_MODE_TAB,
                new ResourceLocation(NeuroLinkMod.MOD_ID, "main"),
                FabricItemGroup.builder()
                        .title(Component.translatable("itemGroup.neurolink.main"))
                        .icon(() -> new ItemStack(ModItems.ADVANCED_NEURAL_INTERFACE.get()))
                        .displayItems((params, output) -> ModItems.fillCreativeTab(output))
                        .build()
        );
        ModItems.NEUROLINK_GROUP = () -> tab;

        ModSounds.register((path, factory) -> register(BuiltInRegistries.SOUND_EVENT, path, factory));

        ModEntities.register(new ModEntities.Registrar() {
            @Override
            public <T extends Entity> Supplier<EntityType<T>> register(String path, Supplier<EntityType<T>> factory) {
                return NeuroLinkFabric.register(BuiltInRegistries.ENTITY_TYPE, path, factory);
            }
        });
        FabricDefaultAttributeRegistry.register(ModEntities.NEURAL_BODY.get(), NeuralBodyEntity.createAttributes());

        ModRecipes.register(new ModRecipes.Registrar() {
            @Override
            public <T extends RecipeSerializer<?>> Supplier<T> register(String path, Supplier<T> factory) {
                return NeuroLinkFabric.register(BuiltInRegistries.RECIPE_SERIALIZER, path, factory);
            }
        });

        ModScreenHandlers.register(new ModScreenHandlers.Registrar() {
            @Override
            public <T extends AbstractContainerMenu> Supplier<MenuType<T>> register(
                    String path,
                    ModScreenHandlers.MenuFactory<T> factory
            ) {
                return NeuroLinkFabric.register(
                        BuiltInRegistries.MENU,
                        path,
                        () -> new MenuType<>(factory::create, FeatureFlags.VANILLA_SET)
                );
            }
        });

        ModNetworking.registerServerHandlers((channel, handler) ->
                ServerPlayNetworking.registerGlobalReceiver(channel, (server, player, netHandler, buf, sender) ->
                        handler.handle(server, player, buf)
                )
        );

        FabricEventBridge.registerServerEvents();
        NeuroLinkMod.LOGGER.info("NeuroLink Fabric initialized.");
    }

    private static <T, U extends T> Supplier<U> register(Registry<T> registry, String path, Supplier<U> factory) {
        U registered = Registry.register(registry, new ResourceLocation(NeuroLinkMod.MOD_ID, path), factory.get());
        return () -> registered;
    }
}
