package com.neurolink.registry;

import com.neurolink.NeuroLinkMod;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.entity.TelekineticToolEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

import java.util.function.Supplier;

/**
 * Holds common entity type suppliers bound during platform-specific registration.
 */
public final class ModEntities {
    @FunctionalInterface
    public interface Registrar {
        <T extends Entity> Supplier<EntityType<T>> register(String path, Supplier<EntityType<T>> factory);
    }

    public static Supplier<EntityType<NeuralBodyEntity>> NEURAL_BODY;
    public static Supplier<EntityType<TelekineticToolEntity>> TELEKINETIC_TOOL;

    private ModEntities() {
    }

    public static void register(Registrar registrar) {
        NEURAL_BODY = registrar.register(
                "neural_body",
                () -> EntityType.Builder.<NeuralBodyEntity>of(NeuralBodyEntity::new, MobCategory.MISC)
                        .sized(0.6f, 1.8f)
                        .clientTrackingRange(64)
                        .updateInterval(3)
                        .build(new ResourceLocation(NeuroLinkMod.MOD_ID, "neural_body").toString())
        );
        TELEKINETIC_TOOL = registrar.register(
                "telekinetic_tool",
                () -> EntityType.Builder.<TelekineticToolEntity>of(TelekineticToolEntity::new, MobCategory.MISC)
                        .sized(0.55f, 0.55f)
                        .clientTrackingRange(48)
                        .updateInterval(1)
                        .build(new ResourceLocation(NeuroLinkMod.MOD_ID, "telekinetic_tool").toString())
        );
    }
}
