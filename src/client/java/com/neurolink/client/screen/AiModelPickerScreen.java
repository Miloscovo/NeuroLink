package com.neurolink.client.screen;

import com.neurolink.client.hud.ArDrawHelper;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.MathHelper;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Searchable, scrollable modal picker for selecting an available OpenAI-compatible model ID
 * fetched dynamically from the configured endpoint.
 */
public class AiModelPickerScreen extends Screen {
    private static final int ROW_H = 20;
    private static final int ROW_PITCH = 22;

    private final @Nullable Screen parent;
    private final List<String> allModels;
    private final String currentModel;
    private final Consumer<String> onSelect;

    private final List<String> filtered = new ArrayList<>();
    private final List<ButtonWidget> rowButtons = new ArrayList<>();
    private TextFieldWidget searchField;
    private int scrollTop = 0;
    private int boxLeft;
    private int boxTop;
    private int boxW;
    private int boxH;
    private int listTop;
    private int listBottom;
    private int visibleRows = 1;

    public AiModelPickerScreen(
            @Nullable Screen parent,
            List<String> models,
            String currentModel,
            Consumer<String> onSelect
    ) {
        super(Text.translatable("gui.neurolink.ai_model_picker_title"));
        this.parent = parent;
        this.allModels = models == null ? List.of() : List.copyOf(models);
        this.currentModel = currentModel == null ? "" : currentModel.trim();
        this.onSelect = onSelect;
    }

    @Override
    protected void init() {
        super.init();
        rowButtons.clear();

        this.boxW = Math.min(340, Math.max(220, this.width - 24));
        this.boxH = Math.min(240, Math.max(150, this.height - 24));
        this.boxLeft = (this.width - this.boxW) / 2;
        this.boxTop = (this.height - this.boxH) / 2;

        String prevQuery = searchField != null ? searchField.getText() : "";
        searchField = new TextFieldWidget(
                this.textRenderer,
                this.boxLeft + 12,
                this.boxTop + 26,
                this.boxW - 24,
                18,
                Text.translatable("gui.neurolink.ai_model_picker_search")
        );
        searchField.setMaxLength(128);
        searchField.setText(prevQuery);
        searchField.setPlaceholder(Text.translatable("gui.neurolink.ai_model_picker_search").formatted(Formatting.DARK_GRAY));
        searchField.setEditableColor(0xFFE4FAFA);
        searchField.setChangedListener(q -> {
            scrollTop = 0;
            rebuildFilter(q);
            refreshListButtons();
        });
        addDrawableChild(searchField);
        setInitialFocus(searchField);

        this.listTop = this.boxTop + 50;
        this.listBottom = this.boxTop + this.boxH - 32;
        this.visibleRows = Math.max(1, (this.listBottom - this.listTop) / ROW_PITCH);

        rebuildFilter(prevQuery);
        for (int i = 0; i < visibleRows; i++) {
            final int slot = i;
            ButtonWidget btn = addDrawableChild(ButtonWidget.builder(
                    Text.empty(),
                    b -> {
                        int idx = scrollTop + slot;
                        if (idx >= 0 && idx < filtered.size()) {
                            String chosen = filtered.get(idx);
                            if (onSelect != null) {
                                onSelect.accept(chosen);
                            }
                            close();
                        }
                    }
            ).dimensions(this.boxLeft + 12, this.listTop + i * ROW_PITCH, this.boxW - 28, ROW_H).build());
            rowButtons.add(btn);
        }
        refreshListButtons();

        addDrawableChild(ButtonWidget.builder(
                Text.translatable("gui.neurolink.aibuild_close"),
                b -> close()
        ).dimensions(this.boxLeft + (this.boxW - 80) / 2, this.boxTop + this.boxH - 26, 80, 20).build());
    }

    private void rebuildFilter(String query) {
        filtered.clear();
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        for (String model : allModels) {
            if (needle.isEmpty() || model.toLowerCase(Locale.ROOT).contains(needle)) {
                filtered.add(model);
            }
        }
        int maxTop = Math.max(0, filtered.size() - visibleRows);
        scrollTop = MathHelper.clamp(scrollTop, 0, maxTop);
    }

    private void refreshListButtons() {
        for (int i = 0; i < rowButtons.size(); i++) {
            ButtonWidget btn = rowButtons.get(i);
            int idx = scrollTop + i;
            if (idx >= 0 && idx < filtered.size()) {
                String id = filtered.get(idx);
                String label = id.equals(currentModel) ? "> " + id : id;
                int maxW = btn.getWidth() - 10;
                if (this.textRenderer.getWidth(label) > maxW) {
                    label = this.textRenderer.trimToWidth(label, Math.max(20, maxW - this.textRenderer.getWidth("..."))) + "...";
                }
                btn.setMessage(Text.literal(label));
                btn.visible = true;
                btn.active = true;
            } else {
                btn.visible = false;
                btn.active = false;
            }
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (filtered.size() > visibleRows) {
            int delta = amount > 0 ? -1 : (amount < 0 ? 1 : 0);
            if (delta != 0) {
                int maxTop = Math.max(0, filtered.size() - visibleRows);
                int next = MathHelper.clamp(scrollTop + delta, 0, maxTop);
                if (next != scrollTop) {
                    scrollTop = next;
                    refreshListButtons();
                    return true;
                }
            }
        }
        return super.mouseScrolled(mouseX, mouseY, amount);
    }

    @Override
    public void tick() {
        super.tick();
        if (searchField != null) {
            searchField.tick();
        }
    }

    @Override
    public void close() {
        if (this.client != null) {
            this.client.setScreen(parent);
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);
        ArDrawHelper.drawPixelChamferedPanel(
                context, boxLeft, boxTop, boxW, boxH,
                5, 0, 5, 0,
                ArDrawHelper.COLOR_BG_DEEP, ArDrawHelper.COLOR_CYAN
        );

        Text header = Text.translatable("gui.neurolink.ai_model_picker_title");
        context.drawText(this.textRenderer, header, boxLeft + 12, boxTop + 10, ArDrawHelper.COLOR_TEXT_MAIN, false);
        String countText = filtered.size() + " / " + allModels.size();
        int cw = this.textRenderer.getWidth(countText);
        context.drawText(this.textRenderer, countText, boxLeft + boxW - 12 - cw, boxTop + 10, ArDrawHelper.COLOR_CYAN_SOFT, false);

        if (filtered.isEmpty()) {
            Text empty = Text.translatable("gui.neurolink.ai_model_picker_empty");
            context.drawCenteredTextWithShadow(this.textRenderer, empty, boxLeft + boxW / 2, listTop + 18, ArDrawHelper.COLOR_AMBER);
        } else if (filtered.size() > visibleRows) {
            int trackX = boxLeft + boxW - 10;
            int trackH = visibleRows * ROW_PITCH - 2;
            context.fill(trackX, listTop, trackX + 3, listTop + trackH, 0xFF14242E);
            int maxTop = Math.max(1, filtered.size() - visibleRows);
            int thumbH = Math.max(14, Math.round(trackH * (visibleRows / (float) filtered.size())));
            int thumbTravel = Math.max(0, trackH - thumbH);
            int thumbY = listTop + Math.round(thumbTravel * (scrollTop / (float) maxTop));
            context.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, ArDrawHelper.COLOR_CYAN);
        }

        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
