package com.neurolink.component;

import com.neurolink.NeuroLinkMod;
import dev.onyxstudios.cca.api.v3.component.ComponentKey;
import dev.onyxstudios.cca.api.v3.component.ComponentRegistry;
import dev.onyxstudios.cca.api.v3.entity.EntityComponentFactoryRegistry;
import dev.onyxstudios.cca.api.v3.entity.EntityComponentInitializer;
import dev.onyxstudios.cca.api.v3.entity.RespawnCopyStrategy;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.util.Identifier;

/**
 * Registers Cardinal Components API keys and entity attachments.
 */
public final class ModComponents implements EntityComponentInitializer {
    public static final ComponentKey<PlayerNeuralComponent> PLAYER_NEURAL = ComponentRegistry.getOrCreate(
            new Identifier(NeuroLinkMod.MOD_ID, "player_neural"),
            PlayerNeuralComponent.class
    );

    public static final ComponentKey<MobNeuralComponent> MOB_NEURAL = ComponentRegistry.getOrCreate(
            new Identifier(NeuroLinkMod.MOD_ID, "mob_neural"),
            MobNeuralComponent.class
    );

    @Override
    public void registerEntityComponentFactories(EntityComponentFactoryRegistry registry) {
        registry.registerForPlayers(
                PLAYER_NEURAL,
                PlayerNeuralComponent::new,
                (original, copy, lossless, keepInventory, sameCharacter) ->
                        copy.copyFromRespawn(original, lossless, keepInventory)
        );
        registry.registerFor(MobEntity.class, MOB_NEURAL, MobNeuralComponent::new);
    }
}
