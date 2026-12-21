package com.neurolink.registry;

import com.neurolink.NeuroLinkMod;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.entity.TelekineticToolEntity;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

/**
 * Registers custom entities and their default attribute containers.
 */
public final class ModEntities {
    public static final EntityType<NeuralBodyEntity> NEURAL_BODY = Registry.register(
            Registries.ENTITY_TYPE,
            new Identifier(NeuroLinkMod.MOD_ID, "neural_body"),
            FabricEntityTypeBuilder.create(SpawnGroup.MISC, NeuralBodyEntity::new)
                    .dimensions(EntityDimensions.fixed(0.6f, 1.8f))
                    .trackRangeBlocks(64)
                    .trackedUpdateRate(3)
                    .build()
    );

    public static final EntityType<TelekineticToolEntity> TELEKINETIC_TOOL = Registry.register(
            Registries.ENTITY_TYPE,
            new Identifier(NeuroLinkMod.MOD_ID, "telekinetic_tool"),
            FabricEntityTypeBuilder.create(SpawnGroup.MISC, TelekineticToolEntity::new)
                    .dimensions(EntityDimensions.fixed(0.55f, 0.55f))
                    .trackRangeBlocks(48)
                    .trackedUpdateRate(1)
                    .build()
    );

    private ModEntities() {
    }

    public static void register() {
        FabricDefaultAttributeRegistry.register(NEURAL_BODY, NeuralBodyEntity.createAttributes());
    }
}
