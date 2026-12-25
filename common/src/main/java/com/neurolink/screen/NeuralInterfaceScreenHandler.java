package com.neurolink.screen;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.item.NeuralChipItem;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralInterfaceSpec;
import com.neurolink.registry.ModScreenHandlers;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Integrated neural interface configuration screen handler:
 * - Slot 0: dedicated Neural Interface slot backed by PlayerNeuralComponent
 * - Slots 1..6: dynamic 6-slot chip rack backed by Slot 0's ItemStack NBT
 * - Slots 7..42: player main inventory & hotbar
 */
public class NeuralInterfaceScreenHandler extends AbstractContainerMenu {
    public static final int INTERFACE_SLOT_INDEX = 0;
    public static final int CHIP_SLOT_START = 1;
    public static final int CHIP_SLOT_END = 7;
    public static final int PLAYER_INV_START = 7;
    public static final int PLAYER_INV_END = 43;

    private static Consumer<ServerPlayer> equipmentChangeListener = player -> {};

    private final Player player;
    private final PlayerNeuralComponent component;
    private final InterfaceSlotInventory interfaceInventory;
    private final NeuralChipRackInventory chipRackInventory;

    public static void setEquipmentChangeListener(Consumer<ServerPlayer> listener) {
        equipmentChangeListener = listener == null ? player -> {} : listener;
    }

    public NeuralInterfaceScreenHandler(int syncId, Inventory playerInventory) {
        this(syncId, playerInventory, playerInventory.player);
    }

    public NeuralInterfaceScreenHandler(int syncId, Inventory playerInventory, Player player) {
        super(ModScreenHandlers.NEURAL_INTERFACE.get(), syncId);
        this.player = player;
        this.component = ModComponents.getPlayerNeural(player);
        this.interfaceInventory = new InterfaceSlotInventory();
        this.chipRackInventory = new NeuralChipRackInventory(
                () -> interfaceInventory.getItem(0),
                this::onEquipmentOrChipsMutated
        );

        // Top slot (0): Neural Interface slot
        this.addSlot(new Slot(interfaceInventory, 0, 80, 18) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return !stack.isEmpty() && stack.getItem() instanceof NeuralInterfaceItem;
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }

            @Override
            public void setChanged() {
                super.setChanged();
                chipRackInventory.reloadFromInterface(this.getItem());
                onEquipmentOrChipsMutated();
                broadcastChanges();
            }
        });

        // Bottom 6 slots (1..6): Dynamic NBT-backed chip rack
        for (int i = 0; i < NeuralInterfaceSpec.CHIP_RACK_SIZE; i++) {
            final int rackIndex = i;
            this.addSlot(new Slot(chipRackInventory, rackIndex, 35 + i * 18, 52) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return NeuralInterfaceItem.canInstallChip(interfaceInventory.getItem(0), rackIndex, stack);
                }

                @Override
                public boolean mayPickup(Player playerEntity) {
                    return !interfaceInventory.getItem(0).isEmpty();
                }

                @Override
                public int getMaxStackSize() {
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

        this.chipRackInventory.reloadFromInterface(this.interfaceInventory.getItem(0));
    }

    public ItemStack getEquippedInterfaceStack() {
        return interfaceInventory.getItem(0);
    }

    public void reloadChipsFromComponent() {
        this.chipRackInventory.reloadFromInterface(this.interfaceInventory.getItem(0));
    }

    private void onEquipmentOrChipsMutated() {
        if (!player.level().isClientSide) {
            component.sync();
            if (player instanceof ServerPlayer serverPlayer) {
                equipmentChangeListener.accept(serverPlayer);
            }
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        Slot sourceSlot = this.slots.get(slotIndex);
        if (!sourceSlot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack sourceStack = sourceSlot.getItem();
        ItemStack originalCopy = sourceStack.copy();

        if (slotIndex == INTERFACE_SLOT_INDEX) {
            if (!this.moveItemStackTo(sourceStack, PLAYER_INV_START, PLAYER_INV_END, true)) {
                return ItemStack.EMPTY;
            }
            chipRackInventory.reloadFromInterface(interfaceInventory.getItem(0));
            onEquipmentOrChipsMutated();
        } else if (slotIndex >= CHIP_SLOT_START && slotIndex < CHIP_SLOT_END) {
            if (!this.moveItemStackTo(sourceStack, PLAYER_INV_START, PLAYER_INV_END, true)) {
                return ItemStack.EMPTY;
            }
        } else {
            // Moving from player inventory into interface or chip rack
            if (sourceStack.getItem() instanceof NeuralInterfaceItem) {
                Slot topSlot = this.slots.get(INTERFACE_SLOT_INDEX);
                if (!topSlot.hasItem() && topSlot.mayPlace(sourceStack)) {
                    ItemStack single = sourceStack.split(1);
                    topSlot.setByPlayer(single);
                    topSlot.setChanged();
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
            sourceSlot.setByPlayer(ItemStack.EMPTY);
        } else {
            sourceSlot.setChanged();
        }
        sourceSlot.onTake(player, sourceStack);
        broadcastChanges();
        return originalCopy;
    }

    private boolean tryMoveSingleChipToRack(ItemStack sourceStack) {
        for (int i = CHIP_SLOT_START; i < CHIP_SLOT_END; i++) {
            Slot chipSlot = this.slots.get(i);
            if (!chipSlot.hasItem() && chipSlot.mayPlace(sourceStack)) {
                ItemStack single = sourceStack.split(1);
                chipSlot.setByPlayer(single);
                chipSlot.setChanged();
                return true;
            }
        }
        return false;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        // Chips live inside the NeuralInterfaceItem NBT in PlayerNeuralComponent; never drop rack slots.
    }

    private final class InterfaceSlotInventory implements Container {
        @Override
        public int getContainerSize() {
            return 1;
        }

        @Override
        public boolean isEmpty() {
            return component.getEquippedInterface().isEmpty();
        }

        @Override
        public ItemStack getItem(int slot) {
            return slot == 0 ? component.getEquippedInterface() : ItemStack.EMPTY;
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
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
        public ItemStack removeItemNoUpdate(int slot) {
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
        public void setItem(int slot, ItemStack stack) {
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
        public int getMaxStackSize() {
            return 1;
        }

        @Override
        public void setChanged() {
            chipRackInventory.reloadFromInterface(component.getEquippedInterface());
            onEquipmentOrChipsMutated();
        }

        @Override
        public boolean stillValid(Player playerEntity) {
            return true;
        }

        @Override
        public void clearContent() {
            component.setEquippedInterface(ItemStack.EMPTY);
            chipRackInventory.reloadFromInterface(ItemStack.EMPTY);
            onEquipmentOrChipsMutated();
        }
    }
}
