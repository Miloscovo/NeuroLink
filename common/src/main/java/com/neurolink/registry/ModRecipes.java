package com.neurolink.registry;

import com.neurolink.recipe.NeuralUpgradeShapedRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;

import java.util.function.Supplier;

/**
 * Holds common recipe serializer suppliers bound during platform-specific registration.
 */
public final class ModRecipes {
    @FunctionalInterface
    public interface Registrar {
        <T extends RecipeSerializer<?>> Supplier<T> register(String path, Supplier<T> factory);
    }

    public static Supplier<RecipeSerializer<NeuralUpgradeShapedRecipe>> NEURAL_UPGRADE_SHAPED;

    private ModRecipes() {
    }

    public static void register(Registrar registrar) {
        NEURAL_UPGRADE_SHAPED = registrar.register(
                "neural_upgrade_shaped",
                NeuralUpgradeShapedRecipe.Serializer::new
        );
    }
}
