package com.neurolink.logic;

/**
 * Pure geometry and hit-testing math for the Inventory screen's top tab bar
 * and full-frame Remote Terminal view so layout behavior can be unit tested
 * without bootstrapping Minecraft client GUI classes.
 */
public final class InventoryTerminalLayout {
    public static final int PANEL_WIDTH = 176;
    public static final int PANEL_HEIGHT = 166;

    public static final int TAB_NONE = -1;
    public static final int TAB_BAG = 0;
    public static final int TAB_TERMINAL = 1;

    public static final int TAB_HEIGHT = 19;
    public static final int TAB_GAP = 4;
    public static final int BAG_TAB_X_OFFSET = 4;
    public static final int BAG_TAB_WIDTH = 66;
    public static final int TERMINAL_TAB_X_OFFSET = BAG_TAB_X_OFFSET + BAG_TAB_WIDTH + TAB_GAP;
    public static final int TERMINAL_TAB_WIDTH = 98;

    public static final int HEADER_HEIGHT = 20;
    public static final int VISIBLE_ROWS = RemoteInteractBindings.MAX_BINDINGS;
    public static final int MAX_ROWS = VISIBLE_ROWS;
    public static final int SCROLLBAR_X_OFFSET = 172;
    public static final int SCROLLBAR_WIDTH = 2;
    public static final int SCROLLBAR_HEIGHT = 125;
    public static final int ROW_X_OFFSET = 6;
    public static final int ROW_WIDTH = 164;
    public static final int ROWS_TOP_OFFSET = 23;
    public static final int ROW_HEIGHT = 20;
    public static final int ROW_PITCH = 21;

    public static final int UNBIND_BTN_SIZE = 12;
    public static final int UNBIND_BTN_X_OFFSET = ROW_X_OFFSET + ROW_WIDTH - UNBIND_BTN_SIZE - 3;
    public static final int UNBIND_BTN_Y_IN_ROW = 4;

    private InventoryTerminalLayout() {
    }

    public static int getTabY(int panelY) {
        return getTabY(panelY, 0);
    }

    public static int getTabY(int panelY, int offsetY) {
        return panelY - TAB_HEIGHT + offsetY;
    }

    public static int getBagTabX(int panelX) {
        return getBagTabX(panelX, 0);
    }

    public static int getBagTabX(int panelX, int offsetX) {
        return panelX + BAG_TAB_X_OFFSET + offsetX;
    }

    public static int getTerminalTabX(int panelX) {
        return getTerminalTabX(panelX, 0);
    }

    public static int getTerminalTabX(int panelX, int offsetX) {
        return panelX + TERMINAL_TAB_X_OFFSET + offsetX;
    }

    public static int getRowX(int panelX) {
        return panelX + ROW_X_OFFSET;
    }

    public static int getRowY(int panelY, int rowIndex) {
        return panelY + ROWS_TOP_OFFSET + rowIndex * ROW_PITCH;
    }

    public static int getUnbindButtonX(int panelX) {
        return panelX + UNBIND_BTN_X_OFFSET;
    }

    public static int getUnbindButtonY(int panelY, int rowIndex) {
        return getRowY(panelY, rowIndex) + UNBIND_BTN_Y_IN_ROW;
    }

    public static boolean isPointWithinRect(double mouseX, double mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < (x + width) && mouseY >= y && mouseY < (y + height);
    }

    public static boolean isPointInPanel(double mouseX, double mouseY, int panelX, int panelY) {
        return isPointWithinRect(mouseX, mouseY, panelX, panelY, PANEL_WIDTH, PANEL_HEIGHT);
    }

    public static int hitTestTab(double mouseX, double mouseY, int panelX, int panelY) {
        return hitTestTab(mouseX, mouseY, panelX, panelY, 0, 0);
    }

    public static int hitTestTab(double mouseX, double mouseY, int panelX, int panelY, int offsetX, int offsetY) {
        int tabY = getTabY(panelY, offsetY);
        if (isPointWithinRect(mouseX, mouseY, getBagTabX(panelX, offsetX), tabY, BAG_TAB_WIDTH, TAB_HEIGHT)) {
            return TAB_BAG;
        }
        if (isPointWithinRect(mouseX, mouseY, getTerminalTabX(panelX, offsetX), tabY, TERMINAL_TAB_WIDTH, TAB_HEIGHT)) {
            return TAB_TERMINAL;
        }
        return TAB_NONE;
    }

    public static boolean isPointInTabStrip(double mouseX, double mouseY, int panelX, int panelY) {
        return isPointInTabStrip(mouseX, mouseY, panelX, panelY, 0, 0);
    }

    public static boolean isPointInTabStrip(double mouseX, double mouseY, int panelX, int panelY, int offsetX, int offsetY) {
        return hitTestTab(mouseX, mouseY, panelX, panelY, offsetX, offsetY) != TAB_NONE;
    }

    public static int clampScrollOffset(int scrollOffset, int totalEntries) {
        int maxScroll = Math.max(0, totalEntries - VISIBLE_ROWS);
        return Math.max(0, Math.min(scrollOffset, maxScroll));
    }

    public static int hitTestRow(double mouseX, double mouseY, int panelX, int panelY, int entryCount) {
        return hitTestVisualRow(mouseX, mouseY, panelX, panelY, Math.min(Math.max(0, entryCount), VISIBLE_ROWS));
    }

    public static int hitTestVisualRow(double mouseX, double mouseY, int panelX, int panelY, int visibleCount) {
        int clampedVisible = Math.min(Math.max(0, visibleCount), VISIBLE_ROWS);
        int rowX = getRowX(panelX);
        for (int i = 0; i < clampedVisible; i++) {
            int rowY = getRowY(panelY, i);
            if (isPointWithinRect(mouseX, mouseY, rowX, rowY, ROW_WIDTH, ROW_HEIGHT)) {
                return i;
            }
        }
        return -1;
    }

    public static boolean isUnbindButtonHit(double mouseX, double mouseY, int panelX, int panelY, int rowIndex, int entryCount) {
        int visibleCount = Math.min(Math.max(0, entryCount), VISIBLE_ROWS);
        if (rowIndex < 0 || rowIndex >= visibleCount) {
            return false;
        }
        return isPointWithinRect(
                mouseX,
                mouseY,
                getUnbindButtonX(panelX),
                getUnbindButtonY(panelY, rowIndex),
                UNBIND_BTN_SIZE,
                UNBIND_BTN_SIZE
        );
    }
}
