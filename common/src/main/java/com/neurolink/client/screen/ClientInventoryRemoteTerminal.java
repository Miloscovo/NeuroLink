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
import com.neurolink.client.ClientNetworking;
import com.neurolink.network.ModNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.Nameable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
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
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || !client.player.isAlive() || client.player.isSpectator()) {
            return false;
        }
        if (ClientProjectionState.isProjecting() || ClientStealthState.isStealthingOrPlayingBack()) {
            return false;
        }
        ItemStack equipped = ModComponents.getPlayerNeural(client.player).getEquippedInterface();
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
            RecipeBookComponent recipeBook,
            Runnable refreshLayoutOnClose
    ) {
        if (screen == null) {
            return;
        }
        boolean next = active && areInventoryTabsEnabled() && isTerminalAvailable();
        ACTIVE_TABS.put(screen, next);

        if (next && recipeBook != null && recipeBook.isVisible()) {
            recipeBook.toggleVisibility();
            if (refreshLayoutOnClose != null) {
                refreshLayoutOnClose.run();
            }
        }
        setRecipeButtonVisible(screen, !next);
    }

    public static void onScreenInit(InventoryScreen screen, RecipeBookComponent recipeBook, Runnable refreshLayoutOnClose) {
        if (screen == null) {
            return;
        }
        boolean wasActive = Boolean.TRUE.equals(ACTIVE_TABS.get(screen));
        if (wasActive && areInventoryTabsEnabled() && isTerminalAvailable()) {
            if (recipeBook != null && recipeBook.isVisible()) {
                recipeBook.toggleVisibility();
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

    public static void tickScreen(InventoryScreen screen, RecipeBookComponent recipeBook, Runnable refreshLayoutOnClose) {
        if (screen == null) {
            return;
        }
        if (Boolean.TRUE.equals(ACTIVE_TABS.get(screen))) {
            if (!areInventoryTabsEnabled() || !isTerminalAvailable()) {
                setTerminalTabActive(screen, false, recipeBook, refreshLayoutOnClose);
            } else if (recipeBook != null && recipeBook.isVisible()) {
                recipeBook.toggleVisibility();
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
            GuiGraphics context,
            Font textRenderer,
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
                Component.translatable("gui.neurolink.inventory_tab_bag"),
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
                Component.translatable("gui.neurolink.inventory_tab_terminal"),
                terminalActive,
                hoveredTab == InventoryTerminalLayout.TAB_TERMINAL,
                true
        );
    }

    private static void drawSingleTab(
            GuiGraphics context,
            Font textRenderer,
            int tabX,
            int tabY,
            int tabW,
            Component label,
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
        String display = textRenderer.width(raw) > maxTextW
                ? textRenderer.plainSubstrByWidth(raw, Math.max(8, maxTextW - textRenderer.width("..."))) + "..."
                : raw;
        int textX = tabX + (tabW - textRenderer.width(display)) / 2;
        int textY = topY + (bottomY - topY - 8) / 2 + 1;
        context.drawString(textRenderer, display, textX, textY, textColor, false);
    }

    public static void drawTerminalPanel(
            GuiGraphics context,
            Font textRenderer,
            int panelX,
            int panelY,
            int mouseX,
            int mouseY
    ) {
        drawTerminalPanel(context, textRenderer, panelX, panelY, mouseX, mouseY, true);
    }

    public static void drawTerminalPanel(
            GuiGraphics context,
            Font textRenderer,
            int panelX,
            int panelY,
            int mouseX,
            int mouseY,
            boolean drawTabs
    ) {
        Minecraft client = Minecraft.getInstance();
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
        Screen screen = client.screen;
        int scrollOffset = getClampedScrollOffset(screen, total);
        int visibleCount = Math.min(InventoryTerminalLayout.VISIBLE_ROWS, Math.max(0, total - scrollOffset));

        // Header title and bound slot count (x/maxAllowed)
        Component headerTitle = Component.translatable("gui.neurolink.remote_terminal");
        context.drawString(textRenderer, headerTitle, panelX + 7, panelY + 6, 0xFF00E5FF, false);

        String countLabel = total + "/" + maxAllowed;
        int countColor = total > maxAllowed ? 0xFFF5B041 : 0xFFD7B2FF;
        int countW = textRenderer.width(countLabel);
        context.drawString(textRenderer, countLabel, panelX + width - 7 - countW, panelY + 6, countColor, false);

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
        Component footer = Component.translatable("gui.neurolink.remote_terminal_actions");
        int footerW = textRenderer.width(footer);
        float scale = footerW > (width - 12) ? Math.min(0.85f, (width - 12f) / footerW) : 0.85f;
        int scaledW = Math.round(footerW * scale);
        int footerX = panelX + (width - scaledW) / 2;
        context.pose().pushPose();
        context.pose().translate(footerX, panelY + 154.0f, 0.0f);
        context.pose().scale(scale, scale, 1.0f);
        context.drawString(textRenderer, footer, 0, 0, 0xFF7D929E, false);
        context.pose().popPose();
    }

    private static void drawEmptyState(GuiGraphics context, Font textRenderer, int panelX, int panelY, int width) {
        int boxX = InventoryTerminalLayout.getRowX(panelX);
        int boxY = InventoryTerminalLayout.getRowY(panelY, 0);
        int boxW = InventoryTerminalLayout.ROW_WIDTH;
        int boxH = 125;
        context.fill(boxX, boxY, boxX + boxW, boxY + boxH, 0xFF122029);
        context.fill(boxX + 1, boxY + 1, boxX + boxW - 1, boxY + boxH - 1, 0xFF0C151B);

        Component emptyText = Component.translatable(
                "gui.neurolink.remote_terminal_empty",
                KeybindLabelFormatter.getSneakUseComboLabel()
        );
        List<FormattedCharSequence> lines = textRenderer.split(emptyText, boxW - 20);
        int totalH = lines.size() * 11;
        int startY = boxY + Math.max(10, (boxH - totalH) / 2);
        for (int i = 0; i < lines.size(); i++) {
            FormattedCharSequence line = lines.get(i);
            int lineW = textRenderer.width(line);
            context.drawString(textRenderer, line, panelX + (width - lineW) / 2, startY + i * 11, 0xFF8AA0AD, false);
        }
    }

    private static void drawBindingRow(
            GuiGraphics context,
            Font textRenderer,
            Minecraft client,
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
        context.renderItem(status.iconStack, rowX + 3, rowY + 2);

        // Unbind [×] button on right
        int unbindX = InventoryTerminalLayout.getUnbindButtonX(panelX);
        int unbindY = InventoryTerminalLayout.getUnbindButtonY(panelY, rowIndex);
        int unbindSize = InventoryTerminalLayout.UNBIND_BTN_SIZE;
        int unbindBorder = unbindHovered ? 0xFFFF6B6B : 0xFF3E2B33;
        int unbindBg = unbindHovered ? 0xFF4A1822 : 0xFF1F161C;
        context.fill(unbindX, unbindY, unbindX + unbindSize, unbindY + unbindSize, unbindBorder);
        context.fill(unbindX + 1, unbindY + 1, unbindX + unbindSize - 1, unbindY + unbindSize - 1, unbindBg);
        context.drawString(textRenderer, "×", unbindX + 3, unbindY + 2, unbindHovered ? 0xFFFFB0B0 : 0xFFC47A88, false);

        // Distance / status badge right-aligned before unbind button
        String badgeStr = status.badgeText.getString();
        int badgeW = textRenderer.width(badgeStr);
        int badgeX = unbindX - 4 - badgeW;
        context.drawString(textRenderer, badgeStr, badgeX, rowY + 3, status.badgeColor, false);

        // Block name trimmed cleanly so it never touches the status badge
        int textLeft = rowX + 22;
        int nameMaxW = Math.max(16, badgeX - 4 - textLeft);
        String rawName = status.displayName.getString();
        String trimmedName = textRenderer.width(rawName) > nameMaxW
                ? textRenderer.plainSubstrByWidth(rawName, Math.max(8, nameMaxW - textRenderer.width("..."))) + "..."
                : rawName;
        context.drawString(textRenderer, trimmedName, textLeft, rowY + 2, 0xFFE6FAFF, false);

        // Compact coordinate sub-line
        BlockPos pos = target.pos();
        String coordStr = pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
        context.pose().pushPose();
        context.pose().translate(textLeft, rowY + 12.0f, 0.0f);
        context.pose().scale(0.75f, 0.75f, 1.0f);
        context.drawString(textRenderer, coordStr, 0, 0, 0xFF7D95A3, false);
        context.pose().popPose();
    }

    public static void renderTooltip(
            GuiGraphics context,
            Font textRenderer,
            int panelX,
            int panelY,
            int mouseX,
            int mouseY
    ) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || !client.player.containerMenu.getCarried().isEmpty()) {
            return;
        }
        ItemStack equipped = getEquippedInterface(client);
        List<RemoteInteractBindings.BoundTarget> bindings = RemoteInteractBindings.readFromEquippedInterface(equipped);
        Screen screen = client.screen;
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

        List<Component> tooltip = new ArrayList<>();
        if (target.hasCustomName() || !status.defaultDisplayName.getString().equals(status.baseBlockName.getString())) {
            tooltip.add(status.displayName.copy().withStyle(ChatFormatting.AQUA)
                    .append(Component.literal(" [" + status.baseBlockName.getString() + "]").withStyle(ChatFormatting.DARK_AQUA)));
        } else {
            tooltip.add(status.displayName.copy().withStyle(ChatFormatting.AQUA));
        }
        BlockPos pos = target.pos();
        tooltip.add(Component.literal("(" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + ")  " + target.dimensionId())
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(status.detailText);
        tooltip.add(Component.translatable("gui.neurolink.remote_terminal_actions").withStyle(ChatFormatting.DARK_GRAY));
        context.renderComponentTooltip(textRenderer, tooltip, mouseX, mouseY);
    }

    public static boolean handleTabClick(
            InventoryScreen screen,
            double mouseX,
            double mouseY,
            int button,
            int panelX,
            int panelY,
            RecipeBookComponent recipeBook,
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
        Minecraft client = Minecraft.getInstance();
        ItemStack equipped = getEquippedInterface(client);
        List<RemoteInteractBindings.BoundTarget> bindings = RemoteInteractBindings.readFromEquippedInterface(equipped);
        Screen screen = client.screen;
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
        Minecraft client = Minecraft.getInstance();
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

    private static void drawScrollbar(GuiGraphics context, int panelX, int panelY, int totalEntries, int scrollOffset) {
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

    private static void sendIndexPacket(ResourceLocation channel, int index) {
        ClientNetworking.sendInt(channel, index);
    }

    private static void playClickSound() {
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f)
        );
    }

    private static ItemStack getEquippedInterface(Minecraft client) {
        if (client.player == null) {
            return ItemStack.EMPTY;
        }
        return ModComponents.getPlayerNeural(client.player).getEquippedInterface();
    }

    private static double getSignalRange(ItemStack equipped) {
        if (equipped.getItem() instanceof NeuralInterfaceItem iface) {
            return iface.getBaseRange();
        }
        return 48.0;
    }

    private static void setRecipeButtonVisible(InventoryScreen screen, boolean visible) {
        for (GuiEventListener child : screen.children()) {
            if (child instanceof ImageButton button) {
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
            Minecraft client,
            RemoteInteractBindings.BoundTarget target,
            double maxRange
    ) {
        ClientLevel world = client.level;
        Block block = null;
        boolean sameDim = world != null && world.dimension().location().toString().equals(target.dimensionId());
        boolean chunkLoaded = sameDim && world.hasChunkAt(target.pos());

        if (chunkLoaded) {
            BlockState worldState = world.getBlockState(target.pos());
            if (!worldState.isAir()) {
                block = worldState.getBlock();
            }
        }
        if (block == null || block == Blocks.AIR) {
            ResourceLocation id = ResourceLocation.tryParse(target.blockId());
            if (id != null) {
                Optional<Block> opt = BuiltInRegistries.BLOCK.getOptional(id);
                if (opt.isPresent()) {
                    block = opt.get();
                }
            }
        }

        Component baseBlockName = block != null && block != Blocks.AIR
                ? block.getName()
                : Component.literal(target.blockId());
        Component defaultDisplayName = baseBlockName;
        if (chunkLoaded) {
            BlockEntity be = world.getBlockEntity(target.pos());
            if (be instanceof Nameable nameable && nameable.hasCustomName() && nameable.getCustomName() != null) {
                defaultDisplayName = nameable.getCustomName();
            }
        }
        Component displayName = target.hasCustomName() ? Component.literal(target.customName()) : defaultDisplayName;
        Item iconItem = block != null && block.asItem() != Items.AIR ? block.asItem() : Items.ENDER_CHEST;
        ItemStack iconStack = new ItemStack(iconItem);

        if (!sameDim || client.player == null) {
            return new TargetStatus(
                    displayName,
                    defaultDisplayName,
                    baseBlockName,
                    iconStack,
                    Component.translatable("gui.neurolink.remote_terminal_wrong_dim"),
                    0xFFFF6B6B,
                    Component.translatable("message.neurolink.remote_interact_wrong_dim").withStyle(ChatFormatting.RED),
                    false
            );
        }

        double distSq = client.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(target.pos()));
        int dist = (int) Math.round(Math.sqrt(distSq));
        if (!RemoteInteractRules.isWithinRangeSq(distSq, maxRange)) {
            return new TargetStatus(
                    displayName,
                    defaultDisplayName,
                    baseBlockName,
                    iconStack,
                    Component.translatable("gui.neurolink.remote_terminal_far", dist),
                    0xFFF5B041,
                    Component.translatable("gui.neurolink.remote_terminal_out_of_range", dist, (int) Math.round(maxRange))
                            .withStyle(ChatFormatting.GOLD),
                    false
            );
        }

        if (!chunkLoaded) {
            return new TargetStatus(
                    displayName,
                    defaultDisplayName,
                    baseBlockName,
                    iconStack,
                    Component.translatable("gui.neurolink.remote_terminal_unloaded"),
                    0xFFF5B041,
                    Component.translatable("message.neurolink.remote_interact_unloaded").withStyle(ChatFormatting.GOLD),
                    false
            );
        }

        return new TargetStatus(
                displayName,
                defaultDisplayName,
                baseBlockName,
                iconStack,
                Component.translatable("gui.neurolink.remote_terminal_dist", dist),
                0xFF55EFC4,
                Component.translatable("gui.neurolink.remote_terminal_ready", dist, RemoteInteractRules.getInteractEnergyCost())
                        .withStyle(ChatFormatting.GREEN),
                true
        );
    }

    private record TargetStatus(
            Component displayName,
            Component defaultDisplayName,
            Component baseBlockName,
            ItemStack iconStack,
            Component badgeText,
            int badgeColor,
            Component detailText,
            boolean reachable
    ) {
    }
}
