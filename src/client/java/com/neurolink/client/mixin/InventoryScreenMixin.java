package com.neurolink.client.mixin;

import com.neurolink.client.screen.ClientInventoryRemoteTerminal;
import com.neurolink.logic.InventoryTerminalLayout;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.AbstractInventoryScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.screen.recipebook.RecipeBookWidget;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.text.Text;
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
public abstract class InventoryScreenMixin extends AbstractInventoryScreen<PlayerScreenHandler> {
    @Shadow
    @Final
    private RecipeBookWidget recipeBook;

    protected InventoryScreenMixin(PlayerScreenHandler handler, PlayerInventory inventory, Text title) {
        super(handler, inventory, title);
    }

    @Unique
    private void neurolink$syncLeftEdge() {
        this.x = this.recipeBook.findLeftEdge(this.width, this.backgroundWidth);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void neurolink$onInit(CallbackInfo ci) {
        InventoryScreen self = (InventoryScreen) (Object) this;
        ClientInventoryRemoteTerminal.onScreenInit(self, this.recipeBook, this::neurolink$syncLeftEdge);
    }

    @Inject(method = "handledScreenTick", at = @At("TAIL"))
    private void neurolink$onTick(CallbackInfo ci) {
        if (this.client == null || this.client.currentScreen != (Object) this) {
            return;
        }
        InventoryScreen self = (InventoryScreen) (Object) this;
        ClientInventoryRemoteTerminal.tickScreen(self, this.recipeBook, this::neurolink$syncLeftEdge);
    }

    @Inject(method = "drawBackground", at = @At("HEAD"), cancellable = true)
    private void neurolink$drawBackgroundHead(DrawContext context, float delta, int mouseX, int mouseY, CallbackInfo ci) {
        InventoryScreen self = (InventoryScreen) (Object) this;
        if (ClientInventoryRemoteTerminal.isTerminalTabActive(self)) {
            ClientInventoryRemoteTerminal.drawTerminalPanel(context, this.textRenderer, this.x, this.y, mouseX, mouseY);
            ci.cancel();
        }
    }

    @Inject(method = "drawBackground", at = @At("TAIL"))
    private void neurolink$drawBackgroundTail(DrawContext context, float delta, int mouseX, int mouseY, CallbackInfo ci) {
        InventoryScreen self = (InventoryScreen) (Object) this;
        if (!ClientInventoryRemoteTerminal.isTerminalTabActive(self)) {
            ClientInventoryRemoteTerminal.drawTopTabs(context, this.textRenderer, this.x, this.y, mouseX, mouseY, false);
        }
    }

    @Inject(method = "drawForeground", at = @At("HEAD"), cancellable = true)
    private void neurolink$drawForegroundHead(DrawContext context, int mouseX, int mouseY, CallbackInfo ci) {
        InventoryScreen self = (InventoryScreen) (Object) this;
        if (ClientInventoryRemoteTerminal.isTerminalTabActive(self)) {
            ci.cancel();
        }
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void neurolink$onRenderTail(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        InventoryScreen self = (InventoryScreen) (Object) this;
        if (ClientInventoryRemoteTerminal.isTerminalTabActive(self)) {
            ClientInventoryRemoteTerminal.renderTooltip(context, this.textRenderer, this.x, this.y, mouseX, mouseY);
        }
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void neurolink$onMouseClicked(double mouseX, double mouseY, int button, CallbackInfoReturnable<Boolean> cir) {
        InventoryScreen self = (InventoryScreen) (Object) this;
        if (ClientInventoryRemoteTerminal.handleTabClick(
                self, mouseX, mouseY, button, this.x, this.y, this.recipeBook, this::neurolink$syncLeftEdge)) {
            cir.setReturnValue(true);
            return;
        }
        if (ClientInventoryRemoteTerminal.isTerminalTabActive(self)
                && ClientInventoryRemoteTerminal.handleTerminalClick(mouseX, mouseY, button, this.x, this.y)) {
            cir.setReturnValue(true);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        InventoryScreen self = (InventoryScreen) (Object) this;
        if (ClientInventoryRemoteTerminal.isTerminalTabActive(self)
                && ClientInventoryRemoteTerminal.handleTerminalScroll(self, mouseX, mouseY, amount, this.x, this.y)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, amount);
    }

    @Inject(method = "isClickOutsideBounds", at = @At("HEAD"), cancellable = true)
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
                        this.x,
                        this.y,
                        ClientInventoryRemoteTerminal.getTabOffsetX(),
                        ClientInventoryRemoteTerminal.getTabOffsetY()
                )) {
            cir.setReturnValue(false);
        }
    }
}
