package com.neurolink.client.screen;

import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.screen.NeuralInterfaceScreenHandler;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * NeuroLink deep-cyan and amethyst styled configuration screen for the Neural Interface slot and 6 chip slots.
 */
public class NeuralInterfaceScreen extends AbstractContainerScreen<NeuralInterfaceScreenHandler> {
    public NeuralInterfaceScreen(NeuralInterfaceScreenHandler handler, Inventory inventory, Component title) {
        super(handler, inventory, title);
        this.imageWidth = 176;
        this.imageHeight = 166;
        this.titleLabelY = 5;
        this.inventoryLabelY = 72;
    }

    @Override
    protected void renderBg(GuiGraphics context, float delta, int mouseX, int mouseY) {
        int x = (this.width - this.imageWidth) / 2;
        int y = (this.height - this.imageHeight) / 2;

        // Outer frame & dark neural backdrop
        context.fill(x - 2, y - 2, x + imageWidth + 2, y + imageHeight + 2, 0xFF14424A);
        context.fill(x, y, x + imageWidth, y + imageHeight, 0xFF0E171D);
        // Header amethyst accent stripe
        context.fill(x, y, x + imageWidth, y + 14, 0xFF1A2933);
        context.fill(x, y + 14, x + imageWidth, y + 15, 0xFF8C53B5);

        ItemStack ifaceStack = menu.getEquippedInterfaceStack();
        boolean hasInterface = !ifaceStack.isEmpty() && ifaceStack.getItem() instanceof NeuralInterfaceItem;

        // Draw slot boxes cleanly so no external texture PNG is needed
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot slot = menu.slots.get(i);
            int sx = x + slot.x - 1;
            int sy = y + slot.y - 1;
            boolean isChipSlot = i >= NeuralInterfaceScreenHandler.CHIP_SLOT_START && i < NeuralInterfaceScreenHandler.CHIP_SLOT_END;
            boolean isTopSlot = i == NeuralInterfaceScreenHandler.INTERFACE_SLOT_INDEX;

            int border = isTopSlot ? 0xFF9C5CD1 : (isChipSlot ? (hasInterface ? 0xFF288B8C : 0xFF2B2F36) : 0xFF2B3E47);
            int fill = isChipSlot && !hasInterface ? 0xFF13161A : 0xFF19242B;
            context.fill(sx, sy, sx + 18, sy + 18, border);
            context.fill(sx + 1, sy + 1, sx + 17, sy + 17, fill);
        }

        // Bandwidth & tier status readout centered cleanly above the chip rack
        if (hasInterface) {
            NeuralInterfaceItem iface = (NeuralInterfaceItem) ifaceStack.getItem();
            int used = NeuralInterfaceItem.getUsedBandwidth(ifaceStack);
            int max = iface.getMaxBandwidth();
            Component bwText = Component.translatable("gui.neurolink.bandwidth", iface.getTier(), used, max);
            drawCenteredStatusText(context, x, bwText, y + 40, 0xFF5CE1E6);
        } else {
            Component hint = Component.translatable("gui.neurolink.insert_interface_hint");
            drawCenteredStatusText(context, x, hint, y + 40, 0xFF7D8590);
        }
    }

    private void drawCenteredStatusText(GuiGraphics context, int panelLeftX, Component text, int y, int color) {
        int textX = panelLeftX + (this.imageWidth - this.font.width(text)) / 2;
        context.drawString(this.font, text, textX, y, color, false);
    }

    @Override
    protected void renderLabels(GuiGraphics context, int mouseX, int mouseY) {
        context.drawString(this.font, this.title, this.titleLabelX, this.titleLabelY, 0xFFE6C8FF, false);
        context.drawString(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, 0xFF8AA8B3, false);
    }

    @Override
    public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context);
        super.render(context, mouseX, mouseY, delta);
        this.renderTooltip(context, mouseX, mouseY);
    }
}
