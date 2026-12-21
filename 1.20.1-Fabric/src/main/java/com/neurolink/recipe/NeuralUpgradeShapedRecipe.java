package com.neurolink.recipe;

import com.google.gson.JsonObject;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.registry.ModRecipes;
import net.minecraft.inventory.RecipeInputInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.recipe.RecipeSerializer;
import net.minecraft.recipe.ShapedRecipe;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.util.Identifier;

/**
 * Shaped crafting recipe preserving installed NeuroLink chips, energy, and metadata
 * from an upgraded NeuralInterfaceItem ingredient.
 */
public class NeuralUpgradeShapedRecipe extends ShapedRecipe {
    public NeuralUpgradeShapedRecipe(ShapedRecipe base) {
        super(
                base.getId(),
                base.getGroup(),
                base.getCategory(),
                base.getWidth(),
                base.getHeight(),
                base.getIngredients(),
                base.getOutput(DynamicRegistryManager.EMPTY),
                base.showNotification()
        );
    }

    @Override
    public ItemStack craft(RecipeInputInventory inventory, DynamicRegistryManager registryManager) {
        ItemStack result = super.craft(inventory, registryManager);
        for (int i = 0; i < inventory.size(); i++) {
            ItemStack ingredient = inventory.getStack(i);
            if (!ingredient.isEmpty() && ingredient.getItem() instanceof NeuralInterfaceItem) {
                NeuralInterfaceItem.copyUpgradeData(ingredient, result);
                break;
            }
        }
        return result;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.NEURAL_UPGRADE_SHAPED;
    }

    public static final class Serializer implements RecipeSerializer<NeuralUpgradeShapedRecipe> {
        private static final ShapedRecipe.Serializer DELEGATE = new ShapedRecipe.Serializer();

        @Override
        public NeuralUpgradeShapedRecipe read(Identifier id, JsonObject json) {
            return new NeuralUpgradeShapedRecipe(DELEGATE.read(id, json));
        }

        @Override
        public NeuralUpgradeShapedRecipe read(Identifier id, PacketByteBuf buf) {
            return new NeuralUpgradeShapedRecipe(DELEGATE.read(id, buf));
        }

        @Override
        public void write(PacketByteBuf buf, NeuralUpgradeShapedRecipe recipe) {
            DELEGATE.write(buf, recipe);
        }
    }
}
