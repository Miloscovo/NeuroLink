package com.neurolink.client.screen;

import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralEnergyRules;
import com.neurolink.screen.NeuralChargerScreenHandler;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.Text;

import java.util.List;

/**
 * Clean deep-cyan and amethyst UI for the Neural Charger block:
 * displays internal buffer energy, slotted Neural Interface energy bar, and fuel status.
 */
public class NeuralChargerScreen extends HandledScreen<NeuralChargerScreenHandler> {
    public NeuralChargerScreen(NeuralChargerScreenHandler handler, PlayerInventory inventory, Text title) {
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

        // Draw slot boxes
        for (int i = 0; i < handler.slots.size(); i++) {
            Slot slot = handler.slots.get(i);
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

        int bufEnergy = handler.getBufferEnergy();
        int bufMax = handler.getMaxBufferEnergy();
        float bufRatio = NeuralEnergyRules.computeEnergyRatio(bufEnergy, bufMax);
        int bufFill = Math.round(bufH * bufRatio);
        if (bufFill > 0) {
            int bufColor = bufRatio > 0 ? 0xFF2CE6D8 : 0xFF1A2830;
            context.fill(bufX, bufY + bufH - bufFill, bufX + bufW, bufY + bufH, bufColor);
        }

        // Energy flow connector between fuel / buffer / interface slot
        boolean active = handler.isActivelyCharging();
        int flowColor = active ? 0xFF3BF0E0 : 0xFF2B3E47;
        context.fill(x + 87, y + 38, x + 89, y + 49, flowColor);
        context.fill(x + 48, y + 26, x + 76, y + 28, bufEnergy > 0 ? 0xFF288B8C : 0xFF2B3E47);

        // Right-side readouts: compact buffer text & interface energy bar
        Text bufText = Text.translatable("gui.neurolink.charger.buffer_compact", bufEnergy);
        context.drawText(this.textRenderer, bufText, x + 104, y + 21, 0xFF8BE8E5, false);

        ItemStack ifaceStack = handler.getInterfaceStack();
        if (!ifaceStack.isEmpty() && ifaceStack.getItem() instanceof NeuralInterfaceItem) {
            int itemEnergy = handler.getInterfaceEnergy();
            int itemMax = Math.max(1, handler.getInterfaceMaxEnergy());
            int barX = x + 104;
            int barY = y + 33;
            int barW = 62;
            context.fill(barX, barY, barX + barW, barY + 6, 0xFF19242B);
            int fillW = Math.round(barW * NeuralEnergyRules.computeEnergyRatio(itemEnergy, itemMax));
            int barColor = NeuralEnergyRules.computeEnergyColorArgb(itemEnergy, itemMax);
            context.fill(barX, barY, barX + fillW, barY + 6, barColor);
            Text itemText = Text.translatable("gui.neurolink.charger.interface_energy", itemEnergy, itemMax);
            context.drawText(this.textRenderer, itemText, x + 104, y + 42, barColor, false);
        } else {
            Text hint = Text.translatable("gui.neurolink.charger.insert_interface");
            context.drawText(this.textRenderer, hint, x + 104, y + 35, 0xFF7D8590, false);
        }

        Text fuelHint = Text.translatable("gui.neurolink.charger.fuel_hint");
        context.drawText(this.textRenderer, fuelHint, x + 104, y + 57, 0xFFB896A8, false);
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

        int x = (this.width - this.backgroundWidth) / 2;
        int y = (this.height - this.backgroundHeight) / 2;
        if (mouseX >= x + 35 && mouseX <= x + 47 && mouseY >= y + 19 && mouseY <= y + 69) {
            context.drawTooltip(
                    this.textRenderer,
                    List.of(Text.translatable("gui.neurolink.charger.buffer_tooltip",
                            handler.getBufferEnergy(), handler.getMaxBufferEnergy())),
                    mouseX,
                    mouseY
            );
        } else if (mouseX >= x + 79 && mouseX <= x + 97 && mouseY >= y + 51 && mouseY <= y + 69
                && handler.getSlot(NeuralChargerScreenHandler.SLOT_FUEL).getStack().isEmpty()) {
            context.drawTooltip(
                    this.textRenderer,
                    List.of(Text.translatable("gui.neurolink.charger.fuel_tooltip")),
                    mouseX,
                    mouseY
            );
        }
    }
}
