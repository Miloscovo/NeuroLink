package com.neurolink.block;

import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralEnergyRules;
import com.neurolink.logic.RemoteInteractManager;
import com.neurolink.registry.ModBlocks;
import com.neurolink.screen.NeuralChargerScreenHandler;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventories;
import net.minecraft.inventory.SidedInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.screen.NamedScreenHandlerFactory;
import net.minecraft.screen.PropertyDelegate;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * Block entity for the Neural Charger:
 * - Slot 0: Neural Interface to recharge (hopper insert top, extract bottom only when full)
 * - Slot 1: Redstone / Amethyst fuel (hopper insert sides)
 * - Internal 2,000 NL buffer charging the slotted interface at 1 NL/tick (20 NL/s)
 */
public class NeuralChargerBlockEntity extends BlockEntity implements NamedScreenHandlerFactory, SidedInventory {
    public static final int SLOT_INTERFACE = 0;
    public static final int SLOT_FUEL = 1;
    public static final int INVENTORY_SIZE = 2;

    private static final int[] TOP_SLOTS = {SLOT_INTERFACE};
    private static final int[] SIDE_SLOTS = {SLOT_FUEL};
    private static final int[] BOTTOM_SLOTS = {SLOT_INTERFACE};

    private final DefaultedList<ItemStack> items = DefaultedList.ofSize(INVENTORY_SIZE, ItemStack.EMPTY);
    private int energyBuffer = 0;
    private int lastComparatorOutput = 0;

    private final PropertyDelegate propertyDelegate = new PropertyDelegate() {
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
        public int size() {
            return 8;
        }
    };

    public NeuralChargerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.CHARGER_BLOCK_ENTITY, pos, state);
    }

    public static void tick(World world, BlockPos pos, BlockState state, NeuralChargerBlockEntity be) {
        if (world.isClient) {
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
                fuelStack.decrement(1);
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
                    world.playSound(null, pos, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
                            SoundCategory.BLOCKS, 0.55f, 1.55f);
                }
            }
        }

        if (state.getBlock() instanceof NeuralChargerBlock && state.get(NeuralChargerBlock.CHARGING) != chargingNow) {
            world.setBlockState(pos, state.with(NeuralChargerBlock.CHARGING, chargingNow), Block.NOTIFY_ALL);
        }

        if (chargingNow && world instanceof ServerWorld sw && sw.getTime() % 10 == 0) {
            sw.spawnParticles(ParticleTypes.ELECTRIC_SPARK,
                    pos.getX() + 0.5, pos.getY() + 0.72, pos.getZ() + 0.5,
                    2, 0.16, 0.08, 0.16, 0.01);
        }

        int comparator = be.getComparatorOutput();
        if (comparator != be.lastComparatorOutput) {
            be.lastComparatorOutput = comparator;
            world.updateComparators(pos, state.getBlock());
        }

        if (dirty) {
            be.markDirty();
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
    public Text getDisplayName() {
        return Text.translatable("gui.neurolink.charger.title");
    }

    @Nullable
    @Override
    public ScreenHandler createMenu(int syncId, PlayerInventory playerInventory, PlayerEntity player) {
        return new NeuralChargerScreenHandler(syncId, playerInventory, this, propertyDelegate);
    }

    public ItemStack getDockedInterfaceStack() {
        return items.get(SLOT_INTERFACE);
    }

    private void syncClientState() {
        if (world != null && !world.isClient) {
            BlockState state = getCachedState();
            world.updateListeners(pos, state, state, Block.NOTIFY_LISTENERS);
        }
    }

    @Nullable
    @Override
    public Packet<ClientPlayPacketListener> toUpdatePacket() {
        return BlockEntityUpdateS2CPacket.create(this);
    }

    @Override
    public NbtCompound toInitialChunkDataNbt() {
        return createNbt();
    }

    @Override
    public void readNbt(NbtCompound nbt) {
        super.readNbt(nbt);
        items.clear();
        Inventories.readNbt(nbt, items);
        energyBuffer = NeuralEnergyRules.clampEnergy(nbt.getInt("EnergyBuffer"), NeuralEnergyRules.getChargerMaxBuffer());
        lastComparatorOutput = getComparatorOutput();
    }

    @Override
    protected void writeNbt(NbtCompound nbt) {
        super.writeNbt(nbt);
        Inventories.writeNbt(nbt, items);
        nbt.putInt("EnergyBuffer", energyBuffer);
    }

    @Override
    public int[] getAvailableSlots(Direction side) {
        if (side == Direction.DOWN) {
            return BOTTOM_SLOTS;
        }
        return side == Direction.UP ? TOP_SLOTS : SIDE_SLOTS;
    }

    @Override
    public boolean canInsert(int slot, ItemStack stack, @Nullable Direction dir) {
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
    public boolean canExtract(int slot, ItemStack stack, Direction dir) {
        if (dir != Direction.DOWN || slot != SLOT_INTERFACE) {
            return false;
        }
        return !stack.isEmpty()
                && stack.getItem() instanceof NeuralInterfaceItem
                && NeuralInterfaceItem.getEnergy(stack) >= NeuralInterfaceItem.getMaxEnergy(stack);
    }

    @Override
    public boolean isValid(int slot, ItemStack stack) {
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
    public int size() {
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
    public ItemStack getStack(int slot) {
        return items.get(slot);
    }

    @Override
    public ItemStack removeStack(int slot, int amount) {
        ItemStack result = Inventories.splitStack(items, slot, amount);
        if (!result.isEmpty()) {
            markDirty();
            if (slot == SLOT_INTERFACE) {
                syncClientState();
            }
        }
        return result;
    }

    @Override
    public ItemStack removeStack(int slot) {
        ItemStack result = Inventories.removeStack(items, slot);
        if (!result.isEmpty()) {
            markDirty();
            if (slot == SLOT_INTERFACE) {
                syncClientState();
            }
        }
        return result;
    }

    @Override
    public void setStack(int slot, ItemStack stack) {
        items.set(slot, stack);
        if (slot == SLOT_INTERFACE && stack.getCount() > 1) {
            stack.setCount(1);
        } else if (stack.getCount() > getMaxCountPerStack()) {
            stack.setCount(getMaxCountPerStack());
        }
        markDirty();
        if (slot == SLOT_INTERFACE) {
            syncClientState();
        }
    }

    @Override
    public boolean canPlayerUse(PlayerEntity player) {
        if (world == null || world.getBlockEntity(pos) != this) {
            return false;
        }
        return player.squaredDistanceTo(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64.0
                || RemoteInteractManager.isAuthorizedRemoteSession(player, world, pos);
    }

    @Override
    public void clear() {
        items.clear();
        markDirty();
        syncClientState();
    }
}
