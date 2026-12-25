package com.neurolink.screen;

import com.neurolink.block.NeuralChargerBlockEntity;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralEnergyRules;
import com.neurolink.registry.ModScreenHandlers;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Furnace-style 2-slot ScreenHandler for the Neural Charger block:
 * - Slot 0: Neural Interface to charge (max 1)
 * - Slot 1: Fuel slot (redstone dust, redstone block, amethyst shard)
 * - Slots 2..37: Player inventory and hotbar
 */
public class NeuralChargerScreenHandler extends AbstractContainerMenu {
    public static final int SLOT_INTERFACE = NeuralChargerBlockEntity.SLOT_INTERFACE;
    public static final int SLOT_FUEL = NeuralChargerBlockEntity.SLOT_FUEL;
    public static final int PLAYER_INV_START = 2;
    public static final int PLAYER_INV_END = 38;

    private final Container inventory;
    private final ContainerData properties;

    public NeuralChargerScreenHandler(int syncId, Inventory playerInventory) {
        this(syncId, playerInventory, new SimpleContainer(NeuralChargerBlockEntity.INVENTORY_SIZE), new SimpleContainerData(8));
    }

    public NeuralChargerScreenHandler(
            int syncId,
            Inventory playerInventory,
            Container inventory,
            ContainerData properties
    ) {
        super(ModScreenHandlers.NEURAL_CHARGER.get(), syncId);
        checkContainerSize(inventory, NeuralChargerBlockEntity.INVENTORY_SIZE);
        checkContainerDataCount(properties, 8);
        this.inventory = inventory;
        this.properties = properties;
        inventory.startOpen(playerInventory.player);
        addDataSlots(properties);

        // Slot 0: Interface slot
        addSlot(new Slot(inventory, SLOT_INTERFACE, 80, 18) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return !stack.isEmpty() && stack.getItem() instanceof NeuralInterfaceItem;
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });

        // Slot 1: Fuel slot
        addSlot(new Slot(inventory, SLOT_FUEL, 80, 52) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return !stack.isEmpty() && NeuralEnergyRules.getFuelEnergyValue(stack.getItem()) > 0;
            }
        });

        // Player inventory (3x9)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInventory, col + row * 9 + 9, 8 + col * 18, 84 + row * 18));
            }
        }

        // Player hotbar
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(playerInventory, col, 8 + col * 18, 142));
        }
    }

    public int getBufferEnergy() {
        return unpackInt(0, 1);
    }

    public int getMaxBufferEnergy() {
        return Math.max(1, unpackInt(2, 3));
    }

    public int getInterfaceEnergy() {
        return unpackInt(4, 5);
    }

    public int getInterfaceMaxEnergy() {
        return unpackInt(6, 7);
    }

    private int unpackInt(int highIndex, int lowIndex) {
        int hi = properties.get(highIndex) & 0xFFFF;
        int lo = properties.get(lowIndex) & 0xFFFF;
        return (hi << 16) | lo;
    }

    public ItemStack getInterfaceStack() {
        return inventory.getItem(SLOT_INTERFACE);
    }

    public boolean isActivelyCharging() {
        int itemMax = getInterfaceMaxEnergy();
        return itemMax > 0 && getInterfaceEnergy() < itemMax && getBufferEnergy() > 0;
    }

    @Override
    public boolean stillValid(Player player) {
        return inventory.stillValid(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        Slot slot = slots.get(slotIndex);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();

        if (slotIndex < PLAYER_INV_START) {
            if (!moveItemStackTo(stack, PLAYER_INV_START, PLAYER_INV_END, true)) {
                return ItemStack.EMPTY;
            }
        } else if (stack.getItem() instanceof NeuralInterfaceItem) {
            if (!moveItemStackTo(stack, SLOT_INTERFACE, SLOT_INTERFACE + 1, false)) {
                return ItemStack.EMPTY;
            }
        } else if (NeuralEnergyRules.getFuelEnergyValue(stack.getItem()) > 0) {
            if (!moveItemStackTo(stack, SLOT_FUEL, SLOT_FUEL + 1, false)) {
                return ItemStack.EMPTY;
            }
        } else {
            return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        inventory.stopOpen(player);
    }
}
