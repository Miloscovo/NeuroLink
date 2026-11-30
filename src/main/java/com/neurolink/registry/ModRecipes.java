package com.neurolink.registry;

import com.neurolink.NeuroLinkMod;
import com.neurolink.recipe.NeuralUpgradeShapedRecipe;
import net.minecraft.recipe.RecipeSerializer;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

/**
 * Registers custom recipe serializers for NeuroLink.
 */
public final class ModRecipes {
    public static final RecipeSerializer<NeuralUpgradeShapedRecipe> NEURAL_UPGRADE_SHAPED = Registry.register(
            Registries.RECIPE_SERIALIZER,
            new Identifier(NeuroLinkMod.MOD_ID, "neural_upgrade_shaped"),
            new NeuralUpgradeShapedRecipe.Serializer()
    );

    private ModRecipes() {
    }

    public static void register() {
    }
}
