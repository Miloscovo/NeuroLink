package com.neurolink.item;

import com.neurolink.logic.KeybindLabelFormatter;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.RemoteInteractBindings;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/**
 * Base class for neural interface chips defining tier and bandwidth cost.
 */
public class NeuralChipItem extends Item {
    private final NeuralChipType chipType;

    public NeuralChipItem(NeuralChipType chipType, Properties settings) {
        super(settings.stacksTo(1));
        this.chipType = chipType;
    }

    public NeuralChipType getChipType() {
        return chipType;
    }

    public int getTier() {
        return chipType.tier();
    }

    public int getBandwidthCost() {
        return chipType.bandwidthCost();
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level world, List<Component> tooltip, TooltipFlag context) {
        ChatFormatting tierColor = getTier() >= 3
                ? ChatFormatting.GOLD
                : (getTier() == 2 ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.AQUA);
        tooltip.add(Component.translatable("tooltip.neurolink.chip_meta", getTier(), getBandwidthCost())
                .withStyle(tierColor));
        String keyLabel = KeybindLabelFormatter.getActiveAbilityKeyLabel();
        String sneakAbilityCombo = KeybindLabelFormatter.getSneakAbilityComboLabel();
        String sneakUseCombo = KeybindLabelFormatter.getSneakUseComboLabel();
        Component desc = switch (chipType) {
            case REMOTE_PULL, PROJECTILE_TRACKING ->
                    Component.translatable("tooltip.neurolink." + chipType.id(), keyLabel);
            case LIGHT_LINK, ASSAULT_HIJACK ->
                    Component.translatable("tooltip.neurolink." + chipType.id(), sneakAbilityCombo);
            case REMOTE_WORK ->
                    Component.translatable("tooltip.neurolink." + chipType.id(), sneakAbilityCombo, keyLabel);
            case REMOTE_INTERACT ->
                    Component.translatable("tooltip.neurolink." + chipType.id(), keyLabel, sneakUseCombo);
            case DANGER_WARNING ->
                    Component.translatable("tooltip.neurolink." + chipType.id());
            case CONSCIOUSNESS_STEALTH ->
                    Component.translatable("tooltip.neurolink." + chipType.id(),
                            KeybindLabelFormatter.getConsciousnessStealthKeyLabel());
        };
        tooltip.add(desc.copy().withStyle(ChatFormatting.GRAY));

        if (chipType == NeuralChipType.REMOTE_INTERACT) {
            List<RemoteInteractBindings.BoundTarget> bindings = RemoteInteractBindings.readBindings(stack);
            if (!bindings.isEmpty()) {
                tooltip.add(Component.translatable(
                        "tooltip.neurolink.remote_interact_bound_header",
                        bindings.size(),
                        RemoteInteractBindings.getMaxBindings()
                ).withStyle(ChatFormatting.AQUA));
                for (RemoteInteractBindings.BoundTarget target : bindings) {
                    ResourceLocation blockId = ResourceLocation.tryParse(target.blockId());
                    Block block = blockId != null ? BuiltInRegistries.BLOCK.get(blockId) : null;
                    Component blockName = block != null ? block.getName() : Component.literal(target.blockId());
                    Component label = target.hasCustomName()
                            ? Component.literal(target.customName() + " [").append(blockName).append("]")
                            : blockName;
                    tooltip.add(Component.literal(" - ")
                            .append(label)
                            .append(String.format(" (%d, %d, %d)",
                                    target.pos().getX(), target.pos().getY(), target.pos().getZ()))
                            .withStyle(ChatFormatting.DARK_AQUA));
                }
            }
        }
    }
}
