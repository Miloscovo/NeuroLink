package com.neurolink.client.screen;

import com.neurolink.client.ClientProjectionState;
import com.neurolink.client.ClientStealthState;
import com.neurolink.component.ModComponents;
import com.neurolink.config.NeuroLinkConfig;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.InventoryTerminalLayout;
import com.neurolink.logic.KeybindLabelFormatter;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.RemoteInteractBindings;
import com.neurolink.logic.RemoteInteractRules;
import com.neurolink.network.ModNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.screen.recipebook.RecipeBookWidget;
import net.minecraft.client.gui.widget.TexturedButtonWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.Nameable;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

/**
 * Renders and handles interaction for the InventoryScreen top tabs and full-frame
 * Remote Terminal panel whenever the equipped Neural Interface has the Remote Interact chip.
 */
public final class ClientInventoryRemoteTerminal {
    private static final Map<InventoryScreen, Boolean> ACTIVE_TABS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Screen, Integer> SCROLL_OFFSETS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private ClientInventoryRemoteTerminal() {
    }

    public static boolean areInventoryTabsEnabled() {
        return NeuroLinkConfigManager.getActive().client().showInventoryTerminalTabs();
    }

    public static int getTabOffsetX() {
        return NeuroLinkConfigManager.getActive().client().inventoryTerminalTabOffsetX();
    }

    public static int getTabOffsetY() {
        return NeuroLinkConfigManager.getActive().client().inventoryTerminalTabOffsetY();
    }

    public static boolean isInventoryTabStripVisible() {
        return areInventoryTabsEnabled() && isTerminalAvailable();
    }

    public static boolean isTerminalAvailable() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || !client.player.isAlive() || client.player.isSpectator()) {
            return false;
        }
        if (ClientProjectionState.isProjecting() || ClientStealthState.isStealthingOrPlayingBack()) {
            return false;
        }
        ItemStack equipped = ModComponents.PLAYER_NEURAL.get(client.player).getEquippedInterface();
        return NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_INTERACT);
    }

    public static boolean isTerminalTabActive(InventoryScreen screen) {
        if (screen == null || !areInventoryTabsEnabled() || !isTerminalAvailable()) {
            return false;
        }
        return Boolean.TRUE.equals(ACTIVE_TABS.get(screen));
    }

    public static void setTerminalTabActive(
            InventoryScreen screen,
            boolean active,
            RecipeBookWidget recipeBook,
            Runnable refreshLayoutOnClose
    ) {
        if (screen == null) {
            return;
        }
        boolean next = active && areInventoryTabsEnabled() && isTerminalAvailable();
        ACTIVE_TABS.put(screen, next);

        if (next && recipeBook != null && recipeBook.isOpen()) {
            recipeBook.toggleOpen();
            if (refreshLayoutOnClose != null) {
                refreshLayoutOnClose.run();
            }
        }
        setRecipeButtonVisible(screen, !next);
    }

    public static void onScreenInit(InventoryScreen screen, RecipeBookWidget recipeBook, Runnable refreshLayoutOnClose) {
        if (screen == null) {
            return;
        }
        boolean wasActive = Boolean.TRUE.equals(ACTIVE_TABS.get(screen));
        if (wasActive && areInventoryTabsEnabled() && isTerminalAvailable()) {
            if (recipeBook != null && recipeBook.isOpen()) {
                recipeBook.toggleOpen();
                if (refreshLayoutOnClose != null) {
                    refreshLayoutOnClose.run();
                }
            }
            setRecipeButtonVisible(screen, false);
        } else {
            ACTIVE_TABS.remove(screen);
            setRecipeButtonVisible(screen, true);
        }
    }

    public static void tickScreen(InventoryScreen screen, RecipeBookWidget recipeBook, Runnable refreshLayoutOnClose) {
        if (screen == null) {
            return;
        }
        if (Boolean.TRUE.equals(ACTIVE_TABS.get(screen))) {
            if (!areInventoryTabsEnabled() || !isTerminalAvailable()) {
                setTerminalTabActive(screen, false, recipeBook, refreshLayoutOnClose);
            } else if (recipeBook != null && recipeBook.isOpen()) {
                recipeBook.toggleOpen();
                if (refreshLayoutOnClose != null) {
                    refreshLayoutOnClose.run();
                }
                setRecipeButtonVisible(screen, false);
            } else {
                setRecipeButtonVisible(screen, false);
            }
        }
    }

    public static void drawTopTabs(
            DrawContext context,
            TextRenderer textRenderer,
            int panelX,
            int panelY,
            int mouseX,
            int mouseY,
            boolean terminalActive
    ) {
        if (!isInventoryTabStripVisible()) {
            return;
        }
        NeuroLinkConfig.ClientConfig cfg = NeuroLinkConfigManager.getActive().client();
        int offsetX = cfg.inventoryTerminalTabOffsetX();
        int offsetY = cfg.inventoryTerminalTabOffsetY();
        int hoveredTab = InventoryTerminalLayout.hitTestTab(mouseX, mouseY, panelX, panelY, offsetX, offsetY);
        int tabY = InventoryTerminalLayout.getTabY(panelY, offsetY);
        drawSingleTab(
                context,
                textRenderer,
                InventoryTerminalLayout.getBagTabX(panelX, offsetX),
                tabY,
                InventoryTerminalLayout.BAG_TAB_WIDTH,
                Text.translatable("gui.neurolink.inventory_tab_bag"),
                !terminalActive,
                hoveredTab == InventoryTerminalLayout.TAB_BAG,
                false
        );
        drawSingleTab(
                context,
                textRenderer,
                InventoryTerminalLayout.getTerminalTabX(panelX, offsetX),
                tabY,
                InventoryTerminalLayout.TERMINAL_TAB_WIDTH,
                Text.translatable("gui.neurolink.inventory_tab_terminal"),
                terminalActive,
                hoveredTab == InventoryTerminalLayout.TAB_TERMINAL,
                true
        );
    }

    private static void drawSingleTab(
            DrawContext context,
            TextRenderer textRenderer,
            int tabX,
            int tabY,
            int tabW,
            Text label,
            boolean active,
            boolean hovered,
            boolean isTerminalTab
    ) {
        int tabH = InventoryTerminalLayout.TAB_HEIGHT;
        int topY = active ? tabY : tabY + 2;
        int bottomY = tabY + tabH + (active ? 1 : 0);

        int borderColor = active
                ? (isTerminalTab ? 0xFF8C53B5 : 0xFF288B8C)
                : (hovered ? 0xFF3E6A75 : 0xFF24343D);
        int fillColor = active
                ? (isTerminalTab ? 0xFF1A2933 : 0xFF192730)
                : (hovered ? 0xFF162229 : 0xFF0E171D);
        int textColor = active
                ? (isTerminalTab ? 0xFF00E5FF : 0xFFE6FAFF)
                : (hovered ? 0xFFCDE6EC : 0xFF889AA4);

        context.fill(tabX, topY, tabX + tabW, bottomY, borderColor);
        context.fill(tabX + 1, topY + 1, tabX + tabW - 1, bottomY - (active ? 0 : 1), fillColor);
        if (active) {
            int accentColor = isTerminalTab ? 0xFF00E5FF : 0xFF4BE0CF;
            context.fill(tabX + 2, topY + 1, tabX + tabW - 2, topY + 2, accentColor);
        }

        String raw = label.getString();
        int maxTextW = tabW - 8;
        String display = textRenderer.getWidth(raw) > maxTextW
                ? textRenderer.trimToWidth(raw, Math.max(8, maxTextW - textRenderer.getWidth("..."))) + "..."
                : raw;
        int textX = tabX + (tabW - textRenderer.getWidth(display)) / 2;
        int textY = topY + (bottomY - topY - 8) / 2 + 1;
        context.drawText(textRenderer, display, textX, textY, textColor, false);
    }

    public static void drawTerminalPanel(
            DrawContext context,
            TextRenderer textRenderer,
            int panelX,
            int panelY,
            int mouseX,
            int mouseY
    ) {
        drawTerminalPanel(context, textRenderer, panelX, panelY, mouseX, mouseY, true);
    }

    public static void drawTerminalPanel(
            DrawContext context,
            TextRenderer textRenderer,
            int panelX,
            int panelY,
            int mouseX,
            int mouseY,
            boolean drawTabs
    ) {
        MinecraftClient client = MinecraftClient.getInstance();
        int width = InventoryTerminalLayout.PANEL_WIDTH;
        int height = InventoryTerminalLayout.PANEL_HEIGHT;

        // Outer cyber frame & backdrop matching NeuralInterfaceScreen / NeuralChargerScreen
        context.fill(panelX - 2, panelY - 2, panelX + width + 2, panelY + height + 2, 0xFF14424A);
        context.fill(panelX, panelY, panelX + width, panelY + height, 0xFF0E171D);
        context.fill(panelX, panelY, panelX + width, panelY + 19, 0xFF1A2933);
        context.fill(panelX, panelY + 19, panelX + width, panelY + 20, 0xFF8C53B5);

        // Draw tabs above frame when embedded in InventoryScreen
        if (drawTabs) {
            drawTopTabs(context, textRenderer, panelX, panelY, mouseX, mouseY, true);
        }

        ItemStack equipped = getEquippedInterface(client);
        List<RemoteInteractBindings.BoundTarget> bindings = RemoteInteractBindings.readFromEquippedInterface(equipped);
        int total = bindings.size();
        int maxAllowed = RemoteInteractBindings.getMaxBindings();
        Screen screen = client.currentScreen;
        int scrollOffset = getClampedScrollOffset(screen, total);
        int visibleCount = Math.min(InventoryTerminalLayout.VISIBLE_ROWS, Math.max(0, total - scrollOffset));

        // Header title and bound slot count (x/maxAllowed)
        Text headerTitle = Text.translatable("gui.neurolink.remote_terminal");
        context.drawText(textRenderer, headerTitle, panelX + 7, panelY + 6, 0xFF00E5FF, false);

        String countLabel = total + "/" + maxAllowed;
        int countColor = total > maxAllowed ? 0xFFF5B041 : 0xFFD7B2FF;
        int countW = textRenderer.getWidth(countLabel);
        context.drawText(textRenderer, countLabel, panelX + width - 7 - countW, panelY + 6, countColor, false);

        if (total == 0) {
            drawEmptyState(context, textRenderer, panelX, panelY, width);
        } else {
            double maxRange = getSignalRange(equipped);
            int hoveredVisualRow = InventoryTerminalLayout.hitTestVisualRow(mouseX, mouseY, panelX, panelY, visibleCount);
            for (int i = 0; i < visibleCount; i++) {
                RemoteInteractBindings.BoundTarget target = bindings.get(scrollOffset + i);
                boolean rowHovered = i == hoveredVisualRow;
                boolean unbindHovered = InventoryTerminalLayout.isUnbindButtonHit(mouseX, mouseY, panelX, panelY, i, visibleCount);
                drawBindingRow(context, textRenderer, client, panelX, panelY, i, target, maxRange, rowHovered, unbindHovered);
            }
            if (total > InventoryTerminalLayout.VISIBLE_ROWS) {
                drawScrollbar(context, panelX, panelY, total, scrollOffset);
            }
        }

        // Bottom control hint (scaled down slightly to guarantee fit in both Chinese and English)
        Text footer = Text.translatable("gui.neurolink.remote_terminal_actions");
        int footerW = textRenderer.getWidth(footer);
        float scale = footerW > (width - 12) ? Math.min(0.85f, (width - 12f) / footerW) : 0.85f;
        int scaledW = Math.round(footerW * scale);
        int footerX = panelX + (width - scaledW) / 2;
        context.getMatrices().push();
        context.getMatrices().translate(footerX, panelY + 154.0f, 0.0f);
        context.getMatrices().scale(scale, scale, 1.0f);
        context.drawText(textRenderer, footer, 0, 0, 0xFF7D929E, false);
        context.getMatrices().pop();
    }

    private static void drawEmptyState(DrawContext context, TextRenderer textRenderer, int panelX, int panelY, int width) {
        int boxX = InventoryTerminalLayout.getRowX(panelX);
        int boxY = InventoryTerminalLayout.getRowY(panelY, 0);
        int boxW = InventoryTerminalLayout.ROW_WIDTH;
        int boxH = 125;
        context.fill(boxX, boxY, boxX + boxW, boxY + boxH, 0xFF122029);
        context.fill(boxX + 1, boxY + 1, boxX + boxW - 1, boxY + boxH - 1, 0xFF0C151B);

        Text emptyText = Text.translatable(
                "gui.neurolink.remote_terminal_empty",
                KeybindLabelFormatter.getSneakUseComboLabel()
        );
        List<OrderedText> lines = textRenderer.wrapLines(emptyText, boxW - 20);
        int totalH = lines.size() * 11;
        int startY = boxY + Math.max(10, (boxH - totalH) / 2);
        for (int i = 0; i < lines.size(); i++) {
            OrderedText line = lines.get(i);
            int lineW = textRenderer.getWidth(line);
            context.drawText(textRenderer, line, panelX + (width - lineW) / 2, startY + i * 11, 0xFF8AA0AD, false);
        }
    }

    private static void drawBindingRow(
            DrawContext context,
            TextRenderer textRenderer,
            MinecraftClient client,
            int panelX,
            int panelY,
            int rowIndex,
            RemoteInteractBindings.BoundTarget target,
            double maxRange,
            boolean rowHovered,
            boolean unbindHovered
    ) {
        int rowX = InventoryTerminalLayout.getRowX(panelX);
        int rowY = InventoryTerminalLayout.getRowY(panelY, rowIndex);
        int rowW = InventoryTerminalLayout.ROW_WIDTH;
        int rowH = InventoryTerminalLayout.ROW_HEIGHT;

        TargetStatus status = evaluateTargetStatus(client, target, maxRange);
        int border = rowHovered
                ? (status.reachable ? 0xFF00E5FF : 0xFFC27E38)
                : 0xFF1F3642;
        int bg = rowHovered ? 0xFF162A36 : 0xFF111D24;

        context.fill(rowX, rowY, rowX + rowW, rowY + rowH, border);
        context.fill(rowX + 1, rowY + 1, rowX + rowW - 1, rowY + rowH - 1, bg);

        // Block icon on left (16x16)
        context.drawItem(status.iconStack, rowX + 3, rowY + 2);

        // Unbind [×] button on right
        int unbindX = InventoryTerminalLayout.getUnbindButtonX(panelX);
        int unbindY = InventoryTerminalLayout.getUnbindButtonY(panelY, rowIndex);
        int unbindSize = InventoryTerminalLayout.UNBIND_BTN_SIZE;
        int unbindBorder = unbindHovered ? 0xFFFF6B6B : 0xFF3E2B33;
        int unbindBg = unbindHovered ? 0xFF4A1822 : 0xFF1F161C;
        context.fill(unbindX, unbindY, unbindX + unbindSize, unbindY + unbindSize, unbindBorder);
        context.fill(unbindX + 1, unbindY + 1, unbindX + unbindSize - 1, unbindY + unbindSize - 1, unbindBg);
        context.drawText(textRenderer, "×", unbindX + 3, unbindY + 2, unbindHovered ? 0xFFFFB0B0 : 0xFFC47A88, false);

        // Distance / status badge right-aligned before unbind button
        String badgeStr = status.badgeText.getString();
        int badgeW = textRenderer.getWidth(badgeStr);
        int badgeX = unbindX - 4 - badgeW;
        context.drawText(textRenderer, badgeStr, badgeX, rowY + 3, status.badgeColor, false);

        // Block name trimmed cleanly so it never touches the status badge
        int textLeft = rowX + 22;
        int nameMaxW = Math.max(16, badgeX - 4 - textLeft);
        String rawName = status.displayName.getString();
        String trimmedName = textRenderer.getWidth(rawName) > nameMaxW
                ? textRenderer.trimToWidth(rawName, Math.max(8, nameMaxW - textRenderer.getWidth("..."))) + "..."
                : rawName;
        context.drawText(textRenderer, trimmedName, textLeft, rowY + 2, 0xFFE6FAFF, false);

        // Compact coordinate sub-line
        BlockPos pos = target.pos();
        String coordStr = pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
        context.getMatrices().push();
        context.getMatrices().translate(textLeft, rowY + 12.0f, 0.0f);
        context.getMatrices().scale(0.75f, 0.75f, 1.0f);
        context.drawText(textRenderer, coordStr, 0, 0, 0xFF7D95A3, false);
        context.getMatrices().pop();
    }

    public static void renderTooltip(
            DrawContext context,
            TextRenderer textRenderer,
            int panelX,
            int panelY,
            int mouseX,
            int mouseY
    ) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || !client.player.currentScreenHandler.getCursorStack().isEmpty()) {
            return;
        }
        ItemStack equipped = getEquippedInterface(client);
        List<RemoteInteractBindings.BoundTarget> bindings = RemoteInteractBindings.readFromEquippedInterface(equipped);
        Screen screen = client.currentScreen;
        int scrollOffset = getClampedScrollOffset(screen, bindings.size());
        int visibleCount = Math.min(InventoryTerminalLayout.VISIBLE_ROWS, Math.max(0, bindings.size() - scrollOffset));
        int hoveredVisualRow = InventoryTerminalLayout.hitTestVisualRow(mouseX, mouseY, panelX, panelY, visibleCount);
        int bindingIndex = hoveredVisualRow >= 0 ? scrollOffset + hoveredVisualRow : -1;
        if (bindingIndex < 0 || bindingIndex >= bindings.size()) {
            return;
        }

        RemoteInteractBindings.BoundTarget target = bindings.get(bindingIndex);
        double maxRange = getSignalRange(equipped);
        TargetStatus status = evaluateTargetStatus(client, target, maxRange);

        List<Text> tooltip = new ArrayList<>();
        if (target.hasCustomName() || !status.defaultDisplayName.getString().equals(status.baseBlockName.getString())) {
            tooltip.add(status.displayName.copy().formatted(Formatting.AQUA)
                    .append(Text.literal(" [" + status.baseBlockName.getString() + "]").formatted(Formatting.DARK_AQUA)));
        } else {
            tooltip.add(status.displayName.copy().formatted(Formatting.AQUA));
        }
        BlockPos pos = target.pos();
        tooltip.add(Text.literal("(" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + ")  " + target.dimensionId())
                .formatted(Formatting.GRAY));
        tooltip.add(status.detailText);
        tooltip.add(Text.translatable("gui.neurolink.remote_terminal_actions").formatted(Formatting.DARK_GRAY));
        context.drawTooltip(textRenderer, tooltip, mouseX, mouseY);
    }

    public static boolean handleTabClick(
            InventoryScreen screen,
            double mouseX,
            double mouseY,
            int button,
            int panelX,
            int panelY,
            RecipeBookWidget recipeBook,
            Runnable refreshLayoutOnClose
    ) {
        if (button != 0 || !isInventoryTabStripVisible()) {
            return false;
        }
        int clickedTab = InventoryTerminalLayout.hitTestTab(mouseX, mouseY, panelX, panelY, getTabOffsetX(), getTabOffsetY());
        if (clickedTab == InventoryTerminalLayout.TAB_BAG) {
            if (isTerminalTabActive(screen)) {
                setTerminalTabActive(screen, false, recipeBook, refreshLayoutOnClose);
                playClickSound();
            }
            return true;
        }
        if (clickedTab == InventoryTerminalLayout.TAB_TERMINAL) {
            if (!isTerminalTabActive(screen)) {
                setTerminalTabActive(screen, true, recipeBook, refreshLayoutOnClose);
                playClickSound();
            }
            return true;
        }
        return false;
    }

    public static boolean handleTerminalClick(double mouseX, double mouseY, int button, int panelX, int panelY) {
        MinecraftClient client = MinecraftClient.getInstance();
        ItemStack equipped = getEquippedInterface(client);
        List<RemoteInteractBindings.BoundTarget> bindings = RemoteInteractBindings.readFromEquippedInterface(equipped);
        Screen screen = client.currentScreen;
        int scrollOffset = getClampedScrollOffset(screen, bindings.size());
        int visibleCount = Math.min(InventoryTerminalLayout.VISIBLE_ROWS, Math.max(0, bindings.size() - scrollOffset));

        int visualRow = InventoryTerminalLayout.hitTestVisualRow(mouseX, mouseY, panelX, panelY, visibleCount);
        if (visualRow < 0) {
            return InventoryTerminalLayout.isPointInPanel(mouseX, mouseY, panelX, panelY);
        }
        int bindingIndex = scrollOffset + visualRow;

        boolean hitUnbindBtn = InventoryTerminalLayout.isUnbindButtonHit(mouseX, mouseY, panelX, panelY, visualRow, visibleCount);
        if (hitUnbindBtn && (button == 0 || button == 1)) {
            sendIndexPacket(ModNetworking.UNBIND_REMOTE_INTERACT_C2S, bindingIndex);
            playClickSound();
            return true;
        }

        if (button == 1 && screen != null && bindingIndex >= 0 && bindingIndex < bindings.size()) {
            RemoteInteractBindings.BoundTarget target = bindings.get(bindingIndex);
            TargetStatus status = evaluateTargetStatus(client, target, getSignalRange(equipped));
            playClickSound();
            client.setScreen(RemoteTargetNameScreen.forRename(
                    screen,
                    bindingIndex,
                    target.customName(),
                    status.defaultDisplayName,
                    target.pos()
            ));
            return true;
        }

        if (button == 0) {
            sendIndexPacket(ModNetworking.OPEN_BOUND_INTERACT_C2S, bindingIndex);
            playClickSound();
            return true;
        }

        return true;
    }

    public static boolean handleTerminalScroll(
            Screen screen,
            double mouseX,
            double mouseY,
            double verticalAmount,
            int panelX,
            int panelY
    ) {
        if (screen == null || !InventoryTerminalLayout.isPointInPanel(mouseX, mouseY, panelX, panelY)) {
            return false;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        List<RemoteInteractBindings.BoundTarget> bindings = RemoteInteractBindings.readFromEquippedInterface(getEquippedInterface(client));
        if (bindings.size() <= InventoryTerminalLayout.VISIBLE_ROWS) {
            SCROLL_OFFSETS.remove(screen);
            return false;
        }
        int delta = verticalAmount > 0 ? -1 : (verticalAmount < 0 ? 1 : 0);
        if (delta == 0) {
            return false;
        }
        int current = getClampedScrollOffset(screen, bindings.size());
        int next = InventoryTerminalLayout.clampScrollOffset(current + delta, bindings.size());
        SCROLL_OFFSETS.put(screen, next);
        return true;
    }

    private static int getClampedScrollOffset(Screen screen, int totalEntries) {
        int current = screen != null ? SCROLL_OFFSETS.getOrDefault(screen, 0) : 0;
        int clamped = InventoryTerminalLayout.clampScrollOffset(current, totalEntries);
        if (screen != null && clamped != current) {
            SCROLL_OFFSETS.put(screen, clamped);
        }
        return clamped;
    }

    private static void drawScrollbar(DrawContext context, int panelX, int panelY, int totalEntries, int scrollOffset) {
        int trackX = panelX + InventoryTerminalLayout.SCROLLBAR_X_OFFSET;
        int trackY = panelY + InventoryTerminalLayout.ROWS_TOP_OFFSET;
        int trackW = InventoryTerminalLayout.SCROLLBAR_WIDTH;
        int trackH = InventoryTerminalLayout.SCROLLBAR_HEIGHT;
        context.fill(trackX, trackY, trackX + trackW, trackY + trackH, 0xFF14242E);

        int maxScroll = Math.max(1, totalEntries - InventoryTerminalLayout.VISIBLE_ROWS);
        int thumbH = Math.max(18, Math.round(trackH * (InventoryTerminalLayout.VISIBLE_ROWS / (float) totalEntries)));
        int thumbTravel = Math.max(0, trackH - thumbH);
        int thumbY = trackY + Math.round(thumbTravel * (scrollOffset / (float) maxScroll));
        context.fill(trackX, thumbY, trackX + trackW, thumbY + thumbH, 0xFF2CE6D8);
    }

    private static void sendIndexPacket(Identifier channel, int index) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeInt(index);
        ClientPlayNetworking.send(channel, buf);
    }

    private static void playClickSound() {
        MinecraftClient.getInstance().getSoundManager().play(
                PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1.0f)
        );
    }

    private static ItemStack getEquippedInterface(MinecraftClient client) {
        if (client.player == null) {
            return ItemStack.EMPTY;
        }
        return ModComponents.PLAYER_NEURAL.get(client.player).getEquippedInterface();
    }

    private static double getSignalRange(ItemStack equipped) {
        if (equipped.getItem() instanceof NeuralInterfaceItem iface) {
            return iface.getBaseRange();
        }
        return 48.0;
    }

    private static void setRecipeButtonVisible(InventoryScreen screen, boolean visible) {
        for (Element child : screen.children()) {
            if (child instanceof TexturedButtonWidget button) {
                if (visible) {
                    int panelX = (screen.width - InventoryTerminalLayout.PANEL_WIDTH) / 2;
                    button.setPosition(panelX + 104, screen.height / 2 - 22);
                }
                button.visible = visible;
                button.active = visible;
            }
        }
    }

    private static TargetStatus evaluateTargetStatus(
            MinecraftClient client,
            RemoteInteractBindings.BoundTarget target,
            double maxRange
    ) {
        ClientWorld world = client.world;
        Block block = null;
        boolean sameDim = world != null && world.getRegistryKey().getValue().toString().equals(target.dimensionId());
        boolean chunkLoaded = sameDim && world.isChunkLoaded(target.pos());

        if (chunkLoaded) {
            BlockState worldState = world.getBlockState(target.pos());
            if (!worldState.isAir()) {
                block = worldState.getBlock();
            }
        }
        if (block == null || block == Blocks.AIR) {
            Identifier id = Identifier.tryParse(target.blockId());
            if (id != null) {
                Optional<Block> opt = Registries.BLOCK.getOrEmpty(id);
                if (opt.isPresent()) {
                    block = opt.get();
                }
            }
        }

        Text baseBlockName = block != null && block != Blocks.AIR
                ? block.getName()
                : Text.literal(target.blockId());
        Text defaultDisplayName = baseBlockName;
        if (chunkLoaded) {
            BlockEntity be = world.getBlockEntity(target.pos());
            if (be instanceof Nameable nameable && nameable.hasCustomName() && nameable.getCustomName() != null) {
                defaultDisplayName = nameable.getCustomName();
            }
        }
        Text displayName = target.hasCustomName() ? Text.literal(target.customName()) : defaultDisplayName;
        Item iconItem = block != null && block.asItem() != Items.AIR ? block.asItem() : Items.ENDER_CHEST;
        ItemStack iconStack = new ItemStack(iconItem);

        if (!sameDim || client.player == null) {
            return new TargetStatus(
                    displayName,
                    defaultDisplayName,
                    baseBlockName,
                    iconStack,
                    Text.translatable("gui.neurolink.remote_terminal_wrong_dim"),
                    0xFFFF6B6B,
                    Text.translatable("message.neurolink.remote_interact_wrong_dim").formatted(Formatting.RED),
                    false
            );
        }

        double distSq = client.player.getEyePos().squaredDistanceTo(Vec3d.ofCenter(target.pos()));
        int dist = (int) Math.round(Math.sqrt(distSq));
        if (!RemoteInteractRules.isWithinRangeSq(distSq, maxRange)) {
            return new TargetStatus(
                    displayName,
                    defaultDisplayName,
                    baseBlockName,
                    iconStack,
                    Text.translatable("gui.neurolink.remote_terminal_far", dist),
                    0xFFF5B041,
                    Text.translatable("gui.neurolink.remote_terminal_out_of_range", dist, (int) Math.round(maxRange))
                            .formatted(Formatting.GOLD),
                    false
            );
        }

        if (!chunkLoaded) {
            return new TargetStatus(
                    displayName,
                    defaultDisplayName,
                    baseBlockName,
                    iconStack,
                    Text.translatable("gui.neurolink.remote_terminal_unloaded"),
                    0xFFF5B041,
                    Text.translatable("message.neurolink.remote_interact_unloaded").formatted(Formatting.GOLD),
                    false
            );
        }

        return new TargetStatus(
                displayName,
                defaultDisplayName,
                baseBlockName,
                iconStack,
                Text.translatable("gui.neurolink.remote_terminal_dist", dist),
                0xFF55EFC4,
                Text.translatable("gui.neurolink.remote_terminal_ready", dist, RemoteInteractRules.getInteractEnergyCost())
                        .formatted(Formatting.GREEN),
                true
        );
    }

    private record TargetStatus(
            Text displayName,
            Text defaultDisplayName,
            Text baseBlockName,
            ItemStack iconStack,
            Text badgeText,
            int badgeColor,
            Text detailText,
            boolean reachable
    ) {
    }
}
