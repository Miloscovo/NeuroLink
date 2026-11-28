package com.neurolink.item;

import com.neurolink.logic.NeuralChipType;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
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
        tooltip.add(Text.translatable("tooltip.neurolink." + chipType.id())
                .formatted(Formatting.GRAY));
    }
}
