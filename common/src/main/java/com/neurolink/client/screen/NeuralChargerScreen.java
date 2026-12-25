package com.neurolink.client.screen;

import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralEnergyRules;
import com.neurolink.screen.NeuralChargerScreenHandler;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Clean deep-cyan and amethyst UI for the Neural Charger block:
 * displays internal buffer energy, slotted Neural Interface energy bar, and fuel status.
 */
public class NeuralChargerScreen extends AbstractContainerScreen<NeuralChargerScreenHandler> {
    public NeuralChargerScreen(NeuralChargerScreenHandler handler, Inventory inventory, Component title) {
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

        // Draw slot boxes
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot slot = menu.slots.get(i);
            int sx = x + slot.x - 1;
            int sy = y + slot.y - 1;
            int border = i == NeuralChargerScreenHandler.SLOT_INTERFACE
                    ? 0xFF9C5CD1
                    : (i == NeuralChargerScreenHandler.SLOT_FUEL ? 0xFFC86D44 : 0xFF2B3E47);
            context.fill(sx, sy, sx + 18, sy + 18, border);
            context.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0xFF19242B);
        }

        // Left vertical buffer energy bar
        int bufX = x + 36;
        int bufY = y + 20;
        int bufW = 10;
        int bufH = 48;
        context.fill(bufX - 1, bufY - 1, bufX + bufW + 1, bufY + bufH + 1, 0xFF288B8C);
        context.fill(bufX, bufY, bufX + bufW, bufY + bufH, 0xFF121C22);

        int bufEnergy = menu.getBufferEnergy();
        int bufMax = menu.getMaxBufferEnergy();
        float bufRatio = NeuralEnergyRules.computeEnergyRatio(bufEnergy, bufMax);
        int bufFill = Math.round(bufH * bufRatio);
        if (bufFill > 0) {
            int bufColor = bufRatio > 0 ? 0xFF2CE6D8 : 0xFF1A2830;
            context.fill(bufX, bufY + bufH - bufFill, bufX + bufW, bufY + bufH, bufColor);
        }

        // Energy flow connector between fuel / buffer / interface slot
        boolean active = menu.isActivelyCharging();
        int flowColor = active ? 0xFF3BF0E0 : 0xFF2B3E47;
        context.fill(x + 87, y + 38, x + 89, y + 49, flowColor);
        context.fill(x + 48, y + 26, x + 76, y + 28, bufEnergy > 0 ? 0xFF288B8C : 0xFF2B3E47);

        // Right-side readouts: compact buffer text & interface energy bar
        Component bufText = Component.translatable("gui.neurolink.charger.buffer_compact", bufEnergy);
        context.drawString(this.font, bufText, x + 104, y + 21, 0xFF8BE8E5, false);

        ItemStack ifaceStack = menu.getInterfaceStack();
        if (!ifaceStack.isEmpty() && ifaceStack.getItem() instanceof NeuralInterfaceItem) {
            int itemEnergy = menu.getInterfaceEnergy();
            int itemMax = Math.max(1, menu.getInterfaceMaxEnergy());
            int barX = x + 104;
            int barY = y + 33;
            int barW = 62;
            context.fill(barX, barY, barX + barW, barY + 6, 0xFF19242B);
            int fillW = Math.round(barW * NeuralEnergyRules.computeEnergyRatio(itemEnergy, itemMax));
            int barColor = NeuralEnergyRules.computeEnergyColorArgb(itemEnergy, itemMax);
            context.fill(barX, barY, barX + fillW, barY + 6, barColor);
            Component itemText = Component.translatable("gui.neurolink.charger.interface_energy", itemEnergy, itemMax);
            context.drawString(this.font, itemText, x + 104, y + 42, barColor, false);
        }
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

        int x = (this.width - this.imageWidth) / 2;
        int y = (this.height - this.imageHeight) / 2;
        if (mouseX >= x + 35 && mouseX <= x + 47 && mouseY >= y + 19 && mouseY <= y + 69) {
            context.renderComponentTooltip(
                    this.font,
                    List.of(Component.translatable("gui.neurolink.charger.buffer_tooltip",
                            menu.getBufferEnergy(), menu.getMaxBufferEnergy())),
                    mouseX,
                    mouseY
            );
        } else if (mouseX >= x + 79 && mouseX <= x + 97 && mouseY >= y + 51 && mouseY <= y + 69
                && menu.getSlot(NeuralChargerScreenHandler.SLOT_FUEL).getItem().isEmpty()) {
            context.renderComponentTooltip(
                    this.font,
                    List.of(Component.translatable("gui.neurolink.charger.fuel_tooltip")),
                    mouseX,
                    mouseY
            );
        }
    }
}
