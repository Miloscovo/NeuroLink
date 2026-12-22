package com.neurolink.client.screen;

import com.neurolink.client.NeuroLinkClient;
import com.neurolink.logic.InventoryTerminalLayout;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/**
 * Standalone Remote Terminal screen opened via the optional unbound keybind,
 * reusing ClientInventoryRemoteTerminal without adding tabs to InventoryScreen.
 */
public class RemoteTerminalScreen extends Screen {
    private int panelX;
    private int panelY;

    public RemoteTerminalScreen() {
        super(Text.translatable("gui.neurolink.remote_terminal"));
    }

    @Override
    protected void init() {
        super.init();
        this.panelX = (this.width - InventoryTerminalLayout.PANEL_WIDTH) / 2;
        this.panelY = (this.height - InventoryTerminalLayout.PANEL_HEIGHT) / 2;
    }

    @Override
    public void tick() {
        super.tick();
        if (!ClientInventoryRemoteTerminal.isTerminalAvailable()) {
            close();
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context);
        ClientInventoryRemoteTerminal.drawTerminalPanel(
                context, this.textRenderer, this.panelX, this.panelY, mouseX, mouseY, false
        );
        super.render(context, mouseX, mouseY, delta);
        ClientInventoryRemoteTerminal.renderTooltip(
                context, this.textRenderer, this.panelX, this.panelY, mouseX, mouseY
        );
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (ClientInventoryRemoteTerminal.handleTerminalClick(mouseX, mouseY, button, this.panelX, this.panelY)) {
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (ClientInventoryRemoteTerminal.handleTerminalScroll(
                this, mouseX, mouseY, amount, this.panelX, this.panelY
        )) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, amount);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (NeuroLinkClient.getOpenRemoteTerminalKey() != null
                && !NeuroLinkClient.getOpenRemoteTerminalKey().isUnbound()
                && NeuroLinkClient.getOpenRemoteTerminalKey().matchesKey(keyCode, scanCode)) {
            close();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
