package com.neurolink.screen;

import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralInterfaceSpec;
import java.util.function.Supplier;
import net.minecraft.core.NonNullList;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Dynamic 6-slot chip inventory proxy bound directly to the NBT of the neural interface
 * currently sitting in the top equipment slot.
 */
public class NeuralChipRackInventory implements Container {
    private final NonNullList<ItemStack> stacks = NonNullList.withSize(NeuralInterfaceSpec.CHIP_RACK_SIZE, ItemStack.EMPTY);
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
            NonNullList<ItemStack> loaded = NeuralInterfaceItem.readChips(interfaceStack);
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
    public int getContainerSize() {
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
    public ItemStack getItem(int slot) {
        return slot >= 0 && slot < stacks.size() ? stacks.get(slot) : ItemStack.EMPTY;
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        if (slot < 0 || slot >= stacks.size() || stacks.get(slot).isEmpty() || amount <= 0) {
            return ItemStack.EMPTY;
        }
        ItemStack removed = stacks.get(slot).split(amount);
        if (!removed.isEmpty()) {
            setChanged();
        }
        return removed;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        if (slot < 0 || slot >= stacks.size() || stacks.get(slot).isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack prev = stacks.get(slot);
        stacks.set(slot, ItemStack.EMPTY);
        setChanged();
        return prev;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (slot < 0 || slot >= stacks.size()) {
            return;
        }
        stacks.set(slot, stack);
        if (!stack.isEmpty() && stack.getCount() > getMaxStackSize()) {
            stack.setCount(getMaxStackSize());
        }
        setChanged();
    }

    @Override
    public int getMaxStackSize() {
        return 1;
    }

    @Override
    public void setChanged() {
        flushToInterface();
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }

    @Override
    public void clearContent() {
        for (int i = 0; i < stacks.size(); i++) {
            stacks.set(i, ItemStack.EMPTY);
        }
        setChanged();
    }
}
