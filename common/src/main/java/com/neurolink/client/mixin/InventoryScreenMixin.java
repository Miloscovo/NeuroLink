package com.neurolink.client.mixin;

import com.neurolink.client.screen.ClientInventoryRemoteTerminal;
import com.neurolink.logic.InventoryTerminalLayout;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Adds top tabs and the full-frame Remote Terminal view to InventoryScreen when
 * a Neural Interface with the Remote Interact chip is equipped.
 */
@Mixin(InventoryScreen.class)
public abstract class InventoryScreenMixin extends EffectRenderingInventoryScreen<InventoryMenu> {
    @Shadow
    @Final
    private RecipeBookComponent recipeBookComponent;

    protected InventoryScreenMixin(InventoryMenu handler, Inventory inventory, Component title) {
        super(handler, inventory, title);
    }

    @Unique
    private void neurolink$syncLeftEdge() {
        this.leftPos = this.recipeBookComponent.updateScreenPosition(this.width, this.imageWidth);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void neurolink$onInit(CallbackInfo ci) {
        InventoryScreen self = (InventoryScreen) (Object) this;
        ClientInventoryRemoteTerminal.onScreenInit(self, this.recipeBookComponent, this::neurolink$syncLeftEdge);
    }

    @Inject(method = "containerTick", at = @At("TAIL"))
    private void neurolink$onTick(CallbackInfo ci) {
        if (this.minecraft == null || this.minecraft.screen != (Object) this) {
            return;
        }
        InventoryScreen self = (InventoryScreen) (Object) this;
        ClientInventoryRemoteTerminal.tickScreen(self, this.recipeBookComponent, this::neurolink$syncLeftEdge);
    }

    @Inject(method = "renderBg", at = @At("HEAD"), cancellable = true)
    private void neurolink$drawBackgroundHead(GuiGraphics context, float delta, int mouseX, int mouseY, CallbackInfo ci) {
        InventoryScreen self = (InventoryScreen) (Object) this;
        if (ClientInventoryRemoteTerminal.isTerminalTabActive(self)) {
            ClientInventoryRemoteTerminal.drawTerminalPanel(context, this.font, this.leftPos, this.topPos, mouseX, mouseY);
            ci.cancel();
        }
    }

    @Inject(method = "renderBg", at = @At("TAIL"))
    private void neurolink$drawBackgroundTail(GuiGraphics context, float delta, int mouseX, int mouseY, CallbackInfo ci) {
        InventoryScreen self = (InventoryScreen) (Object) this;
        if (!ClientInventoryRemoteTerminal.isTerminalTabActive(self)) {
            ClientInventoryRemoteTerminal.drawTopTabs(context, this.font, this.leftPos, this.topPos, mouseX, mouseY, false);
        }
    }

    @Inject(method = "renderLabels", at = @At("HEAD"), cancellable = true)
    private void neurolink$drawForegroundHead(GuiGraphics context, int mouseX, int mouseY, CallbackInfo ci) {
        InventoryScreen self = (InventoryScreen) (Object) this;
        if (ClientInventoryRemoteTerminal.isTerminalTabActive(self)) {
            ci.cancel();
        }
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void neurolink$onRenderTail(GuiGraphics context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        InventoryScreen self = (InventoryScreen) (Object) this;
        if (ClientInventoryRemoteTerminal.isTerminalTabActive(self)) {
            ClientInventoryRemoteTerminal.renderTooltip(context, this.font, this.leftPos, this.topPos, mouseX, mouseY);
        }
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void neurolink$onMouseClicked(double mouseX, double mouseY, int button, CallbackInfoReturnable<Boolean> cir) {
        InventoryScreen self = (InventoryScreen) (Object) this;
        if (ClientInventoryRemoteTerminal.handleTabClick(
                self, mouseX, mouseY, button, this.leftPos, this.topPos, this.recipeBookComponent, this::neurolink$syncLeftEdge)) {
            cir.setReturnValue(true);
            return;
        }
        if (ClientInventoryRemoteTerminal.isTerminalTabActive(self)
                && ClientInventoryRemoteTerminal.handleTerminalClick(mouseX, mouseY, button, this.leftPos, this.topPos)) {
            cir.setReturnValue(true);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        InventoryScreen self = (InventoryScreen) (Object) this;
        if (ClientInventoryRemoteTerminal.isTerminalTabActive(self)
                && ClientInventoryRemoteTerminal.handleTerminalScroll(self, mouseX, mouseY, amount, this.leftPos, this.topPos)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, amount);
    }

    @Inject(method = "hasClickedOutside", at = @At("HEAD"), cancellable = true)
    private void neurolink$isClickOutsideBounds(
            double mouseX,
            double mouseY,
            int left,
            int top,
            int button,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (ClientInventoryRemoteTerminal.isInventoryTabStripVisible()
                && InventoryTerminalLayout.isPointInTabStrip(
                        mouseX,
                        mouseY,
                        this.leftPos,
                        this.topPos,
                        ClientInventoryRemoteTerminal.getTabOffsetX(),
                        ClientInventoryRemoteTerminal.getTabOffsetY()
                )) {
            cir.setReturnValue(false);
        }
    }
}
