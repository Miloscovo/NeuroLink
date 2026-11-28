package com.neurolink.screen;

import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralInterfaceSpec;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.util.collection.DefaultedList;

import java.util.function.Supplier;

/**
 * Dynamic 6-slot chip inventory proxy bound directly to the NBT of the neural interface
 * currently sitting in the top equipment slot.
 */
public class NeuralChipRackInventory implements Inventory {
    private final DefaultedList<ItemStack> stacks = DefaultedList.ofSize(NeuralInterfaceSpec.CHIP_RACK_SIZE, ItemStack.EMPTY);
    private final Supplier<ItemStack> interfaceSupplier;
    private final Runnable onRackMutated;
    private boolean reloading = false;

    public NeuralChipRackInventory(Supplier<ItemStack> interfaceSupplier, Runnable onRackMutated) {
        this.interfaceSupplier = interfaceSupplier;
        this.onRackMutated = onRackMutated;
    }

    public void reloadFromInterface(ItemStack interfaceStack) {
        reloading = true;
        try {
            DefaultedList<ItemStack> loaded = NeuralInterfaceItem.readChips(interfaceStack);
            for (int i = 0; i < stacks.size(); i++) {
                stacks.set(i, loaded.get(i));
            }
        } finally {
            reloading = false;
        }
    }

    private void flushToInterface() {
        if (reloading) {
            return;
        }
        ItemStack currentInterface = interfaceSupplier.get();
        if (!currentInterface.isEmpty() && currentInterface.getItem() instanceof NeuralInterfaceItem) {
            NeuralInterfaceItem.writeChips(currentInterface, stacks);
            onRackMutated.run();
        }
    }

    @Override
    public int size() {
        return stacks.size();
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack stack : stacks) {
            if (!stack.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getStack(int slot) {
        return slot >= 0 && slot < stacks.size() ? stacks.get(slot) : ItemStack.EMPTY;
    }

    @Override
    public ItemStack removeStack(int slot, int amount) {
        if (slot < 0 || slot >= stacks.size() || stacks.get(slot).isEmpty() || amount <= 0) {
            return ItemStack.EMPTY;
        }
        ItemStack removed = stacks.get(slot).split(amount);
        if (!removed.isEmpty()) {
            markDirty();
        }
        return removed;
    }

    @Override
    public ItemStack removeStack(int slot) {
        if (slot < 0 || slot >= stacks.size() || stacks.get(slot).isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack prev = stacks.get(slot);
        stacks.set(slot, ItemStack.EMPTY);
        markDirty();
        return prev;
    }

    @Override
    public void setStack(int slot, ItemStack stack) {
        if (slot < 0 || slot >= stacks.size()) {
            return;
        }
        stacks.set(slot, stack);
        if (!stack.isEmpty() && stack.getCount() > getMaxCountPerStack()) {
            stack.setCount(getMaxCountPerStack());
        }
        markDirty();
    }

    @Override
    public int getMaxCountPerStack() {
        return 1;
    }

    @Override
    public void markDirty() {
        flushToInterface();
    }

    @Override
    public boolean canPlayerUse(PlayerEntity player) {
        return true;
    }

    @Override
    public void clear() {
        for (int i = 0; i < stacks.size(); i++) {
            stacks.set(i, ItemStack.EMPTY);
        }
        markDirty();
    }
}
