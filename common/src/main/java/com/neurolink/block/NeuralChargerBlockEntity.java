package com.neurolink.block;

import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralEnergyRules;
import com.neurolink.logic.RemoteInteractManager;
import com.neurolink.registry.ModBlocks;
import com.neurolink.registry.ModSounds;
import com.neurolink.screen.NeuralChargerScreenHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Block entity for the Neural Charger:
 * - Slot 0: Neural Interface to recharge (hopper insert top, extract bottom only when full)
 * - Slot 1: Redstone / Amethyst fuel (hopper insert sides)
 * - Internal 2,000 NL buffer charging the slotted interface at 1 NL/tick (20 NL/s)
 */
public class NeuralChargerBlockEntity extends BlockEntity implements MenuProvider, WorldlyContainer {
    public static final int SLOT_INTERFACE = 0;
    public static final int SLOT_FUEL = 1;
    public static final int INVENTORY_SIZE = 2;

    private static final int[] TOP_SLOTS = {SLOT_INTERFACE};
    private static final int[] SIDE_SLOTS = {SLOT_FUEL};
    private static final int[] BOTTOM_SLOTS = {SLOT_INTERFACE};

    private final NonNullList<ItemStack> items = NonNullList.withSize(INVENTORY_SIZE, ItemStack.EMPTY);
    private int energyBuffer = 0;
    private int lastComparatorOutput = 0;

    private final ContainerData propertyDelegate = new ContainerData() {
        @Override
        public int get(int index) {
            ItemStack ifaceStack = items.get(SLOT_INTERFACE);
            boolean hasInterface = !ifaceStack.isEmpty() && ifaceStack.getItem() instanceof NeuralInterfaceItem;
            int maxBuffer = NeuralEnergyRules.getChargerMaxBuffer();
            int ifaceEnergy = hasInterface ? NeuralInterfaceItem.getEnergy(ifaceStack) : 0;
            int ifaceMax = hasInterface ? NeuralInterfaceItem.getMaxEnergy(ifaceStack) : 0;
            return switch (index) {
                case 0 -> (energyBuffer >>> 16) & 0xFFFF;
                case 1 -> energyBuffer & 0xFFFF;
                case 2 -> (maxBuffer >>> 16) & 0xFFFF;
                case 3 -> maxBuffer & 0xFFFF;
                case 4 -> (ifaceEnergy >>> 16) & 0xFFFF;
                case 5 -> ifaceEnergy & 0xFFFF;
                case 6 -> (ifaceMax >>> 16) & 0xFFFF;
                case 7 -> ifaceMax & 0xFFFF;
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
            int maxBuffer = NeuralEnergyRules.getChargerMaxBuffer();
            if (index == 0) {
                int combined = ((value & 0xFFFF) << 16) | (energyBuffer & 0xFFFF);
                energyBuffer = NeuralEnergyRules.clampEnergy(combined, maxBuffer);
            } else if (index == 1) {
                int combined = (energyBuffer & 0xFFFF0000) | (value & 0xFFFF);
                energyBuffer = NeuralEnergyRules.clampEnergy(combined, maxBuffer);
            }
        }

        @Override
        public int getCount() {
            return 8;
        }
    };

    public NeuralChargerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.CHARGER_BLOCK_ENTITY.get(), pos, state);
    }

    public static void tick(Level world, BlockPos pos, BlockState state, NeuralChargerBlockEntity be) {
        if (world.isClientSide) {
            return;
        }

        boolean dirty = false;

        int maxBuffer = NeuralEnergyRules.getChargerMaxBuffer();
        if (be.energyBuffer > maxBuffer) {
            be.energyBuffer = maxBuffer;
            dirty = true;
        }

        ItemStack fuelStack = be.items.get(SLOT_FUEL);
        if (!fuelStack.isEmpty()) {
            int fuelValue = NeuralEnergyRules.getFuelEnergyValue(fuelStack.getItem());
            if (NeuralEnergyRules.canAbsorbFuel(be.energyBuffer, maxBuffer, fuelValue)) {
                fuelStack.shrink(1);
                be.energyBuffer += fuelValue;
                dirty = true;
            }
        }

        boolean chargingNow = false;
        boolean syncRenderState = false;
        ItemStack ifaceStack = be.items.get(SLOT_INTERFACE);
        if (!ifaceStack.isEmpty() && ifaceStack.getItem() instanceof NeuralInterfaceItem && be.energyBuffer > 0) {
            boolean hadEnergyBefore = NeuralInterfaceItem.getEnergy(ifaceStack) > 0;
            boolean wasFullBefore = NeuralInterfaceItem.getEnergy(ifaceStack) >= NeuralInterfaceItem.getMaxEnergy(ifaceStack);
            int maxTransfer = Math.min(NeuralEnergyRules.getChargerRatePerTick(), be.energyBuffer);
            int transferred = NeuralInterfaceItem.chargeEnergy(ifaceStack, maxTransfer);
            if (transferred > 0) {
                be.energyBuffer -= transferred;
                chargingNow = true;
                dirty = true;
                int energyAfter = NeuralInterfaceItem.getEnergy(ifaceStack);
                boolean isFullAfter = energyAfter >= NeuralInterfaceItem.getMaxEnergy(ifaceStack);
                if ((!hadEnergyBefore && energyAfter > 0) || (!wasFullBefore && isFullAfter)) {
                    syncRenderState = true;
                }
                if (isFullAfter) {
                    world.playSound(null, pos, ModSounds.CHARGER_FULL.get(),
                            SoundSource.BLOCKS, 0.55f, 1.55f);
                }
            }
        }

        if (state.getBlock() instanceof NeuralChargerBlock && state.getValue(NeuralChargerBlock.CHARGING) != chargingNow) {
            world.setBlock(pos, state.setValue(NeuralChargerBlock.CHARGING, chargingNow), Block.UPDATE_ALL);
        }

        if (chargingNow && world instanceof ServerLevel sw && sw.getGameTime() % 10 == 0) {
            sw.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                    pos.getX() + 0.5, pos.getY() + 0.72, pos.getZ() + 0.5,
                    2, 0.16, 0.08, 0.16, 0.01);
        }

        int comparator = be.getComparatorOutput();
        if (comparator != be.lastComparatorOutput) {
            be.lastComparatorOutput = comparator;
            world.updateNeighbourForOutputSignal(pos, state.getBlock());
        }

        if (dirty) {
            be.setChanged();
        }
        if (syncRenderState) {
            be.syncClientState();
        }
    }

    public int getComparatorOutput() {
        ItemStack ifaceStack = items.get(SLOT_INTERFACE);
        boolean hasInterface = !ifaceStack.isEmpty() && ifaceStack.getItem() instanceof NeuralInterfaceItem;
        return NeuralEnergyRules.computeComparatorOutput(
                hasInterface,
                hasInterface ? NeuralInterfaceItem.getEnergy(ifaceStack) : 0,
                hasInterface ? NeuralInterfaceItem.getMaxEnergy(ifaceStack) : 0,
                energyBuffer,
                NeuralEnergyRules.getChargerMaxBuffer()
        );
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("gui.neurolink.charger.title");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int syncId, Inventory playerInventory, Player player) {
        return new NeuralChargerScreenHandler(syncId, playerInventory, this, propertyDelegate);
    }

    public ItemStack getDockedInterfaceStack() {
        return items.get(SLOT_INTERFACE);
    }

    private void syncClientState() {
        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    public void load(CompoundTag nbt) {
        super.load(nbt);
        items.clear();
        ContainerHelper.loadAllItems(nbt, items);
        energyBuffer = NeuralEnergyRules.clampEnergy(nbt.getInt("EnergyBuffer"), NeuralEnergyRules.getChargerMaxBuffer());
        lastComparatorOutput = getComparatorOutput();
    }

    @Override
    protected void saveAdditional(CompoundTag nbt) {
        super.saveAdditional(nbt);
        ContainerHelper.saveAllItems(nbt, items);
        nbt.putInt("EnergyBuffer", energyBuffer);
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        if (side == Direction.DOWN) {
            return BOTTOM_SLOTS;
        }
        return side == Direction.UP ? TOP_SLOTS : SIDE_SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction dir) {
        if (dir == Direction.DOWN) {
            return false;
        }
        if (slot == SLOT_INTERFACE) {
            return (dir == null || dir == Direction.UP)
                    && items.get(SLOT_INTERFACE).isEmpty()
                    && !stack.isEmpty()
                    && stack.getItem() instanceof NeuralInterfaceItem;
        }
        if (slot == SLOT_FUEL) {
            return (dir == null || dir != Direction.UP)
                    && !stack.isEmpty()
                    && NeuralEnergyRules.getFuelEnergyValue(stack.getItem()) > 0;
        }
        return false;
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction dir) {
        if (dir != Direction.DOWN || slot != SLOT_INTERFACE) {
            return false;
        }
        return !stack.isEmpty()
                && stack.getItem() instanceof NeuralInterfaceItem
                && NeuralInterfaceItem.getEnergy(stack) >= NeuralInterfaceItem.getMaxEnergy(stack);
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        return switch (slot) {
            case SLOT_INTERFACE -> stack.getItem() instanceof NeuralInterfaceItem;
            case SLOT_FUEL -> NeuralEnergyRules.getFuelEnergyValue(stack.getItem()) > 0;
            default -> false;
        };
    }

    @Override
    public int getContainerSize() {
        return INVENTORY_SIZE;
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack stack : items) {
            if (!stack.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return items.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack result = ContainerHelper.removeItem(items, slot, amount);
        if (!result.isEmpty()) {
            setChanged();
            if (slot == SLOT_INTERFACE) {
                syncClientState();
            }
        }
        return result;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        ItemStack result = ContainerHelper.takeItem(items, slot);
        if (!result.isEmpty()) {
            setChanged();
            if (slot == SLOT_INTERFACE) {
                syncClientState();
            }
        }
        return result;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        items.set(slot, stack);
        if (slot == SLOT_INTERFACE && stack.getCount() > 1) {
            stack.setCount(1);
        } else if (stack.getCount() > getMaxStackSize()) {
            stack.setCount(getMaxStackSize());
        }
        setChanged();
        if (slot == SLOT_INTERFACE) {
            syncClientState();
        }
    }

    @Override
    public boolean stillValid(Player player) {
        if (level == null || level.getBlockEntity(worldPosition) != this) {
            return false;
        }
        return player.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) <= 64.0
                || RemoteInteractManager.isAuthorizedRemoteSession(player, level, worldPosition);
    }

    @Override
    public void clearContent() {
        items.clear();
        setChanged();
        syncClientState();
    }
}
