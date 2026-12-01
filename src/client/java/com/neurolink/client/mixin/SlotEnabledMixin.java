package com.neurolink.client.mixin;

import com.neurolink.client.screen.ClientInventoryRemoteTerminal;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.screen.slot.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hides and disables player inventory slots while the InventoryScreen Remote Terminal tab is active.
 */
@Mixin(Slot.class)
public abstract class SlotEnabledMixin {
    @Inject(method = "isEnabled", at = @At("RETURN"), cancellable = true)
    private void neurolink$disableInventorySlotsOnTerminalTab(CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue()) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.currentScreen instanceof InventoryScreen inv
                && ClientInventoryRemoteTerminal.isTerminalTabActive(inv)
                && inv.getScreenHandler() != null
                && inv.getScreenHandler().slots.contains((Slot) (Object) this)) {
            cir.setReturnValue(false);
        }
    }
}
