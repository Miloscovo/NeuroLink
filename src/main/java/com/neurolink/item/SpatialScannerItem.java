package com.neurolink.item;

import com.neurolink.logic.KeybindLabelFormatter;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Reusable handheld surveying tool for defining Spatial Imprint bounds in reality
 * (LMB P1, RMB P2 in block/air with mouse-wheel depth tuning, Shift+RMB confirm, Shift+LMB undo).
 */
public class SpatialScannerItem extends Item {
    public SpatialScannerItem(Settings settings) {
        super(settings.maxCount(1));
    }

    @Override
    public void appendTooltip(ItemStack stack, @Nullable World world, List<Text> tooltip, TooltipContext context) {
        tooltip.add(Text.translatable(
                "tooltip.neurolink.spatial_scanner_controls",
                KeybindLabelFormatter.getAttackKeyLabel(),
                KeybindLabelFormatter.getUseKeyLabel(),
                KeybindLabelFormatter.getSneakUseComboLabel()
        ).formatted(Formatting.GRAY));
        tooltip.add(Text.translatable(
                "tooltip.neurolink.spatial_scanner_adjust",
                KeybindLabelFormatter.getSneakAttackComboLabel()
        ).formatted(Formatting.GRAY));
        tooltip.add(Text.translatable(
                "tooltip.neurolink.spatial_scanner_virtual",
                KeybindLabelFormatter.getUseKeyLabel(),
                KeybindLabelFormatter.getSneakUseComboLabel()
        ).formatted(Formatting.GRAY));
        tooltip.add(Text.translatable("tooltip.neurolink.spatial_scanner_req").formatted(Formatting.DARK_AQUA));
    }
}
