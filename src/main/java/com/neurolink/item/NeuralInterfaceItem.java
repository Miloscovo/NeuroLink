package com.neurolink.item;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.KeybindLabelFormatter;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.NeuralEnergyRules;
import com.neurolink.logic.NeuralInterfaceSpec;
import com.neurolink.logic.NeuralProjectionManager;
import com.neurolink.logic.RemoteInteractManager;
import com.neurolink.logic.VirtualSpaceManager;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.inventory.Inventories;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Neural interface equipment item stored in the player's dedicated CCA slot.
 * Never extends ArmorItem so all helmets remain fully compatible.
 */
public class NeuralInterfaceItem extends Item {
    public static final String CHIPS_NBT_KEY = "NeuroLinkChips";
    public static final String ENERGY_NBT_KEY = "NeuroLinkEnergy";

    private final int tier;
    private final int maxBandwidth;
    private final int baseRange;
    private final int maxEnergy;

    public NeuralInterfaceItem(int tier, int maxBandwidth, int baseRange, Settings settings) {
        super(settings.maxCount(1));
        this.tier = tier;
        this.maxBandwidth = maxBandwidth;
        this.baseRange = baseRange;
        this.maxEnergy = NeuralEnergyRules.getMaxEnergyForTier(tier);
    }

    public int getTier() {
        return tier;
    }

    public int getMaxBandwidth() {
        return maxBandwidth;
    }

    public int getBaseRange() {
        return NeuralEnergyRules.getSignalRadiusForTier(tier);
    }

    public int getMaxEnergy() {
        return NeuralEnergyRules.getMaxEnergyForTier(tier);
    }

    public boolean supportsProjection() {
        return tier >= 2;
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack held = user.getStackInHand(hand);
        if (world.isClient) {
            return TypedActionResult.success(held);
        }

        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(user);
        if (comp.isProjecting() || comp.isDivingVirtualSpace()) {
            return TypedActionResult.fail(held);
        }

        ItemStack previous = comp.getEquippedInterface().copy();
        ItemStack toEquip = held.copy();
        toEquip.setCount(1);

        comp.setEquippedInterface(toEquip);
        user.setStackInHand(hand, previous);
        if (user instanceof ServerPlayerEntity serverPlayer) {
            NeuralProjectionManager.onEquipmentChanged(serverPlayer);
            VirtualSpaceManager.onEquipmentChanged(serverPlayer);
            RemoteInteractManager.onEquipmentChanged(serverPlayer);
        }

        world.playSound(
                null,
                user.getBlockPos(),
                SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
                SoundCategory.PLAYERS,
                0.9f,
                tier >= 2 ? 1.25f : 1.0f
        );
        user.sendMessage(Text.translatable("message.neurolink.equipped_interface", toEquip.getName()), true);
        return TypedActionResult.consume(user.getStackInHand(hand));
    }

    @Override
    public boolean isItemBarVisible(ItemStack stack) {
        return getEnergy(stack) < getMaxEnergy();
    }

    @Override
    public int getItemBarStep(ItemStack stack) {
        return NeuralEnergyRules.computeItemBarStep(getEnergy(stack), getMaxEnergy());
    }

    @Override
    public int getItemBarColor(ItemStack stack) {
        return NeuralEnergyRules.computeEnergyColorRgb(getEnergy(stack), getMaxEnergy());
    }

    @Override
    public void appendTooltip(ItemStack stack, @Nullable World world, List<Text> tooltip, TooltipContext context) {
        int resolvedMaxEnergy = getMaxEnergy();
        int resolvedBaseRange = getBaseRange();
        int usedBw = getUsedBandwidth(stack);
        int energy = getEnergy(stack);
        float ratio = NeuralEnergyRules.computeEnergyRatio(energy, resolvedMaxEnergy);
        Formatting energyColor = ratio < NeuralEnergyRules.CRITICAL_ENERGY_RATIO
                ? Formatting.RED
                : (ratio < NeuralEnergyRules.LOW_ENERGY_RATIO ? Formatting.GOLD : Formatting.AQUA);

        tooltip.add(Text.translatable("tooltip.neurolink.interface_tier", tier, usedBw, maxBandwidth)
                .formatted(tier >= 3 ? Formatting.GOLD : (tier == 2 ? Formatting.LIGHT_PURPLE : Formatting.DARK_AQUA)));
        tooltip.add(Text.translatable("tooltip.neurolink.interface_energy", energy, resolvedMaxEnergy)
                .formatted(energyColor));
        tooltip.add(Text.translatable("tooltip.neurolink.interface_range", resolvedBaseRange)
                .formatted(Formatting.GRAY));
        tooltip.add(Text.translatable(
                "tooltip.neurolink.builtin_open_gui",
                KeybindLabelFormatter.getUseKeyLabel(),
                KeybindLabelFormatter.getOpenGuiKeyLabel()
        ).formatted(Formatting.GRAY));
        tooltip.add(Text.translatable(
                "tooltip.neurolink.builtin_vital_scan",
                KeybindLabelFormatter.getActiveAbilityKeyLabel()
        ).formatted(Formatting.DARK_AQUA));

        List<ItemStack> installed = getInstalledChipStacks(stack);
        if (installed.isEmpty()) {
            tooltip.add(Text.translatable("tooltip.neurolink.chips_none").formatted(Formatting.DARK_GRAY));
        } else {
            tooltip.add(Text.translatable("tooltip.neurolink.chips_header").formatted(Formatting.AQUA));
            for (ItemStack chip : installed) {
                tooltip.add(Text.literal(" - ").append(chip.getName()).formatted(Formatting.GRAY));
            }
        }
    }

    public static DefaultedList<ItemStack> readChips(ItemStack interfaceStack) {
        DefaultedList<ItemStack> list = DefaultedList.ofSize(NeuralInterfaceSpec.CHIP_RACK_SIZE, ItemStack.EMPTY);
        if (interfaceStack.isEmpty() || !(interfaceStack.getItem() instanceof NeuralInterfaceItem)) {
            return list;
        }
        NbtCompound root = interfaceStack.getNbt();
        if (root != null && root.contains(CHIPS_NBT_KEY, NbtElement.COMPOUND_TYPE)) {
            Inventories.readNbt(root.getCompound(CHIPS_NBT_KEY), list);
        }
        return list;
    }

    public static void writeChips(ItemStack interfaceStack, DefaultedList<ItemStack> chips) {
        if (interfaceStack.isEmpty() || !(interfaceStack.getItem() instanceof NeuralInterfaceItem)) {
            return;
        }
        boolean anyPresent = false;
        for (ItemStack chip : chips) {
            if (!chip.isEmpty()) {
                anyPresent = true;
                break;
            }
        }
        if (!anyPresent) {
            interfaceStack.removeSubNbt(CHIPS_NBT_KEY);
            return;
        }
        NbtCompound sub = new NbtCompound();
        Inventories.writeNbt(sub, chips, true);
        interfaceStack.setSubNbt(CHIPS_NBT_KEY, sub);
    }

    public static List<ItemStack> getInstalledChipStacks(ItemStack interfaceStack) {
        List<ItemStack> result = new ArrayList<>();
        for (ItemStack chip : readChips(interfaceStack)) {
            if (!chip.isEmpty()) {
                result.add(chip);
            }
        }
        return result;
    }

    public static List<NeuralChipType> getInstalledChipTypes(ItemStack interfaceStack) {
        DefaultedList<ItemStack> stacks = readChips(interfaceStack);
        List<NeuralChipType> types = new ArrayList<>(NeuralInterfaceSpec.CHIP_RACK_SIZE);
        for (ItemStack stack : stacks) {
            if (!stack.isEmpty() && stack.getItem() instanceof NeuralChipItem chipItem) {
                types.add(chipItem.getChipType());
            } else {
                types.add(null);
            }
        }
        return types;
    }

    public static boolean hasChip(ItemStack interfaceStack, NeuralChipType chipType) {
        if (interfaceStack.isEmpty() || !(interfaceStack.getItem() instanceof NeuralInterfaceItem iface)) {
            return false;
        }
        if (chipType.tier() > iface.getTier()) {
            return false;
        }
        for (NeuralChipType installed : getInstalledChipTypes(interfaceStack)) {
            if (installed == chipType) {
                return true;
            }
        }
        return false;
    }

    public static int getUsedBandwidth(ItemStack interfaceStack) {
        return NeuralInterfaceSpec.calculateUsedBandwidth(getInstalledChipTypes(interfaceStack));
    }

    public static boolean canInstallChip(ItemStack interfaceStack, int slotIndex, ItemStack candidateChip) {
        if (interfaceStack.isEmpty() || !(interfaceStack.getItem() instanceof NeuralInterfaceItem iface)) {
            return false;
        }
        if (candidateChip.isEmpty() || !(candidateChip.getItem() instanceof NeuralChipItem chipItem)) {
            return false;
        }
        return NeuralInterfaceSpec.canInstallChip(
                iface.getTier(),
                iface.getMaxBandwidth(),
                getInstalledChipTypes(interfaceStack),
                slotIndex,
                chipItem.getChipType()
        );
    }

    public static int getEnergy(ItemStack interfaceStack) {
        if (interfaceStack.isEmpty() || !(interfaceStack.getItem() instanceof NeuralInterfaceItem iface)) {
            return 0;
        }
        NbtCompound root = interfaceStack.getNbt();
        if (root == null || !root.contains(ENERGY_NBT_KEY, NbtElement.INT_TYPE)) {
            return iface.getMaxEnergy();
        }
        return NeuralEnergyRules.clampEnergy(root.getInt(ENERGY_NBT_KEY), iface.getMaxEnergy());
    }

    public static int getMaxEnergy(ItemStack interfaceStack) {
        if (interfaceStack.isEmpty() || !(interfaceStack.getItem() instanceof NeuralInterfaceItem iface)) {
            return 0;
        }
        return iface.getMaxEnergy();
    }

    public static void setEnergy(ItemStack interfaceStack, int energy) {
        if (interfaceStack.isEmpty() || !(interfaceStack.getItem() instanceof NeuralInterfaceItem iface)) {
            return;
        }
        int clamped = NeuralEnergyRules.clampEnergy(energy, iface.getMaxEnergy());
        if (clamped >= iface.getMaxEnergy()) {
            interfaceStack.removeSubNbt(ENERGY_NBT_KEY);
        } else {
            interfaceStack.getOrCreateNbt().putInt(ENERGY_NBT_KEY, clamped);
        }
    }

    public static boolean hasEnergy(ItemStack interfaceStack, int amount) {
        if (amount <= 0) {
            return !interfaceStack.isEmpty() && interfaceStack.getItem() instanceof NeuralInterfaceItem;
        }
        return getEnergy(interfaceStack) >= amount;
    }

    public static boolean tryConsumeEnergy(PlayerEntity player, PlayerNeuralComponent comp, int amount) {
        if (player == null || comp == null || amount < 0) {
            return false;
        }
        if (player.isCreative()) {
            return true;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (equipped.isEmpty() || !(equipped.getItem() instanceof NeuralInterfaceItem)) {
            return false;
        }
        int current = getEnergy(equipped);
        if (current < amount) {
            return false;
        }
        if (amount > 0) {
            setEnergy(equipped, current - amount);
            comp.sync();
        }
        return true;
    }

    public static int chargeEnergy(ItemStack interfaceStack, int maxTransfer) {
        if (maxTransfer <= 0 || interfaceStack.isEmpty() || !(interfaceStack.getItem() instanceof NeuralInterfaceItem iface)) {
            return 0;
        }
        int current = getEnergy(interfaceStack);
        int missing = iface.getMaxEnergy() - current;
        if (missing <= 0) {
            return 0;
        }
        int transferred = Math.min(maxTransfer, missing);
        setEnergy(interfaceStack, current + transferred);
        return transferred;
    }

    /**
     * Preserves installed chips, stored NL energy, and benign item metadata (e.g. custom name) when upgrading tiers.
     */
    public static void copyUpgradeData(ItemStack source, ItemStack target) {
        if (source == null || source.isEmpty() || target == null || target.isEmpty()) {
            return;
        }
        if (!(source.getItem() instanceof NeuralInterfaceItem srcIface)
                || !(target.getItem() instanceof NeuralInterfaceItem dstIface)) {
            return;
        }

        if (source.hasNbt()) {
            NbtCompound copied = source.getNbt().copy();
            copied.remove(CHIPS_NBT_KEY);
            copied.remove(ENERGY_NBT_KEY);
            if (!copied.isEmpty()) {
                target.setNbt(copied);
            }
        }

        DefaultedList<ItemStack> chips = readChips(source);
        writeChips(target, chips);

        int preservedEnergy = NeuralEnergyRules.computeUpgradedEnergy(
                getEnergy(source),
                srcIface.getMaxEnergy(),
                dstIface.getMaxEnergy()
        );
        setEnergy(target, preservedEnergy);
    }
}
