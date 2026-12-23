package com.neurolink.client.screen.config;

import com.neurolink.config.ConfigFormRules;
import com.neurolink.config.ConfigFormRules.FuelDraftEntry;
import com.neurolink.config.ConfigFormRules.FuelRowError;
import com.neurolink.config.ConfigFormRules.FuelValidationResult;
import com.neurolink.config.NeuroLinkConfig.EnergyConfig;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Dedicated AR sub-screen for visually editing {@code energy.chargerFuels}
 * with live item icon preview, syntax/duplicate/range validation, and read-only support.
 */
public class ChargerFuelsConfigScreen extends Screen {
    private static final int ROW_HEIGHT = 22;
    private static final int ROW_PITCH = 26;

    private final @Nullable Screen parent;
    private final boolean readOnly;
    private final Consumer<Map<String, Integer>> onApply;
    private final Map<String, Integer> initialSnapshot;
    private final List<FuelDraftEntry> entries = new ArrayList<>();
    private final List<RowWidgets> rowWidgets = new ArrayList<>();

    private int panelLeft;
    private int panelWidth;
    private int viewportTop;
    private int viewportBottom;
    private int visibleRowsCount = 1;
    private int topRowIndex = 0;

    private FuelValidationResult validation = ConfigFormRules.validateFuelEntries(List.of());
    private boolean confirmDiscard = false;
    private boolean focusLastIdOnInit = false;

    private ButtonWidget applyBtn;
    private ButtonWidget cancelBtn;
    private ButtonWidget addBtn;

    private static final class RowWidgets {
        final TextFieldWidget idField;
        final TextFieldWidget valueField;
        final ButtonWidget deleteBtn;

        RowWidgets(TextFieldWidget idField, TextFieldWidget valueField, ButtonWidget deleteBtn) {
            this.idField = idField;
            this.valueField = valueField;
            this.deleteBtn = deleteBtn;
        }
    }

    public ChargerFuelsConfigScreen(
            @Nullable Screen parent,
            Map<String, Integer> currentFuels,
            boolean readOnly,
            Consumer<Map<String, Integer>> onApply
    ) {
        super(Text.translatable("config.neurolink.charger_fuels.title"));
        this.parent = parent;
        this.readOnly = readOnly;
        this.onApply = onApply;
        this.initialSnapshot = new LinkedHashMap<>(currentFuels);
        for (Map.Entry<String, Integer> entry : currentFuels.entrySet()) {
            this.entries.add(new FuelDraftEntry(entry.getKey(), Integer.toString(entry.getValue())));
        }
    }

    private boolean isDirty() {
        if (readOnly) {
            return false;
        }
        if (!validation.allValid()) {
            return true;
        }
        return !initialSnapshot.equals(ConfigFormRules.toOrderedFuelMap(entries));
    }

    @Override
    protected void init() {
        super.init();
        rowWidgets.clear();

        panelWidth = Math.min(480, Math.max(296, this.width - 24));
        panelLeft = (this.width - panelWidth) / 2;
        viewportTop = 62;
        viewportBottom = Math.max(viewportTop + ROW_PITCH, this.height - 54);
        visibleRowsCount = Math.max(1, (viewportBottom - viewportTop) / ROW_PITCH);
        topRowIndex = clampTopRow(topRowIndex);

        int valueW = 68;
        int deleteW = 18;
        int idX = panelLeft + 32;
        int rightEdge = panelLeft + panelWidth - 14;
        int deleteX = rightEdge - deleteW;
        int valueX = deleteX - 4 - valueW;
        int idW = Math.max(96, valueX - 6 - idX);

        for (int i = 0; i < entries.size(); i++) {
            final int idx = i;
            FuelDraftEntry entry = entries.get(i);

            TextFieldWidget idField = new TextFieldWidget(this.textRenderer, idX, viewportTop + 2, idW, 18,
                    Text.translatable("config.neurolink.charger_fuels.col_item"));
            idField.setMaxLength(128);
            idField.setText(entry.itemId());
            idField.setUneditableColor(ConfigUiDraw.COLOR_TEXT_MUTED);
            idField.setEditable(!readOnly);
            idField.setChangedListener(text -> {
                entries.set(idx, new FuelDraftEntry(text, entries.get(idx).valueText()));
                confirmDiscard = false;
                revalidateAndUpdateUi();
            });

            TextFieldWidget valueField = new TextFieldWidget(this.textRenderer, valueX, viewportTop + 2, valueW, 18,
                    Text.translatable("config.neurolink.charger_fuels.col_value"));
            valueField.setMaxLength(7);
            valueField.setText(entry.valueText());
            valueField.setUneditableColor(ConfigUiDraw.COLOR_TEXT_MUTED);
            valueField.setEditable(!readOnly);
            valueField.setChangedListener(text -> {
                entries.set(idx, new FuelDraftEntry(entries.get(idx).itemId(), text));
                confirmDiscard = false;
                revalidateAndUpdateUi();
            });

            ButtonWidget deleteBtn = ButtonWidget.builder(Text.literal("×"), btn -> {
                if (readOnly || idx >= entries.size()) {
                    return;
                }
                entries.remove(idx);
                confirmDiscard = false;
                clearAndInit();
            }).dimensions(deleteX, viewportTop + 1, deleteW, 20).build();
            deleteBtn.setTooltip(Tooltip.of(Text.translatable("config.neurolink.charger_fuels.remove_tooltip")));

            addDrawableChild(idField);
            addDrawableChild(valueField);
            addDrawableChild(deleteBtn);
            rowWidgets.add(new RowWidgets(idField, valueField, deleteBtn));
        }

        int toolbarY = this.height - 48;
        addBtn = ButtonWidget.builder(Text.translatable("config.neurolink.charger_fuels.add"), btn -> {
            if (readOnly) {
                return;
            }
            entries.add(new FuelDraftEntry("", "100"));
            topRowIndex = Math.max(0, entries.size() - visibleRowsCount);
            confirmDiscard = false;
            focusLastIdOnInit = true;
            clearAndInit();
        }).dimensions(panelLeft + 10, toolbarY, Math.min(136, panelWidth / 2 - 14), 18).build();
        addBtn.active = !readOnly;
        addDrawableChild(addBtn);

        int footerY = this.height - 26;
        if (readOnly) {
            int btnW = 120;
            cancelBtn = ButtonWidget.builder(Text.translatable("config.neurolink.close"), btn -> finishClose())
                    .dimensions((this.width - btnW) / 2, footerY, btnW, 20)
                    .build();
            addDrawableChild(cancelBtn);
            applyBtn = null;
        } else {
            int btnGap = 6;
            int btnW = Math.min(126, (panelWidth - btnGap * 2) / 3);
            int startX = (this.width - (btnW * 3 + btnGap * 2)) / 2;

            ButtonWidget resetBtn = ButtonWidget.builder(Text.translatable("config.neurolink.reset_defaults"), btn -> {
                entries.clear();
                for (Map.Entry<String, Integer> defEntry : EnergyConfig.DEFAULT_CHARGER_FUELS.entrySet()) {
                    entries.add(new FuelDraftEntry(defEntry.getKey(), Integer.toString(defEntry.getValue())));
                }
                topRowIndex = 0;
                confirmDiscard = false;
                clearAndInit();
            }).dimensions(startX, footerY, btnW, 20).build();
            resetBtn.setTooltip(Tooltip.of(Text.translatable("config.neurolink.charger_fuels.reset_tooltip")));
            addDrawableChild(resetBtn);

            cancelBtn = ButtonWidget.builder(Text.translatable("config.neurolink.cancel"), btn -> requestClose())
                    .dimensions(startX + btnW + btnGap, footerY, btnW, 20)
                    .build();
            addDrawableChild(cancelBtn);

            applyBtn = ButtonWidget.builder(Text.translatable("config.neurolink.charger_fuels.apply"), btn -> applyAndClose())
                    .dimensions(startX + (btnW + btnGap) * 2, footerY, btnW, 20)
                    .build();
            addDrawableChild(applyBtn);
        }

        updateRowVisibilityAndPositions();
        revalidateAndUpdateUi();

        if (focusLastIdOnInit && !rowWidgets.isEmpty()) {
            focusLastIdOnInit = false;
            this.setFocused(rowWidgets.get(rowWidgets.size() - 1).idField);
        }
    }

    private int clampTopRow(int candidate) {
        int maxTop = Math.max(0, entries.size() - visibleRowsCount);
        return MathHelper.clamp(candidate, 0, maxTop);
    }

    private void updateRowVisibilityAndPositions() {
        for (int i = 0; i < rowWidgets.size(); i++) {
            RowWidgets rw = rowWidgets.get(i);
            int rel = i - topRowIndex;
            boolean visible = rel >= 0 && rel < visibleRowsCount;
            int ry = viewportTop + rel * ROW_PITCH;
            rw.idField.setY(ry + 2);
            rw.idField.setVisible(visible);
            rw.idField.active = visible && !readOnly;
            rw.idField.setEditable(visible && !readOnly);

            rw.valueField.setY(ry + 2);
            rw.valueField.setVisible(visible);
            rw.valueField.active = visible && !readOnly;
            rw.valueField.setEditable(visible && !readOnly);

            rw.deleteBtn.setY(ry + 1);
            rw.deleteBtn.visible = visible;
            rw.deleteBtn.active = visible && !readOnly;
        }
    }

    private void revalidateAndUpdateUi() {
        validation = ConfigFormRules.validateFuelEntries(entries);
        List<FuelRowError> errs = validation.rowErrors();
        for (int i = 0; i < rowWidgets.size() && i < errs.size(); i++) {
            RowWidgets rw = rowWidgets.get(i);
            FuelRowError err = errs.get(i);
            boolean idErr = err == FuelRowError.EMPTY_ID || err == FuelRowError.INVALID_ID || err == FuelRowError.DUPLICATE_ID;
            boolean valErr = err == FuelRowError.INVALID_VALUE || err == FuelRowError.OUT_OF_RANGE;
            rw.idField.setEditableColor(idErr ? ConfigUiDraw.COLOR_RED : ConfigUiDraw.COLOR_TEXT_MAIN);
            rw.valueField.setEditableColor(valErr ? ConfigUiDraw.COLOR_RED : ConfigUiDraw.COLOR_TEXT_MAIN);
            if (err != FuelRowError.NONE) {
                Text errTip = errorText(err);
                rw.idField.setTooltip(idErr ? Tooltip.of(errTip) : null);
                rw.valueField.setTooltip(valErr ? Tooltip.of(errTip) : null);
            } else {
                rw.idField.setTooltip(null);
                rw.valueField.setTooltip(null);
            }
        }
        if (applyBtn != null) {
            applyBtn.active = validation.allValid();
        }
        if (cancelBtn != null && !readOnly) {
            cancelBtn.setMessage(Text.translatable(confirmDiscard
                    ? "config.neurolink.discard_confirm"
                    : "config.neurolink.cancel"));
        }
    }

    private static Text errorText(FuelRowError err) {
        return switch (err) {
            case EMPTY_ID -> Text.translatable("config.neurolink.charger_fuels.err_empty_id");
            case INVALID_ID -> Text.translatable("config.neurolink.charger_fuels.err_invalid_id");
            case DUPLICATE_ID -> Text.translatable("config.neurolink.charger_fuels.err_duplicate_id");
            case INVALID_VALUE -> Text.translatable("config.neurolink.charger_fuels.err_invalid_value");
            case OUT_OF_RANGE -> Text.translatable("config.neurolink.charger_fuels.err_out_of_range",
                    EnergyConfig.MIN_FUEL_VALUE, EnergyConfig.MAX_FUEL_VALUE);
            case NONE -> Text.empty();
        };
    }

    private void applyAndClose() {
        revalidateAndUpdateUi();
        if (!validation.allValid()) {
            return;
        }
        onApply.accept(ConfigFormRules.toOrderedFuelMap(entries));
        finishClose();
    }

    private void requestClose() {
        if (!readOnly && isDirty() && !confirmDiscard) {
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
                && entries.size() > visibleRowsCount) {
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
        for (RowWidgets rw : rowWidgets) {
            if (rw.idField.isVisible()) {
                rw.idField.tick();
                rw.valueField.tick();
            }
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context);

        ConfigUiDraw.drawChamferedPanel(
                context, panelLeft - 2, 16, panelWidth + 4, this.height - 46,
                6, ConfigUiDraw.COLOR_BG_OUTER, ConfigUiDraw.COLOR_CYAN_DIM
        );
        ConfigUiDraw.drawChamferedPanel(
                context, panelLeft, 18, panelWidth, this.height - 50,
                5, ConfigUiDraw.COLOR_BG_PANEL, ConfigUiDraw.COLOR_BORDER_IDLE
        );
        ConfigUiDraw.drawCornerTicks(context, panelLeft, 18, panelWidth, this.height - 50, 22, ConfigUiDraw.COLOR_CYAN);

        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 6, ConfigUiDraw.COLOR_TEXT_MAIN);

        // Status banner
        int bannerY = 23;
        if (readOnly) {
            context.fill(panelLeft + 8, bannerY, panelLeft + panelWidth - 8, bannerY + 14, ConfigUiDraw.COLOR_BG_BANNER_WARN);
            context.drawCenteredTextWithShadow(this.textRenderer,
                    Text.translatable("config.neurolink.readonly_banner"), this.width / 2, bannerY + 3, ConfigUiDraw.COLOR_AMBER);
        } else if (!validation.allValid()) {
            context.fill(panelLeft + 8, bannerY, panelLeft + panelWidth - 8, bannerY + 14, ConfigUiDraw.COLOR_BG_BANNER_ERROR);
            context.drawCenteredTextWithShadow(this.textRenderer,
                    Text.translatable("config.neurolink.invalid_blocks_save_hint"), this.width / 2, bannerY + 3, ConfigUiDraw.COLOR_RED);
        } else if (confirmDiscard) {
            context.fill(panelLeft + 8, bannerY, panelLeft + panelWidth - 8, bannerY + 14, ConfigUiDraw.COLOR_BG_BANNER_WARN);
            context.drawCenteredTextWithShadow(this.textRenderer,
                    Text.translatable("config.neurolink.discard_confirm_banner"), this.width / 2, bannerY + 3, ConfigUiDraw.COLOR_AMBER);
        } else {
            context.drawCenteredTextWithShadow(this.textRenderer,
                    Text.translatable("config.neurolink.charger_fuels.hint"), this.width / 2, bannerY + 3, ConfigUiDraw.COLOR_CYAN_SOFT);
        }

        // Column headers
        int valueW = 68;
        int deleteW = 18;
        int rightEdge = panelLeft + panelWidth - 14;
        int valueX = rightEdge - deleteW - 4 - valueW;
        context.fill(panelLeft + 8, 43, panelLeft + panelWidth - 8, 44, ConfigUiDraw.COLOR_CYAN_DIM);
        context.drawTextWithShadow(this.textRenderer,
                Text.translatable("config.neurolink.charger_fuels.col_item"), panelLeft + 32, 48, ConfigUiDraw.COLOR_CYAN_SOFT);
        context.drawTextWithShadow(this.textRenderer,
                Text.translatable("config.neurolink.charger_fuels.col_value"), valueX, 48, ConfigUiDraw.COLOR_CYAN_SOFT);

        // Count summary on bottom toolbar row
        Text countText = Text.translatable("config.neurolink.charger_fuels.count", entries.size());
        int cw = this.textRenderer.getWidth(countText);
        context.drawTextWithShadow(this.textRenderer, countText, panelLeft + panelWidth - cw - 12, this.height - 43, ConfigUiDraw.COLOR_TEXT_MUTED);

        Text hoveredTooltip = null;
        if (entries.isEmpty()) {
            context.drawCenteredTextWithShadow(this.textRenderer,
                    Text.translatable("config.neurolink.charger_fuels.empty"),
                    this.width / 2, viewportTop + 16, ConfigUiDraw.COLOR_TEXT_MUTED);
        } else {
            List<FuelRowError> errs = validation.rowErrors();
            for (int i = 0; i < entries.size(); i++) {
                int rel = i - topRowIndex;
                if (rel < 0 || rel >= visibleRowsCount) {
                    continue;
                }
                int ry = viewportTop + rel * ROW_PITCH;
                FuelDraftEntry entry = entries.get(i);
                FuelRowError err = i < errs.size() ? errs.get(i) : FuelRowError.NONE;
                boolean rowHovered = mouseX >= panelLeft + 6 && mouseX <= panelLeft + panelWidth - 10
                        && mouseY >= ry && mouseY < ry + ROW_HEIGHT;
                int border = err != FuelRowError.NONE
                        ? ConfigUiDraw.COLOR_RED
                        : (rowHovered ? ConfigUiDraw.COLOR_CYAN : ConfigUiDraw.COLOR_BORDER_IDLE);
                int bg = rowHovered ? ConfigUiDraw.COLOR_BG_ROW_HOVER : ConfigUiDraw.COLOR_BG_ROW;
                context.fill(panelLeft + 6, ry, panelLeft + panelWidth - 10, ry + ROW_HEIGHT, border);
                context.fill(panelLeft + 7, ry + 1, panelLeft + panelWidth - 11, ry + ROW_HEIGHT - 1, bg);

                // Live item preview or amber '?' badge
                int iconX = panelLeft + 11;
                int iconY = ry + 3;
                String trimmedId = entry.itemId().trim();
                Item resolvedItem = resolveRegisteredItem(trimmedId);
                if (resolvedItem != null) {
                    context.drawItem(new ItemStack(resolvedItem), iconX, iconY);
                } else {
                    boolean syntaxOk = EnergyConfig.isValidFuelItemId(trimmedId);
                    int badgeColor = syntaxOk ? ConfigUiDraw.COLOR_AMBER : ConfigUiDraw.COLOR_RED;
                    context.fill(iconX + 1, iconY + 1, iconX + 15, iconY + 15, 0xAA0C141A);
                    context.drawCenteredTextWithShadow(this.textRenderer, syntaxOk ? "?" : "!", iconX + 8, iconY + 4, badgeColor);
                    if (mouseX >= iconX && mouseX <= iconX + 16 && mouseY >= iconY && mouseY <= iconY + 16) {
                        hoveredTooltip = err != FuelRowError.NONE
                                ? errorText(err)
                                : Text.translatable("config.neurolink.charger_fuels.unknown_item");
                    }
                }
            }
        }

        ConfigUiDraw.drawScrollbar(
                context, panelLeft + panelWidth - 6, viewportTop,
                visibleRowsCount * ROW_PITCH - 4, entries.size(), visibleRowsCount, topRowIndex
        );

        super.render(context, mouseX, mouseY, delta);

        if (hoveredTooltip != null) {
            context.drawOrderedTooltip(this.textRenderer, this.textRenderer.wrapLines(hoveredTooltip, 220), mouseX, mouseY);
        }
    }

    private static @Nullable Item resolveRegisteredItem(String itemId) {
        if (itemId == null || itemId.isEmpty() || !EnergyConfig.isValidFuelItemId(itemId)) {
            return null;
        }
        Identifier id = Identifier.tryParse(itemId);
        if (id == null || !Registries.ITEM.containsId(id)) {
            return null;
        }
        Item item = Registries.ITEM.get(id);
        return item == Items.AIR ? null : item;
    }
}
