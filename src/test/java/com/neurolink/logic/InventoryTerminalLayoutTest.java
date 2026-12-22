package com.neurolink.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class InventoryTerminalLayoutTest {
    @Test
    void topTabsDetectClicksWithinBoundsAndIgnoreGapsOrOutside() {
        int panelX = 120;
        int panelY = 60;
        int tabY = InventoryTerminalLayout.getTabY(panelY);

        assertEquals(InventoryTerminalLayout.TAB_BAG,
                InventoryTerminalLayout.hitTestTab(InventoryTerminalLayout.getBagTabX(panelX) + 10, tabY + 8, panelX, panelY));
        assertTrue(InventoryTerminalLayout.isPointInTabStrip(
                InventoryTerminalLayout.getBagTabX(panelX), tabY, panelX, panelY));

        assertEquals(InventoryTerminalLayout.TAB_TERMINAL,
                InventoryTerminalLayout.hitTestTab(InventoryTerminalLayout.getTerminalTabX(panelX) + 12, tabY + 8, panelX, panelY));
        assertTrue(InventoryTerminalLayout.isPointInTabStrip(
                InventoryTerminalLayout.getTerminalTabX(panelX) + InventoryTerminalLayout.TERMINAL_TAB_WIDTH - 1,
                tabY + InventoryTerminalLayout.TAB_HEIGHT - 1,
                panelX, panelY));

        // 4px gap between Bag and Terminal tabs must not hit either tab
        int gapX = InventoryTerminalLayout.getBagTabX(panelX) + InventoryTerminalLayout.BAG_TAB_WIDTH + 1;
        assertEquals(InventoryTerminalLayout.TAB_NONE,
                InventoryTerminalLayout.hitTestTab(gapX, tabY + 8, panelX, panelY));
        assertFalse(InventoryTerminalLayout.isPointInTabStrip(gapX, tabY + 8, panelX, panelY));

        // Above tab strip or inside main panel must not register as tab hit
        assertFalse(InventoryTerminalLayout.isPointInTabStrip(panelX + 20, tabY - 1, panelX, panelY));
        assertFalse(InventoryTerminalLayout.isPointInTabStrip(panelX + 20, panelY + 1, panelX, panelY));
    }

    @Test
    void sixRowsFitInsidePanelAndHitTestingRespectsEntryCountAndUnbindButton() {
        int panelX = 100;
        int panelY = 40;
        int lastRowBottom = InventoryTerminalLayout.getRowY(panelY, InventoryTerminalLayout.MAX_ROWS - 1)
                + InventoryTerminalLayout.ROW_HEIGHT;
        assertTrue(lastRowBottom < panelY + InventoryTerminalLayout.PANEL_HEIGHT);

        // With 3 entries, rows 0..2 hit and row 3 must not
        assertEquals(0, InventoryTerminalLayout.hitTestRow(
                InventoryTerminalLayout.getRowX(panelX) + 20, InventoryTerminalLayout.getRowY(panelY, 0) + 10, panelX, panelY, 3));
        assertEquals(2, InventoryTerminalLayout.hitTestRow(
                InventoryTerminalLayout.getRowX(panelX) + 20, InventoryTerminalLayout.getRowY(panelY, 2) + 10, panelX, panelY, 3));
        assertEquals(-1, InventoryTerminalLayout.hitTestRow(
                InventoryTerminalLayout.getRowX(panelX) + 20, InventoryTerminalLayout.getRowY(panelY, 3) + 10, panelX, panelY, 3));

        // Gap pixel between row 0 and row 1 must return -1
        int betweenRowsY = InventoryTerminalLayout.getRowY(panelY, 0) + InventoryTerminalLayout.ROW_HEIGHT;
        assertEquals(-1, InventoryTerminalLayout.hitTestRow(
                InventoryTerminalLayout.getRowX(panelX) + 20, betweenRowsY, panelX, panelY, 6));

        // Unbind button hit testing for row 5 (6th slot)
        int unbindX = InventoryTerminalLayout.getUnbindButtonX(panelX);
        int unbindY = InventoryTerminalLayout.getUnbindButtonY(panelY, 5);
        assertTrue(InventoryTerminalLayout.isUnbindButtonHit(unbindX + 5, unbindY + 5, panelX, panelY, 5, 6));
        assertFalse(InventoryTerminalLayout.isUnbindButtonHit(unbindX - 2, unbindY + 5, panelX, panelY, 5, 6));
        assertFalse(InventoryTerminalLayout.isUnbindButtonHit(unbindX + 5, unbindY + 5, panelX, panelY, 5, 5));

        assertTrue(InventoryTerminalLayout.isPointInPanel(panelX + 50, panelY + 100, panelX, panelY));
        assertFalse(InventoryTerminalLayout.isPointInPanel(panelX + InventoryTerminalLayout.PANEL_WIDTH, panelY + 100, panelX, panelY));
    }

    @Test
    void scrollOffsetClampsCleanlyForExpandedBindingCapacities() {
        assertEquals(0, InventoryTerminalLayout.clampScrollOffset(3, 6));
        assertEquals(0, InventoryTerminalLayout.clampScrollOffset(-2, 10));
        assertEquals(4, InventoryTerminalLayout.clampScrollOffset(4, 10));
        assertEquals(4, InventoryTerminalLayout.clampScrollOffset(9, 10));
        assertEquals(6, InventoryTerminalLayout.clampScrollOffset(9, 12));
    }

    @Test
    void topTabOffsetsShiftDrawingAndHitTestingConsistently() {
        int panelX = 120;
        int panelY = 60;
        int offsetX = -24;
        int offsetY = 12;

        int shiftedBagX = InventoryTerminalLayout.getBagTabX(panelX, offsetX);
        int shiftedTermX = InventoryTerminalLayout.getTerminalTabX(panelX, offsetX);
        int shiftedTabY = InventoryTerminalLayout.getTabY(panelY, offsetY);

        assertEquals(InventoryTerminalLayout.getBagTabX(panelX) + offsetX, shiftedBagX);
        assertEquals(InventoryTerminalLayout.getTerminalTabX(panelX) + offsetX, shiftedTermX);
        assertEquals(InventoryTerminalLayout.getTabY(panelY) + offsetY, shiftedTabY);

        // Original unshifted spot no longer hits when offset moves it away
        assertEquals(InventoryTerminalLayout.TAB_NONE,
                InventoryTerminalLayout.hitTestTab(
                        InventoryTerminalLayout.getBagTabX(panelX) + 5,
                        InventoryTerminalLayout.getTabY(panelY) + 2,
                        panelX, panelY, offsetX, offsetY));
        assertFalse(InventoryTerminalLayout.isPointInTabStrip(
                InventoryTerminalLayout.getBagTabX(panelX) + 5,
                InventoryTerminalLayout.getTabY(panelY) + 2,
                panelX, panelY, offsetX, offsetY));

        // Shifted coordinates hit cleanly across both tabs and still reject the 4px gap
        assertEquals(InventoryTerminalLayout.TAB_BAG,
                InventoryTerminalLayout.hitTestTab(shiftedBagX + 10, shiftedTabY + 8, panelX, panelY, offsetX, offsetY));
        assertEquals(InventoryTerminalLayout.TAB_TERMINAL,
                InventoryTerminalLayout.hitTestTab(shiftedTermX + 10, shiftedTabY + 8, panelX, panelY, offsetX, offsetY));
        assertTrue(InventoryTerminalLayout.isPointInTabStrip(shiftedTermX + 10, shiftedTabY + 8, panelX, panelY, offsetX, offsetY));
        assertEquals(InventoryTerminalLayout.TAB_NONE,
                InventoryTerminalLayout.hitTestTab(shiftedBagX + InventoryTerminalLayout.BAG_TAB_WIDTH + 1, shiftedTabY + 8, panelX, panelY, offsetX, offsetY));
    }
}
