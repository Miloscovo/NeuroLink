package com.neurolink.recipe;

import com.google.gson.JsonObject;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.registry.ModRecipes;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;

/**
 * Shaped crafting recipe preserving installed NeuroLink chips, energy, and metadata
 * from an upgraded NeuralInterfaceItem ingredient.
 */
public class NeuralUpgradeShapedRecipe extends ShapedRecipe {
    public NeuralUpgradeShapedRecipe(ShapedRecipe base) {
        super(
                base.getId(),
                base.getGroup(),
                base.category(),
                base.getWidth(),
                base.getHeight(),
                base.getIngredients(),
                base.getResultItem(RegistryAccess.EMPTY),
                base.showNotification()
        );
    }

    @Override
    public ItemStack assemble(CraftingContainer inventory, RegistryAccess registryManager) {
        ItemStack result = super.assemble(inventory, registryManager);
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack ingredient = inventory.getItem(i);
            if (!ingredient.isEmpty() && ingredient.getItem() instanceof NeuralInterfaceItem) {
                NeuralInterfaceItem.copyUpgradeData(ingredient, result);
                break;
            }
        }
        return result;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.NEURAL_UPGRADE_SHAPED.get();
    }

    public static final class Serializer implements RecipeSerializer<NeuralUpgradeShapedRecipe> {
        private static final ShapedRecipe.Serializer DELEGATE = new ShapedRecipe.Serializer();

        @Override
        public NeuralUpgradeShapedRecipe fromJson(ResourceLocation id, JsonObject json) {
            return new NeuralUpgradeShapedRecipe(DELEGATE.fromJson(id, json));
        }

        @Override
        public NeuralUpgradeShapedRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buf) {
            return new NeuralUpgradeShapedRecipe(DELEGATE.fromNetwork(id, buf));
        }

        @Override
        public void toNetwork(FriendlyByteBuf buf, NeuralUpgradeShapedRecipe recipe) {
            DELEGATE.toNetwork(buf, recipe);
        }
    }
}
