package com.neurolink.screen;

import com.neurolink.block.NeuralChargerBlockEntity;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralEnergyRules;
import com.neurolink.registry.ModScreenHandlers;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ArrayPropertyDelegate;
import net.minecraft.screen.PropertyDelegate;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;

/**
 * Furnace-style 2-slot ScreenHandler for the Neural Charger block:
 * - Slot 0: Neural Interface to charge (max 1)
 * - Slot 1: Fuel slot (redstone dust, redstone block, amethyst shard)
 * - Slots 2..37: Player inventory and hotbar
 */
public class NeuralChargerScreenHandler extends ScreenHandler {
    public static final int SLOT_INTERFACE = NeuralChargerBlockEntity.SLOT_INTERFACE;
    public static final int SLOT_FUEL = NeuralChargerBlockEntity.SLOT_FUEL;
    public static final int PLAYER_INV_START = 2;
    public static final int PLAYER_INV_END = 38;

    private final Inventory inventory;
    private final PropertyDelegate properties;

    public NeuralChargerScreenHandler(int syncId, PlayerInventory playerInventory) {
        this(syncId, playerInventory, new SimpleInventory(NeuralChargerBlockEntity.INVENTORY_SIZE), new ArrayPropertyDelegate(4));
    }

    public NeuralChargerScreenHandler(
            int syncId,
            PlayerInventory playerInventory,
            Inventory inventory,
            PropertyDelegate properties
    ) {
        super(ModScreenHandlers.NEURAL_CHARGER, syncId);
        checkSize(inventory, NeuralChargerBlockEntity.INVENTORY_SIZE);
        checkDataCount(properties, 4);
        this.inventory = inventory;
        this.properties = properties;
        inventory.onOpen(playerInventory.player);
        addProperties(properties);

        // Slot 0: Interface slot
        addSlot(new Slot(inventory, SLOT_INTERFACE, 80, 18) {
            @Override
            public boolean canInsert(ItemStack stack) {
                return !stack.isEmpty() && stack.getItem() instanceof NeuralInterfaceItem;
            }

            @Override
            public int getMaxItemCount() {
                return 1;
            }
        });

        // Slot 1: Fuel slot
        addSlot(new Slot(inventory, SLOT_FUEL, 80, 52) {
            @Override
            public boolean canInsert(ItemStack stack) {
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
        return properties.get(0);
    }

    public int getMaxBufferEnergy() {
        return Math.max(1, properties.get(1));
    }

    public int getInterfaceEnergy() {
        return properties.get(2);
    }

    public int getInterfaceMaxEnergy() {
        return properties.get(3);
    }

    public ItemStack getInterfaceStack() {
        return inventory.getStack(SLOT_INTERFACE);
    }

    public boolean isActivelyCharging() {
        int itemMax = getInterfaceMaxEnergy();
        return itemMax > 0 && getInterfaceEnergy() < itemMax && getBufferEnergy() > 0;
    }

    @Override
    public boolean canUse(PlayerEntity player) {
        return inventory.canPlayerUse(player);
    }

    @Override
    public ItemStack quickMove(PlayerEntity player, int slotIndex) {
        Slot slot = slots.get(slotIndex);
        if (!slot.hasStack()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getStack();
        ItemStack original = stack.copy();

        if (slotIndex < PLAYER_INV_START) {
            if (!insertItem(stack, PLAYER_INV_START, PLAYER_INV_END, true)) {
                return ItemStack.EMPTY;
            }
        } else if (stack.getItem() instanceof NeuralInterfaceItem) {
            if (!insertItem(stack, SLOT_INTERFACE, SLOT_INTERFACE + 1, false)) {
                return ItemStack.EMPTY;
            }
        } else if (NeuralEnergyRules.getFuelEnergyValue(stack.getItem()) > 0) {
            if (!insertItem(stack, SLOT_FUEL, SLOT_FUEL + 1, false)) {
                return ItemStack.EMPTY;
            }
        } else {
            return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) {
            slot.setStack(ItemStack.EMPTY);
        } else {
            slot.markDirty();
        }
        return original;
    }

    @Override
    public void onClosed(PlayerEntity player) {
        super.onClosed(player);
        inventory.onClose(player);
    }
}
