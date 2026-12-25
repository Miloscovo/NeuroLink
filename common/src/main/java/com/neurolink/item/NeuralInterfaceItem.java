package com.neurolink.item;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.KeybindLabelFormatter;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.NeuralEnergyRules;
import com.neurolink.logic.NeuralInterfaceSpec;
import com.neurolink.logic.NeuralProjectionManager;
import com.neurolink.logic.RemoteInteractManager;
import com.neurolink.registry.ModSounds;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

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

    public NeuralInterfaceItem(int tier, int maxBandwidth, int baseRange, Properties settings) {
        super(settings.stacksTo(1));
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
    public InteractionResultHolder<ItemStack> use(Level world, Player user, InteractionHand hand) {
        ItemStack held = user.getItemInHand(hand);
        if (world.isClientSide) {
            return InteractionResultHolder.success(held);
        }

        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(user);
        if (comp.isConsciousnessDetached()) {
            return InteractionResultHolder.fail(held);
        }

        ItemStack previous = comp.getEquippedInterface().copy();
        ItemStack toEquip = held.copy();
        toEquip.setCount(1);

        comp.setEquippedInterface(toEquip);
        user.setItemInHand(hand, previous);
        if (user instanceof ServerPlayer serverPlayer) {
            NeuralProjectionManager.onEquipmentChanged(serverPlayer);
            RemoteInteractManager.onEquipmentChanged(serverPlayer);
        }

        world.playSound(
                null,
                user.blockPosition(),
                ModSounds.INTERFACE_EQUIP.get(),
                SoundSource.PLAYERS,
                0.9f,
                tier >= 2 ? 1.25f : 1.0f
        );
        user.displayClientMessage(Component.translatable("message.neurolink.equipped_interface", toEquip.getHoverName()), true);
        return InteractionResultHolder.consume(user.getItemInHand(hand));
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return getEnergy(stack) < getMaxEnergy();
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return NeuralEnergyRules.computeItemBarStep(getEnergy(stack), getMaxEnergy());
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return NeuralEnergyRules.computeEnergyColorRgb(getEnergy(stack), getMaxEnergy());
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level world, List<Component> tooltip, TooltipFlag context) {
        int resolvedMaxEnergy = getMaxEnergy();
        int resolvedBaseRange = getBaseRange();
        int usedBw = getUsedBandwidth(stack);
        int energy = getEnergy(stack);
        float ratio = NeuralEnergyRules.computeEnergyRatio(energy, resolvedMaxEnergy);
        ChatFormatting energyColor = ratio < NeuralEnergyRules.CRITICAL_ENERGY_RATIO
                ? ChatFormatting.RED
                : (ratio < NeuralEnergyRules.LOW_ENERGY_RATIO ? ChatFormatting.GOLD : ChatFormatting.AQUA);

        tooltip.add(Component.translatable("tooltip.neurolink.interface_tier", tier, usedBw, maxBandwidth)
                .withStyle(tier >= 3 ? ChatFormatting.GOLD : (tier == 2 ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.DARK_AQUA)));
        tooltip.add(Component.translatable("tooltip.neurolink.interface_energy", energy, resolvedMaxEnergy)
                .withStyle(energyColor));
        tooltip.add(Component.translatable("tooltip.neurolink.interface_range", resolvedBaseRange)
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(
                "tooltip.neurolink.builtin_open_gui",
                KeybindLabelFormatter.getUseKeyLabel(),
                KeybindLabelFormatter.getOpenGuiKeyLabel()
        ).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(
                "tooltip.neurolink.builtin_vital_scan",
                KeybindLabelFormatter.getActiveAbilityKeyLabel()
        ).withStyle(ChatFormatting.DARK_AQUA));

        List<ItemStack> installed = getInstalledChipStacks(stack);
        if (installed.isEmpty()) {
            tooltip.add(Component.translatable("tooltip.neurolink.chips_none").withStyle(ChatFormatting.DARK_GRAY));
        } else {
            tooltip.add(Component.translatable("tooltip.neurolink.chips_header").withStyle(ChatFormatting.AQUA));
            for (ItemStack chip : installed) {
                tooltip.add(Component.literal(" - ").append(chip.getHoverName()).withStyle(ChatFormatting.GRAY));
            }
        }
    }

    public static NonNullList<ItemStack> readChips(ItemStack interfaceStack) {
        NonNullList<ItemStack> list = NonNullList.withSize(NeuralInterfaceSpec.CHIP_RACK_SIZE, ItemStack.EMPTY);
        if (interfaceStack.isEmpty() || !(interfaceStack.getItem() instanceof NeuralInterfaceItem)) {
            return list;
        }
        CompoundTag root = interfaceStack.getTag();
        if (root != null && root.contains(CHIPS_NBT_KEY, Tag.TAG_COMPOUND)) {
            ContainerHelper.loadAllItems(root.getCompound(CHIPS_NBT_KEY), list);
        }
        return list;
    }

    public static void writeChips(ItemStack interfaceStack, NonNullList<ItemStack> chips) {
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
            interfaceStack.removeTagKey(CHIPS_NBT_KEY);
            return;
        }
        CompoundTag sub = new CompoundTag();
        ContainerHelper.saveAllItems(sub, chips, true);
        interfaceStack.addTagElement(CHIPS_NBT_KEY, sub);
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
        NonNullList<ItemStack> stacks = readChips(interfaceStack);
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
        CompoundTag root = interfaceStack.getTag();
        if (root == null || !root.contains(ENERGY_NBT_KEY, Tag.TAG_INT)) {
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
            interfaceStack.removeTagKey(ENERGY_NBT_KEY);
        } else {
            interfaceStack.getOrCreateTag().putInt(ENERGY_NBT_KEY, clamped);
        }
    }

    public static boolean hasEnergy(ItemStack interfaceStack, int amount) {
        if (amount <= 0) {
            return !interfaceStack.isEmpty() && interfaceStack.getItem() instanceof NeuralInterfaceItem;
        }
        return getEnergy(interfaceStack) >= amount;
    }

    public static boolean tryConsumeEnergy(Player player, PlayerNeuralComponent comp, int amount) {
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

        if (source.hasTag()) {
            CompoundTag copied = source.getTag().copy();
            copied.remove(CHIPS_NBT_KEY);
            copied.remove(ENERGY_NBT_KEY);
            if (!copied.isEmpty()) {
                target.setTag(copied);
            }
        }

        NonNullList<ItemStack> chips = readChips(source);
        writeChips(target, chips);

        int preservedEnergy = NeuralEnergyRules.computeUpgradedEnergy(
                getEnergy(source),
                srcIface.getMaxEnergy(),
                dstIface.getMaxEnergy()
        );
        setEnergy(target, preservedEnergy);
    }
}
