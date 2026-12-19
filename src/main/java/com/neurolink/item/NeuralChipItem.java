package com.neurolink.item;

import com.neurolink.logic.KeybindLabelFormatter;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.RemoteInteractBindings;
import com.neurolink.logic.SpatialImprintRules;
import net.minecraft.block.Block;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Base class for neural interface chips defining tier and bandwidth cost.
 */
public class NeuralChipItem extends Item {
    private final NeuralChipType chipType;

    public NeuralChipItem(NeuralChipType chipType, Settings settings) {
        super(settings.maxCount(1));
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
    public void appendTooltip(ItemStack stack, @Nullable World world, List<Text> tooltip, TooltipContext context) {
        Formatting tierColor = getTier() >= 3
                ? Formatting.GOLD
                : (getTier() == 2 ? Formatting.LIGHT_PURPLE : Formatting.AQUA);
        tooltip.add(Text.translatable("tooltip.neurolink.chip_meta", getTier(), getBandwidthCost())
                .formatted(tierColor));
        String keyLabel = KeybindLabelFormatter.getActiveAbilityKeyLabel();
        String sneakAbilityCombo = KeybindLabelFormatter.getSneakAbilityComboLabel();
        String sneakUseCombo = KeybindLabelFormatter.getSneakUseComboLabel();
        String diveKeyLabel = KeybindLabelFormatter.getNeuralDiveKeyLabel();
        String attackKeyLabel = KeybindLabelFormatter.getAttackKeyLabel();
        String useKeyLabel = KeybindLabelFormatter.getUseKeyLabel();
        Text desc = switch (chipType) {
            case REMOTE_PULL, PROJECTILE_TRACKING ->
                    Text.translatable("tooltip.neurolink." + chipType.id(), keyLabel);
            case LIGHT_LINK, ASSAULT_HIJACK ->
                    Text.translatable("tooltip.neurolink." + chipType.id(), sneakAbilityCombo);
            case REMOTE_WORK ->
                    Text.translatable("tooltip.neurolink." + chipType.id(), sneakAbilityCombo, keyLabel);
            case REMOTE_INTERACT ->
                    Text.translatable("tooltip.neurolink." + chipType.id(), keyLabel, sneakUseCombo);
            case NEURAL_DIVE ->
                    Text.translatable("tooltip.neurolink." + chipType.id(), diveKeyLabel);
            case SPATIAL_IMPRINT ->
                    Text.translatable("tooltip.neurolink." + chipType.id(), attackKeyLabel, useKeyLabel, sneakUseCombo);
            case DANGER_WARNING ->
                    Text.translatable("tooltip.neurolink." + chipType.id());
        };
        tooltip.add(desc.copy().formatted(Formatting.GRAY));

        if (chipType == NeuralChipType.SPATIAL_IMPRINT && stack.hasNbt()) {
            NbtCompound nbt = stack.getNbt();
            if (nbt != null && nbt.getInt(SpatialImprintRules.NBT_IMPRINT_BLOCKS) > 0) {
                int w = nbt.getInt(SpatialImprintRules.NBT_IMPRINT_WIDTH);
                int h = nbt.getInt(SpatialImprintRules.NBT_IMPRINT_HEIGHT);
                int d = nbt.getInt(SpatialImprintRules.NBT_IMPRINT_DEPTH);
                int blocks = nbt.getInt(SpatialImprintRules.NBT_IMPRINT_BLOCKS);
                String dim = nbt.getString(SpatialImprintRules.NBT_IMPRINT_DIM);
                tooltip.add(Text.translatable("tooltip.neurolink.spatial_imprint_summary", w, h, d, blocks)
                        .formatted(Formatting.AQUA));
                if (!dim.isEmpty()) {
                    tooltip.add(Text.translatable("tooltip.neurolink.spatial_imprint_dim", dim)
                            .formatted(Formatting.DARK_AQUA));
                }
            } else {
                tooltip.add(Text.translatable("tooltip.neurolink.spatial_imprint_empty")
                        .formatted(Formatting.DARK_GRAY));
            }
        } else if (chipType == NeuralChipType.SPATIAL_IMPRINT) {
            tooltip.add(Text.translatable("tooltip.neurolink.spatial_imprint_empty")
                    .formatted(Formatting.DARK_GRAY));
        }

        if (chipType == NeuralChipType.REMOTE_INTERACT) {
            List<RemoteInteractBindings.BoundTarget> bindings = RemoteInteractBindings.readBindings(stack);
            if (!bindings.isEmpty()) {
                tooltip.add(Text.translatable(
                        "tooltip.neurolink.remote_interact_bound_header",
                        bindings.size(),
                        RemoteInteractBindings.getMaxBindings()
                ).formatted(Formatting.AQUA));
                for (RemoteInteractBindings.BoundTarget target : bindings) {
                    Identifier blockId = Identifier.tryParse(target.blockId());
                    Block block = blockId != null ? Registries.BLOCK.get(blockId) : null;
                    Text blockName = block != null ? block.getName() : Text.literal(target.blockId());
                    Text label = target.hasCustomName()
                            ? Text.literal(target.customName() + " [").append(blockName).append("]")
                            : blockName;
                    tooltip.add(Text.literal(" - ")
                            .append(label)
                            .append(String.format(" (%d, %d, %d)",
                                    target.pos().getX(), target.pos().getY(), target.pos().getZ()))
                            .formatted(Formatting.DARK_AQUA));
                }
            }
        }
    }
}
