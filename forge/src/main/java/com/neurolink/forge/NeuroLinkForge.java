package com.neurolink.forge;

import com.neurolink.NeuroLinkMod;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.forge.capability.ForgeNeuralCapabilities;
import com.neurolink.forge.client.ForgeClientInit;
import com.neurolink.forge.network.ForgeNetwork;
import com.neurolink.registry.ModBlocks;
import com.neurolink.registry.ModEntities;
import com.neurolink.registry.ModItems;
import com.neurolink.registry.ModRecipes;
import com.neurolink.registry.ModScreenHandlers;
import com.neurolink.registry.ModSounds;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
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
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.function.Supplier;

/**
 * Forge entry point for NeuroLink.
 */
@Mod(NeuroLinkMod.MOD_ID)
public final class NeuroLinkForge {
    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, NeuroLinkMod.MOD_ID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, NeuroLinkMod.MOD_ID);
    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, NeuroLinkMod.MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITY_TYPES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, NeuroLinkMod.MOD_ID);
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, NeuroLinkMod.MOD_ID);
    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, NeuroLinkMod.MOD_ID);
    public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, NeuroLinkMod.MOD_ID);
    public static final DeferredRegister<MenuType<?>> MENU_TYPES =
            DeferredRegister.create(ForgeRegistries.MENU_TYPES, NeuroLinkMod.MOD_ID);

    public NeuroLinkForge() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();

        NeuroLinkMod.init();

        ModItems.Registrar itemRegistrar = new ModItems.Registrar() {
            @Override
            public <T extends Item> Supplier<T> register(String path, Supplier<T> factory) {
                return ITEMS.register(path, factory);
            }
        };
        ModItems.register(itemRegistrar);

        ModBlocks.register(
                new ModBlocks.BlockRegistrar() {
                    @Override
                    public <T extends Block> Supplier<T> register(String path, Supplier<T> factory) {
                        return BLOCKS.register(path, factory);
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
                        return BLOCK_ENTITY_TYPES.register(
                                path,
                                () -> BlockEntityType.Builder.of(factory::create, block.get()).build(null)
                        );
                    }
                }
        );

        ModItems.NEUROLINK_GROUP = CREATIVE_MODE_TABS.register(
                "main",
                () -> CreativeModeTab.builder()
                        .title(Component.translatable("itemGroup.neurolink.main"))
                        .icon(() -> new ItemStack(ModItems.ADVANCED_NEURAL_INTERFACE.get()))
                        .displayItems((params, output) -> ModItems.fillCreativeTab(output))
                        .build()
        );

        ModSounds.register(SOUND_EVENTS::register);

        ModEntities.register(new ModEntities.Registrar() {
            @Override
            public <T extends Entity> Supplier<EntityType<T>> register(String path, Supplier<EntityType<T>> factory) {
                return ENTITY_TYPES.register(path, factory);
            }
        });

        ModRecipes.register(new ModRecipes.Registrar() {
            @Override
            public <T extends RecipeSerializer<?>> Supplier<T> register(String path, Supplier<T> factory) {
                return RECIPE_SERIALIZERS.register(path, factory);
            }
        });

        ModScreenHandlers.register(new ModScreenHandlers.Registrar() {
            @Override
            public <T extends AbstractContainerMenu> Supplier<MenuType<T>> register(
                    String path,
                    ModScreenHandlers.MenuFactory<T> factory
            ) {
                return MENU_TYPES.register(
                        path,
                        () -> new MenuType<>(factory::create, FeatureFlags.VANILLA_SET)
                );
            }
        });

        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        CREATIVE_MODE_TABS.register(modBus);
        BLOCK_ENTITY_TYPES.register(modBus);
        ENTITY_TYPES.register(modBus);
        SOUND_EVENTS.register(modBus);
        RECIPE_SERIALIZERS.register(modBus);
        MENU_TYPES.register(modBus);

        modBus.addListener(this::onCommonSetup);
        modBus.addListener(this::onEntityAttributes);
        modBus.addListener(ForgeNeuralCapabilities::registerCapabilities);

        ForgeEventBridge.register(MinecraftForge.EVENT_BUS);

        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ForgeClientInit.init(modBus));
        NeuroLinkMod.LOGGER.info("NeuroLink Forge initialized.");
    }

    private void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(ForgeNetwork::init);
    }

    private void onEntityAttributes(EntityAttributeCreationEvent event) {
        event.put(ModEntities.NEURAL_BODY.get(), NeuralBodyEntity.createAttributes().build());
    }
}
