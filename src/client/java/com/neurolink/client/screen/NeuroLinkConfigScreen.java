package com.neurolink.client.screen;

import com.neurolink.client.screen.config.ChargerFuelsConfigScreen;
import com.neurolink.client.screen.config.ConfigCategoryBuilder;
import com.neurolink.client.screen.config.ConfigCategoryBuilder.Category;
import com.neurolink.client.screen.config.ConfigCategoryBuilder.DraftConfig;
import com.neurolink.client.screen.config.ConfigOptionRows.OptionRow;
import com.neurolink.client.screen.config.ConfigUiDraw;
import com.neurolink.config.NeuroLinkConfig;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.network.ModNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.server.MinecraftServer;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * AR-styled native screen for browsing and editing NeuroLink's 5 configuration categories,
 * featuring section headers, per-row default resets, dirty indicators, invalid-input save
 * protection, two-click discard confirmation, and remote multiplayer read-only enforcement.
 */
public class NeuroLinkConfigScreen extends Screen {
    private static final int ROW_HEIGHT = 22;
    private static final int ROW_PITCH = 26;
    private static final int RESET_BTN_W = 18;

    private final @Nullable Screen parent;
    private final DraftConfig initialDraft;
    private final DraftConfig draft;
    private final List<OptionRow> rows = new ArrayList<>();
    private final List<@Nullable ButtonWidget> rowResetButtons = new ArrayList<>();
    private final List<ButtonWidget> tabButtons = new ArrayList<>();
    private final Category[] categories = Category.values();

    private Category selectedCategory = Category.INTERFACES;
    private int topRowIndex = 0;
    private int panelLeft;
    private int panelWidth;
    private int viewportTop;
    private int viewportBottom;
    private int visibleRowsCount = 1;
    private boolean hasInvalidTextInput = false;
    private boolean confirmDiscard = false;

    private ButtonWidget cancelBtn;
    private ButtonWidget saveBtn;

    public NeuroLinkConfigScreen(@Nullable Screen parent) {
        super(Text.translatable("config.neurolink.title"));
        this.parent = parent;
        this.draft = isRemoteMultiplayer()
                ? DraftConfig.fromConfigs(NeuroLinkConfigManager.getActive(), NeuroLinkConfigManager.getLocal().client())
                : DraftConfig.fromConfigs(NeuroLinkConfigManager.getLocal(), NeuroLinkConfigManager.getLocal().client());
        this.initialDraft = this.draft.copy();
    }

    private boolean isRemoteMultiplayer() {
        MinecraftClient mc = this.client != null ? this.client : MinecraftClient.getInstance();
        return mc != null && mc.world != null && mc.getServer() == null;
    }

    private boolean isCurrentCategoryEditable() {
        return !isRemoteMultiplayer() || !selectedCategory.serverControlled;
    }

    private boolean hasUnsavedChanges() {
        return hasInvalidTextInput || draft.isAnyDirty(initialDraft, isRemoteMultiplayer());
    }

    @Override
    protected void init() {
        super.init();
        rows.clear();
        rowResetButtons.clear();
        tabButtons.clear();

        panelWidth = Math.min(492, Math.max(296, this.width - 24));
        panelLeft = (this.width - panelWidth) / 2;
        boolean remote = isRemoteMultiplayer();
        viewportTop = remote ? 69 : 66;
        viewportBottom = Math.max(viewportTop + ROW_PITCH, this.height - 36);
        visibleRowsCount = Math.max(1, (viewportBottom - viewportTop) / ROW_PITCH);

        int tabCount = categories.length;
        int tabGap = 4;
        int totalGap = tabGap * (tabCount - 1);
        int tabW = (panelWidth - totalGap) / tabCount;
        int tabY = 25;
        for (int i = 0; i < tabCount; i++) {
            Category cat = categories[i];
            int tabX = panelLeft + i * (tabW + tabGap);
            int curW = (i == tabCount - 1) ? (panelLeft + panelWidth - tabX) : tabW;
            boolean activeTab = cat == selectedCategory;
            ButtonWidget tabBtn = ButtonWidget.builder(formatTabLabel(cat, activeTab), btn -> {
                if (hasInvalidTextInput || selectedCategory == cat) {
                    return;
                }
                selectedCategory = cat;
                topRowIndex = 0;
                confirmDiscard = false;
                clearAndInit();
            }).dimensions(tabX, tabY, curW, 18).build();
            if (activeTab) {
                tabBtn.active = false;
            }
            tabButtons.add(tabBtn);
            addDrawableChild(tabBtn);
        }

        boolean editable = isCurrentCategoryEditable();
        boolean readOnlyGameplay = remote && selectedCategory.serverControlled;
        rows.addAll(ConfigCategoryBuilder.buildRows(
                selectedCategory,
                draft,
                readOnlyGameplay,
                this::onDraftStateChanged,
                this::openChargerFuelsScreen
        ));
        topRowIndex = clampTopRow(topRowIndex);

        int controlW = getControlWidth();
        int resetX = panelLeft + panelWidth - 10 - RESET_BTN_W;
        int controlRight = resetX - 4;
        int controlX = controlRight - controlW;

        for (OptionRow row : rows) {
            if (row.isHeader()) {
                rowResetButtons.add(null);
                continue;
            }
            row.attachWidgets(this.textRenderer, controlX, controlW, viewportTop, editable);
            for (ClickableWidget w : row.allWidgets()) {
                addDrawableChild(w);
            }
            if (row.supportsReset()) {
                ButtonWidget resetRowBtn = ButtonWidget.builder(Text.literal("↺"), btn -> {
                    if (!editable) {
                        return;
                    }
                    row.resetToDefault();
                }).dimensions(resetX, viewportTop + 1, RESET_BTN_W, 20).build();
                resetRowBtn.setTooltip(Tooltip.of(Text.translatable("config.neurolink.row_reset_tooltip")));
                rowResetButtons.add(resetRowBtn);
                addDrawableChild(resetRowBtn);
            } else {
                rowResetButtons.add(null);
            }
        }
        updateRowVisibilityAndPositions();

        int footerY = this.height - 28;
        int btnGap = 6;
        int btnW = Math.min(130, (panelWidth - btnGap * 2) / 3);
        int startBtnX = (this.width - (btnW * 3 + btnGap * 2)) / 2;

        ButtonWidget resetBtn = ButtonWidget.builder(
                Text.translatable("config.neurolink.reset_defaults"),
                btn -> {
                    if (isRemoteMultiplayer()) {
                        draft.resetClientOnly();
                    } else {
                        draft.resetAll();
                    }
                    confirmDiscard = false;
                    clearAndInit();
                }
        ).dimensions(startBtnX, footerY, btnW, 20).build();
        resetBtn.setTooltip(Tooltip.of(Text.translatable(isRemoteMultiplayer()
                ? "config.neurolink.reset_client_tooltip"
                : "config.neurolink.reset_all_tooltip")));
        addDrawableChild(resetBtn);

        cancelBtn = ButtonWidget.builder(
                Text.translatable("config.neurolink.cancel"),
                btn -> requestClose()
        ).dimensions(startBtnX + btnW + btnGap, footerY, btnW, 20).build();
        addDrawableChild(cancelBtn);

        saveBtn = ButtonWidget.builder(
                Text.translatable("config.neurolink.save_close"),
                btn -> saveAndClose()
        ).dimensions(startBtnX + (btnW + btnGap) * 2, footerY, btnW, 20).build();
        addDrawableChild(saveBtn);

        refreshControlStates();
    }

    private Text formatTabLabel(Category cat, boolean activeTab) {
        boolean dirty = (!isRemoteMultiplayer() || !cat.serverControlled) && draft.isCategoryDirty(cat, initialDraft);
        String prefix = (activeTab ? "> " : "") + (dirty ? "• " : "");
        return prefix.isEmpty() ? cat.displayName() : Text.literal(prefix).append(cat.displayName());
    }

    private void openChargerFuelsScreen() {
        if (this.client == null) {
            return;
        }
        boolean readOnly = isRemoteMultiplayer();
        this.client.setScreen(new ChargerFuelsConfigScreen(
                this,
                draft.chargerFuels,
                readOnly,
                updated -> {
                    draft.chargerFuels = new LinkedHashMap<>(updated);
                    confirmDiscard = false;
                }
        ));
    }

    private int getControlWidth() {
        return Math.min(136, Math.max(88, (panelWidth - 40) / 3));
    }

    private void onDraftStateChanged() {
        confirmDiscard = false;
        refreshControlStates();
    }

    private void refreshControlStates() {
        boolean anyInvalid = false;
        for (OptionRow row : rows) {
            if (!row.isValid()) {
                anyInvalid = true;
                break;
            }
        }
        hasInvalidTextInput = anyInvalid;

        boolean editable = isCurrentCategoryEditable();
        for (int i = 0; i < rows.size() && i < rowResetButtons.size(); i++) {
            OptionRow row = rows.get(i);
            ButtonWidget rb = rowResetButtons.get(i);
            if (rb != null) {
                int rel = i - topRowIndex;
                boolean visible = rel >= 0 && rel < visibleRowsCount;
                rb.visible = visible;
                rb.active = visible && editable && row.isModified();
            }
        }

        for (int i = 0; i < tabButtons.size(); i++) {
            Category cat = categories[i];
            ButtonWidget tabBtn = tabButtons.get(i);
            boolean activeTab = cat == selectedCategory;
            tabBtn.setMessage(formatTabLabel(cat, activeTab));
            if (activeTab) {
                tabBtn.active = false;
                tabBtn.setTooltip(null);
            } else if (hasInvalidTextInput) {
                tabBtn.active = false;
                tabBtn.setTooltip(Tooltip.of(Text.translatable("config.neurolink.switch_tab_blocked_tooltip")));
            } else {
                tabBtn.active = true;
                tabBtn.setTooltip(null);
            }
        }

        if (saveBtn != null) {
            saveBtn.active = !hasInvalidTextInput;
            saveBtn.setTooltip(hasInvalidTextInput
                    ? Tooltip.of(Text.translatable("config.neurolink.invalid_blocks_save_hint"))
                    : null);
        }
        if (cancelBtn != null) {
            cancelBtn.setMessage(Text.translatable(confirmDiscard
                    ? "config.neurolink.discard_confirm"
                    : "config.neurolink.cancel"));
        }
    }

    private int clampTopRow(int candidate) {
        int maxTop = Math.max(0, rows.size() - visibleRowsCount);
        return MathHelper.clamp(candidate, 0, maxTop);
    }

    private void updateRowVisibilityAndPositions() {
        boolean editable = isCurrentCategoryEditable();
        int resetX = panelLeft + panelWidth - 10 - RESET_BTN_W;
        int controlRight = resetX - 4;
        for (int i = 0; i < rows.size(); i++) {
            OptionRow row = rows.get(i);
            int rel = i - topRowIndex;
            boolean visible = rel >= 0 && rel < visibleRowsCount;
            int ry = viewportTop + rel * ROW_PITCH;
            if (!row.isHeader()) {
                row.layout(controlRight, ry, visible, editable);
            }
            ButtonWidget rb = rowResetButtons.get(i);
            if (rb != null) {
                rb.setX(resetX);
                rb.setY(ry + 1);
                rb.visible = visible;
                rb.active = visible && editable && row.isModified();
            }
        }
        refreshControlStates();
    }

    private void saveAndClose() {
        refreshControlStates();
        if (hasInvalidTextInput) {
            return;
        }
        if (isRemoteMultiplayer()) {
            NeuroLinkConfigManager.saveClientOnly(draft.toClientConfig());
            finishClose();
            return;
        }

        NeuroLinkConfig built = draft.toConfig();
        NeuroLinkConfig saved = NeuroLinkConfigManager.saveLocal(built);
        MinecraftClient mc = this.client != null ? this.client : MinecraftClient.getInstance();
        if (mc != null && mc.getServer() != null) {
            MinecraftServer integrated = mc.getServer();
            NeuroLinkConfig.ServerSyncSnapshot syncSnapshot = saved.toServerSyncSnapshot();
            NeuroLinkConfigManager.applyServerSync(syncSnapshot);
            integrated.execute(() -> {
                NeuroLinkConfigManager.applyServerSync(syncSnapshot);
                ModNetworking.broadcastConfigSync(integrated, syncSnapshot);
            });
        }
        finishClose();
    }

    private void requestClose() {
        if (hasUnsavedChanges() && !confirmDiscard) {
            confirmDiscard = true;
            if (cancelBtn != null) {
                cancelBtn.setMessage(Text.translatable("config.neurolink.discard_confirm"));
            }
            return;
        }
        finishClose();
    }

    private void finishClose() {
        if (this.client != null) {
            this.client.setScreen(parent);
        }
    }

    @Override
    public void close() {
        requestClose();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (mouseX >= panelLeft && mouseX <= panelLeft + panelWidth
                && mouseY >= viewportTop && mouseY <= viewportBottom
                && rows.size() > visibleRowsCount) {
            int delta = amount > 0 ? -1 : (amount < 0 ? 1 : 0);
            if (delta != 0) {
                int next = clampTopRow(topRowIndex + delta);
                if (next != topRowIndex) {
                    topRowIndex = next;
                    updateRowVisibilityAndPositions();
                    return true;
                }
            }
        }
        return super.mouseScrolled(mouseX, mouseY, amount);
    }

    @Override
    public void tick() {
        super.tick();
        for (OptionRow row : rows) {
            row.tick();
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context);

        ConfigUiDraw.drawChamferedPanel(
                context, panelLeft - 2, 17, panelWidth + 4, this.height - 48,
                6, ConfigUiDraw.COLOR_BG_OUTER, ConfigUiDraw.COLOR_CYAN_DIM
        );
        ConfigUiDraw.drawChamferedPanel(
                context, panelLeft, 19, panelWidth, this.height - 52,
                5, ConfigUiDraw.COLOR_BG_PANEL, ConfigUiDraw.COLOR_BORDER_IDLE
        );
        ConfigUiDraw.drawCornerTicks(context, panelLeft, 19, panelWidth, this.height - 52, 24, ConfigUiDraw.COLOR_CYAN);
        context.fill(panelLeft + 4, 46, panelLeft + panelWidth - 4, 47, ConfigUiDraw.COLOR_CYAN_DIM);

        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 7, ConfigUiDraw.COLOR_TEXT_MAIN);

        // Unified contextual banner strip
        int bannerY = 49;
        if (hasInvalidTextInput) {
            context.fill(panelLeft + 6, bannerY, panelLeft + panelWidth - 6, bannerY + 14, ConfigUiDraw.COLOR_BG_BANNER_ERROR);
            context.drawCenteredTextWithShadow(this.textRenderer,
                    Text.translatable("config.neurolink.invalid_blocks_save_hint"),
                    this.width / 2, bannerY + 3, ConfigUiDraw.COLOR_RED);
        } else if (confirmDiscard) {
            context.fill(panelLeft + 6, bannerY, panelLeft + panelWidth - 6, bannerY + 14, ConfigUiDraw.COLOR_BG_BANNER_WARN);
            context.drawCenteredTextWithShadow(this.textRenderer,
                    Text.translatable("config.neurolink.discard_confirm_banner"),
                    this.width / 2, bannerY + 3, ConfigUiDraw.COLOR_AMBER);
        } else if (isRemoteMultiplayer()) {
            Text banner = selectedCategory.serverControlled
                    ? Text.translatable("config.neurolink.readonly_banner")
                    : Text.translatable("config.neurolink.client_tab_editable_hint");
            int col = selectedCategory.serverControlled ? ConfigUiDraw.COLOR_AMBER : ConfigUiDraw.COLOR_GREEN;
            int bg = selectedCategory.serverControlled ? ConfigUiDraw.COLOR_BG_BANNER_WARN : ConfigUiDraw.COLOR_BG_BANNER_OK;
            context.fill(panelLeft + 6, bannerY, panelLeft + panelWidth - 6, bannerY + 14, bg);
            context.drawCenteredTextWithShadow(this.textRenderer, banner, this.width / 2, bannerY + 3, col);
        } else if (hasUnsavedChanges()) {
            context.fill(panelLeft + 6, bannerY, panelLeft + panelWidth - 6, bannerY + 14, ConfigUiDraw.COLOR_BG_HEADER);
            context.drawCenteredTextWithShadow(this.textRenderer,
                    Text.translatable("config.neurolink.unsaved_changes_hint"),
                    this.width / 2, bannerY + 3, ConfigUiDraw.COLOR_CYAN_SOFT);
        }

        int controlW = getControlWidth();
        int rightReserved = controlW + RESET_BTN_W + 22;
        int labelMaxW = panelWidth - rightReserved - 18;
        Text hoveredTooltip = null;

        for (int i = 0; i < rows.size(); i++) {
            int rel = i - topRowIndex;
            if (rel < 0 || rel >= visibleRowsCount) {
                continue;
            }
            OptionRow row = rows.get(i);
            int ry = viewportTop + rel * ROW_PITCH;
            if (row.isHeader()) {
                int labelY = ry + 8;
                context.fill(panelLeft + 8, ry + 19, panelLeft + panelWidth - 10, ry + 20, ConfigUiDraw.COLOR_CYAN_DIM);
                context.fill(panelLeft + 8, ry + 10, panelLeft + 10, ry + 17, ConfigUiDraw.COLOR_CYAN);
                context.drawTextWithShadow(this.textRenderer, row.label(), panelLeft + 14, labelY, ConfigUiDraw.COLOR_CYAN_SOFT);
                continue;
            }

            boolean rowHovered = mouseX >= panelLeft + 6 && mouseX <= panelLeft + panelWidth - 10
                    && mouseY >= ry && mouseY < ry + ROW_HEIGHT;
            int bg = rowHovered ? ConfigUiDraw.COLOR_BG_ROW_HOVER : ConfigUiDraw.COLOR_BG_ROW;
            int border = !row.isValid()
                    ? ConfigUiDraw.COLOR_RED
                    : (rowHovered ? ConfigUiDraw.COLOR_CYAN : ConfigUiDraw.COLOR_BORDER_IDLE);

            context.fill(panelLeft + 6, ry, panelLeft + panelWidth - 10, ry + ROW_HEIGHT, border);
            context.fill(panelLeft + 7, ry + 1, panelLeft + panelWidth - 11, ry + ROW_HEIGHT - 1, bg);
            if (row.isModified() && isCurrentCategoryEditable()) {
                context.fill(panelLeft + 7, ry + 1, panelLeft + 9, ry + ROW_HEIGHT - 1, ConfigUiDraw.COLOR_CYAN);
            }

            String rawLabel = row.label().getString();
            String trimmedLabel = this.textRenderer.getWidth(rawLabel) > labelMaxW
                    ? this.textRenderer.trimToWidth(rawLabel, Math.max(20, labelMaxW - this.textRenderer.getWidth("..."))) + "..."
                    : rawLabel;
            int labelColor = isCurrentCategoryEditable() ? ConfigUiDraw.COLOR_TEXT_MAIN : ConfigUiDraw.COLOR_TEXT_MUTED;
            context.drawTextWithShadow(this.textRenderer, trimmedLabel, panelLeft + 13, ry + 7, labelColor);

            if (rowHovered && mouseX < panelLeft + panelWidth - rightReserved) {
                hoveredTooltip = row.tooltip();
            }
        }

        ConfigUiDraw.drawScrollbar(
                context, panelLeft + panelWidth - 6, viewportTop,
                visibleRowsCount * ROW_PITCH - 4, rows.size(), visibleRowsCount, topRowIndex
        );

        super.render(context, mouseX, mouseY, delta);

        if (hoveredTooltip != null) {
            context.drawOrderedTooltip(this.textRenderer, this.textRenderer.wrapLines(hoveredTooltip, 220), mouseX, mouseY);
        }
    }
}
