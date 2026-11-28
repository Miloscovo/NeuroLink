package com.neurolink.client.screen;

import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralEnergyRules;
import com.neurolink.screen.NeuralInterfaceScreenHandler;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.Text;

/**
 * NeuroLink deep-cyan and amethyst styled configuration screen for the Neural Interface slot and 6 chip slots.
 */
public class NeuralInterfaceScreen extends HandledScreen<NeuralInterfaceScreenHandler> {
    public NeuralInterfaceScreen(NeuralInterfaceScreenHandler handler, PlayerInventory inventory, Text title) {
        super(handler, inventory, title);
        this.backgroundWidth = 176;
        this.backgroundHeight = 166;
        this.titleY = 5;
        this.playerInventoryTitleY = 72;
    }

    @Override
    protected void drawBackground(DrawContext context, float delta, int mouseX, int mouseY) {
        int x = (this.width - this.backgroundWidth) / 2;
        int y = (this.height - this.backgroundHeight) / 2;

        // Outer frame & dark neural backdrop
        context.fill(x - 2, y - 2, x + backgroundWidth + 2, y + backgroundHeight + 2, 0xFF14424A);
        context.fill(x, y, x + backgroundWidth, y + backgroundHeight, 0xFF0E171D);
        // Header amethyst accent stripe
        context.fill(x, y, x + backgroundWidth, y + 14, 0xFF1A2933);
        context.fill(x, y + 14, x + backgroundWidth, y + 15, 0xFF8C53B5);

        ItemStack ifaceStack = handler.getEquippedInterfaceStack();
        boolean hasInterface = !ifaceStack.isEmpty() && ifaceStack.getItem() instanceof NeuralInterfaceItem;

        // Draw slot boxes cleanly so no external texture PNG is needed
        for (int i = 0; i < handler.slots.size(); i++) {
            Slot slot = handler.slots.get(i);
            int sx = x + slot.x - 1;
            int sy = y + slot.y - 1;
            boolean isChipSlot = i >= NeuralInterfaceScreenHandler.CHIP_SLOT_START && i < NeuralInterfaceScreenHandler.CHIP_SLOT_END;
            boolean isTopSlot = i == NeuralInterfaceScreenHandler.INTERFACE_SLOT_INDEX;

            int border = isTopSlot ? 0xFF9C5CD1 : (isChipSlot ? (hasInterface ? 0xFF288B8C : 0xFF2B2F36) : 0xFF2B3E47);
            int fill = isChipSlot && !hasInterface ? 0xFF13161A : 0xFF19242B;
            context.fill(sx, sy, sx + 18, sy + 18, border);
            context.fill(sx + 1, sy + 1, sx + 17, sy + 17, fill);
        }

        // Bandwidth & tier status readout above chip rack + right-hand battery bar
        if (hasInterface) {
            NeuralInterfaceItem iface = (NeuralInterfaceItem) ifaceStack.getItem();
            int used = NeuralInterfaceItem.getUsedBandwidth(ifaceStack);
            int max = iface.getMaxBandwidth();
            Text bwText = Text.translatable("gui.neurolink.bandwidth", iface.getTier(), used, max);
            context.drawText(this.textRenderer, bwText, x + 35, y + 40, 0xFF5CE1E6, false);

            int energy = NeuralInterfaceItem.getEnergy(ifaceStack);
            int maxEnergy = iface.getMaxEnergy();
            int barX = x + 104;
            int barY = y + 30;
            int barW = 62;
            int energyColor = NeuralEnergyRules.computeEnergyColorArgb(energy, maxEnergy);
            Text energyText = Text.translatable("gui.neurolink.energy", energy, maxEnergy);
            context.drawText(this.textRenderer, energyText, barX, y + 20, energyColor, false);
            context.fill(barX, barY, barX + barW, barY + 5, 0xFF19242B);
            int fillW = Math.round(barW * NeuralEnergyRules.computeEnergyRatio(energy, maxEnergy));
            context.fill(barX, barY, barX + fillW, barY + 5, energyColor);
        } else {
            Text hint = Text.translatable("gui.neurolink.insert_interface_hint");
            context.drawText(this.textRenderer, hint, x + 35, y + 40, 0xFF7D8590, false);
        }
    }

    @Override
    protected void drawForeground(DrawContext context, int mouseX, int mouseY) {
        context.drawText(this.textRenderer, this.title, this.titleX, this.titleY, 0xFFE6C8FF, false);
        context.drawText(this.textRenderer, this.playerInventoryTitle, this.playerInventoryTitleX, this.playerInventoryTitleY, 0xFF8AA8B3, false);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context);
        super.render(context, mouseX, mouseY, delta);
        this.drawMouseoverTooltip(context, mouseX, mouseY);
    }
}
