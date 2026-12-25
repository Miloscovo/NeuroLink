package com.neurolink.fabric.component;

import com.neurolink.NeuroLinkMod;
import dev.onyxstudios.cca.api.v3.component.ComponentKey;
import dev.onyxstudios.cca.api.v3.component.ComponentRegistry;
import dev.onyxstudios.cca.api.v3.entity.EntityComponentFactoryRegistry;
import dev.onyxstudios.cca.api.v3.entity.EntityComponentInitializer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;

/**
 * Registers thin Cardinal Components API wrappers delegating to common neural data POJOs.
 */
public final class FabricComponents implements EntityComponentInitializer {
    public static final ComponentKey<FabricPlayerNeuralComponent> PLAYER_NEURAL = ComponentRegistry.getOrCreate(
            new ResourceLocation(NeuroLinkMod.MOD_ID, "player_neural"),
            FabricPlayerNeuralComponent.class
    );

    public static final ComponentKey<FabricMobNeuralComponent> MOB_NEURAL = ComponentRegistry.getOrCreate(
            new ResourceLocation(NeuroLinkMod.MOD_ID, "mob_neural"),
            FabricMobNeuralComponent.class
    );

    @Override
    public void registerEntityComponentFactories(EntityComponentFactoryRegistry registry) {
        registry.registerForPlayers(
                PLAYER_NEURAL,
                FabricPlayerNeuralComponent::new,
                (original, copy, lossless, keepInventory, sameCharacter) ->
                        copy.inner().copyFromRespawn(original.inner(), lossless, keepInventory)
        );
        registry.registerFor(Mob.class, MOB_NEURAL, FabricMobNeuralComponent::new);
    }
}
