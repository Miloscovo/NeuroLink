package com.neurolink.screen;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.item.NeuralChipItem;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralInterfaceSpec;
import com.neurolink.registry.ModScreenHandlers;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.function.Consumer;

/**
 * Integrated neural interface configuration screen handler:
 * - Slot 0: dedicated Neural Interface slot backed by PlayerNeuralComponent
 * - Slots 1..6: dynamic 6-slot chip rack backed by Slot 0's ItemStack NBT
 * - Slots 7..42: player main inventory & hotbar
 */
public class NeuralInterfaceScreenHandler extends ScreenHandler {
    public static final int INTERFACE_SLOT_INDEX = 0;
    public static final int CHIP_SLOT_START = 1;
    public static final int CHIP_SLOT_END = 7;
    public static final int PLAYER_INV_START = 7;
    public static final int PLAYER_INV_END = 43;

    private static Consumer<ServerPlayerEntity> equipmentChangeListener = player -> {};

    private final PlayerEntity player;
    private final PlayerNeuralComponent component;
    private final InterfaceSlotInventory interfaceInventory;
    private final NeuralChipRackInventory chipRackInventory;

    public static void setEquipmentChangeListener(Consumer<ServerPlayerEntity> listener) {
        equipmentChangeListener = listener == null ? player -> {} : listener;
    }

    public NeuralInterfaceScreenHandler(int syncId, PlayerInventory playerInventory) {
        this(syncId, playerInventory, playerInventory.player);
    }

    public NeuralInterfaceScreenHandler(int syncId, PlayerInventory playerInventory, PlayerEntity player) {
        super(ModScreenHandlers.NEURAL_INTERFACE, syncId);
        this.player = player;
        this.component = ModComponents.PLAYER_NEURAL.get(player);
        this.interfaceInventory = new InterfaceSlotInventory();
        this.chipRackInventory = new NeuralChipRackInventory(
                () -> interfaceInventory.getStack(0),
                this::onEquipmentOrChipsMutated
        );

        // Top slot (0): Neural Interface slot
        this.addSlot(new Slot(interfaceInventory, 0, 80, 18) {
            @Override
            public boolean canInsert(ItemStack stack) {
                return !stack.isEmpty() && stack.getItem() instanceof NeuralInterfaceItem;
            }

            @Override
            public int getMaxItemCount() {
                return 1;
            }

            @Override
            public void markDirty() {
                super.markDirty();
                chipRackInventory.reloadFromInterface(this.getStack());
                onEquipmentOrChipsMutated();
                sendContentUpdates();
            }
        });

        // Bottom 6 slots (1..6): Dynamic NBT-backed chip rack
        for (int i = 0; i < NeuralInterfaceSpec.CHIP_RACK_SIZE; i++) {
            final int rackIndex = i;
            this.addSlot(new Slot(chipRackInventory, rackIndex, 35 + i * 18, 52) {
                @Override
                public boolean canInsert(ItemStack stack) {
                    return NeuralInterfaceItem.canInstallChip(interfaceInventory.getStack(0), rackIndex, stack);
                }

                @Override
                public boolean canTakeItems(PlayerEntity playerEntity) {
                    return !interfaceInventory.getStack(0).isEmpty();
                }

                @Override
                public int getMaxItemCount() {
                    return 1;
                }
            });
        }

        // Player inventory (3x9)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9, 8 + col * 18, 84 + row * 18));
            }
        }

        // Player hotbar (1x9)
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInventory, col, 8 + col * 18, 142));
        }

        this.chipRackInventory.reloadFromInterface(this.interfaceInventory.getStack(0));
    }

    public ItemStack getEquippedInterfaceStack() {
        return interfaceInventory.getStack(0);
    }

    public void reloadChipsFromComponent() {
        this.chipRackInventory.reloadFromInterface(this.interfaceInventory.getStack(0));
    }

    private void onEquipmentOrChipsMutated() {
        if (!player.getWorld().isClient) {
            component.sync();
            if (player instanceof ServerPlayerEntity serverPlayer) {
                equipmentChangeListener.accept(serverPlayer);
            }
        }
    }

    @Override
    public boolean canUse(PlayerEntity player) {
        return true;
    }

    @Override
    public ItemStack quickMove(PlayerEntity player, int slotIndex) {
        Slot sourceSlot = this.slots.get(slotIndex);
        if (!sourceSlot.hasStack()) {
            return ItemStack.EMPTY;
        }
        ItemStack sourceStack = sourceSlot.getStack();
        ItemStack originalCopy = sourceStack.copy();

        if (slotIndex == INTERFACE_SLOT_INDEX) {
            if (!this.insertItem(sourceStack, PLAYER_INV_START, PLAYER_INV_END, true)) {
                return ItemStack.EMPTY;
            }
            chipRackInventory.reloadFromInterface(interfaceInventory.getStack(0));
            onEquipmentOrChipsMutated();
        } else if (slotIndex >= CHIP_SLOT_START && slotIndex < CHIP_SLOT_END) {
            if (!this.insertItem(sourceStack, PLAYER_INV_START, PLAYER_INV_END, true)) {
                return ItemStack.EMPTY;
            }
        } else {
            // Moving from player inventory into interface or chip rack
            if (sourceStack.getItem() instanceof NeuralInterfaceItem) {
                Slot topSlot = this.slots.get(INTERFACE_SLOT_INDEX);
                if (!topSlot.hasStack() && topSlot.canInsert(sourceStack)) {
                    ItemStack single = sourceStack.split(1);
                    topSlot.setStack(single);
                    topSlot.markDirty();
                } else {
                    return ItemStack.EMPTY;
                }
            } else if (sourceStack.getItem() instanceof NeuralChipItem) {
                if (!tryMoveSingleChipToRack(sourceStack)) {
                    return ItemStack.EMPTY;
                }
            } else {
                return ItemStack.EMPTY;
            }
        }

        if (sourceStack.isEmpty()) {
            sourceSlot.setStack(ItemStack.EMPTY);
        } else {
            sourceSlot.markDirty();
        }
        sourceSlot.onTakeItem(player, sourceStack);
        sendContentUpdates();
        return originalCopy;
    }

    private boolean tryMoveSingleChipToRack(ItemStack sourceStack) {
        for (int i = CHIP_SLOT_START; i < CHIP_SLOT_END; i++) {
            Slot chipSlot = this.slots.get(i);
            if (!chipSlot.hasStack() && chipSlot.canInsert(sourceStack)) {
                ItemStack single = sourceStack.split(1);
                chipSlot.setStack(single);
                chipSlot.markDirty();
                return true;
            }
        }
        return false;
    }

    @Override
    public void onClosed(PlayerEntity player) {
        super.onClosed(player);
        // Chips live inside the NeuralInterfaceItem NBT in PlayerNeuralComponent; never drop rack slots.
    }

    private final class InterfaceSlotInventory implements Inventory {
        @Override
        public int size() {
            return 1;
        }

        @Override
        public boolean isEmpty() {
            return component.getEquippedInterface().isEmpty();
        }

        @Override
        public ItemStack getStack(int slot) {
            return slot == 0 ? component.getEquippedInterface() : ItemStack.EMPTY;
        }

        @Override
        public ItemStack removeStack(int slot, int amount) {
            if (slot != 0 || amount <= 0 || component.getEquippedInterface().isEmpty()) {
                return ItemStack.EMPTY;
            }
            ItemStack current = component.getEquippedInterface().copy();
            ItemStack split = current.split(amount);
            component.setEquippedInterface(current.isEmpty() ? ItemStack.EMPTY : current);
            chipRackInventory.reloadFromInterface(component.getEquippedInterface());
            onEquipmentOrChipsMutated();
            return split;
        }

        @Override
        public ItemStack removeStack(int slot) {
            if (slot != 0 || component.getEquippedInterface().isEmpty()) {
                return ItemStack.EMPTY;
            }
            ItemStack prev = component.getEquippedInterface().copy();
            component.setEquippedInterface(ItemStack.EMPTY);
            chipRackInventory.reloadFromInterface(ItemStack.EMPTY);
            onEquipmentOrChipsMutated();
            return prev;
        }

        @Override
        public void setStack(int slot, ItemStack stack) {
            if (slot != 0) {
                return;
            }
            ItemStack sanitized = stack == null ? ItemStack.EMPTY : stack;
            if (!sanitized.isEmpty() && sanitized.getCount() > 1) {
                sanitized.setCount(1);
            }
            component.setEquippedInterface(sanitized);
            chipRackInventory.reloadFromInterface(sanitized);
            onEquipmentOrChipsMutated();
        }

        @Override
        public int getMaxCountPerStack() {
            return 1;
        }

        @Override
        public void markDirty() {
            chipRackInventory.reloadFromInterface(component.getEquippedInterface());
            onEquipmentOrChipsMutated();
        }

        @Override
        public boolean canPlayerUse(PlayerEntity playerEntity) {
            return true;
        }

        @Override
        public void clear() {
            component.setEquippedInterface(ItemStack.EMPTY);
            chipRackInventory.reloadFromInterface(ItemStack.EMPTY);
            onEquipmentOrChipsMutated();
        }
    }
}
