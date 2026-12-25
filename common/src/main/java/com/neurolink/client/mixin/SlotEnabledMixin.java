package com.neurolink.client.mixin;

import com.neurolink.client.screen.ClientInventoryRemoteTerminal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hides and disables player inventory slots while the InventoryScreen Remote Terminal tab is active.
 */
@Mixin(Slot.class)
public abstract class SlotEnabledMixin {
    @Inject(method = "isActive", at = @At("RETURN"), cancellable = true)
    private void neurolink$disableInventorySlotsOnTerminalTab(CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue()) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client.screen instanceof InventoryScreen inv
                && ClientInventoryRemoteTerminal.isTerminalTabActive(inv)
                && inv.getMenu() != null
                && inv.getMenu().slots.contains((Slot) (Object) this)) {
            cir.setReturnValue(false);
        }
    }
}
