package com.neurolink.client.screen;

import com.neurolink.client.ClientLitematicaHandler;
import com.neurolink.client.hud.ArDrawHelper;
import com.neurolink.logic.SpatialImprintRules;
import com.neurolink.logic.litematica.LitematicaSchematicCodec.Summary;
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
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Searchable, scrollable browser for local {@code .litematic} files across the schematics root directory,
 * featuring asynchronous metadata previews (dimensions, non-air blocks, format version, tier compatibility).
 */
public class LitematicaImportScreen extends Screen {
    private static final int ROW_H = 18;
    private static final int ROW_PITCH = 20;

    private final @Nullable Screen parent;
    private final List<String> allFiles = new ArrayList<>();
    private final List<String> filtered = new ArrayList<>();
    private final List<ButtonWidget> rowButtons = new ArrayList<>();
    private final Map<String, Summary> summaryCache = new ConcurrentHashMap<>();
    private final Map<String, Boolean> inspecting = new ConcurrentHashMap<>();

    private TextFieldWidget searchField;
    private ButtonWidget importBtn;
    private @Nullable String selectedPath;
    private int scrollTop = 0;
    private int boxLeft;
    private int boxTop;
    private int boxW;
    private int boxH;
    private int listTop;
    private int listBottom;
    private int visibleRows = 1;

    public LitematicaImportScreen(@Nullable Screen parent) {
        super(Text.translatable("gui.neurolink.litematica_import_title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        super.init();
        rowButtons.clear();
        if (allFiles.isEmpty()) {
            reloadFiles();
        }

        this.boxW = Math.min(410, Math.max(240, this.width - 20));
        this.boxH = Math.min(252, Math.max(176, this.height - 20));
        this.boxLeft = (this.width - this.boxW) / 2;
        this.boxTop = (this.height - this.boxH) / 2;

        int pad = 12;
        int refreshW = 42;
        String prevQuery = searchField != null ? searchField.getText() : "";
        searchField = new TextFieldWidget(
                this.textRenderer,
                this.boxLeft + pad,
                this.boxTop + 26,
                this.boxW - pad * 2 - refreshW - 4,
                18,
                Text.translatable("gui.neurolink.litematica_import_search")
        );
        searchField.setMaxLength(128);
        searchField.setText(prevQuery);
        searchField.setPlaceholder(Text.translatable("gui.neurolink.litematica_import_search").formatted(Formatting.DARK_GRAY));
        searchField.setEditableColor(0xFFE4FAFA);
        searchField.setChangedListener(q -> {
            scrollTop = 0;
            rebuildFilter(q);
            refreshButtons();
        });
        addDrawableChild(searchField);
        setInitialFocus(searchField);

        addDrawableChild(ButtonWidget.builder(
                Text.translatable("gui.neurolink.litematica_refresh"),
                btn -> {
                    summaryCache.clear();
                    inspecting.clear();
                    reloadFiles();
                    rebuildFilter(searchField != null ? searchField.getText() : "");
                    refreshButtons();
                }
        ).dimensions(this.boxLeft + this.boxW - pad - refreshW, this.boxTop + 25, refreshW, 20).build());

        this.listTop = this.boxTop + 50;
        int previewReserveH = 68;
        this.listBottom = this.boxTop + this.boxH - previewReserveH;
        this.visibleRows = Math.max(1, (this.listBottom - this.listTop) / ROW_PITCH);

        rebuildFilter(prevQuery);
        for (int i = 0; i < visibleRows; i++) {
            final int slot = i;
            ButtonWidget btn = addDrawableChild(ButtonWidget.builder(
                    Text.empty(),
                    b -> {
                        int idx = scrollTop + slot;
                        if (idx >= 0 && idx < filtered.size()) {
                            selectedPath = filtered.get(idx);
                            triggerInspectIfNeeded(selectedPath);
                            refreshButtons();
                        }
                    }
            ).dimensions(this.boxLeft + pad, this.listTop + i * ROW_PITCH, this.boxW - pad * 2 - 8, ROW_H).build());
            rowButtons.add(btn);
        }

        int btnY = this.boxTop + this.boxH - 26;
        int gap = 6;
        int closeW = 64;
        int importW = this.boxW - pad * 2 - closeW - gap;
        importBtn = addDrawableChild(ButtonWidget.builder(
                Text.translatable("gui.neurolink.litematica_import_confirm"),
                btn -> {
                    if (selectedPath != null) {
                        ClientLitematicaHandler.importFromRelativePath(this.client, selectedPath);
                        close();
                    }
                }
        ).dimensions(this.boxLeft + pad, btnY, importW, 20).build());

        addDrawableChild(ButtonWidget.builder(
                Text.translatable("gui.neurolink.aibuild_close"),
                btn -> close()
        ).dimensions(this.boxLeft + pad + importW + gap, btnY, closeW, 20).build());

        refreshButtons();
    }

    private void reloadFiles() {
        allFiles.clear();
        allFiles.addAll(ClientLitematicaHandler.scanSchematicRelativePaths(this.client));
        if (selectedPath != null && !allFiles.contains(selectedPath)) {
            selectedPath = null;
        }
        if (selectedPath == null && !allFiles.isEmpty()) {
            selectedPath = allFiles.get(0);
            triggerInspectIfNeeded(selectedPath);
        }
    }

    private void rebuildFilter(String query) {
        filtered.clear();
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        for (String rel : allFiles) {
            if (needle.isEmpty() || rel.toLowerCase(Locale.ROOT).contains(needle)) {
                filtered.add(rel);
            }
        }
        int maxTop = Math.max(0, filtered.size() - visibleRows);
        scrollTop = MathHelper.clamp(scrollTop, 0, maxTop);
    }

    private void triggerInspectIfNeeded(@Nullable String relPath) {
        if (relPath == null || summaryCache.containsKey(relPath) || inspecting.putIfAbsent(relPath, Boolean.TRUE) != null) {
            return;
        }
        CompletableFuture.supplyAsync(() -> ClientLitematicaHandler.inspectSchematic(this.client, relPath))
                .thenAccept(summary -> {
                    summaryCache.put(relPath, summary);
                    inspecting.remove(relPath);
                    if (this.client != null) {
                        this.client.execute(this::refreshButtons);
                    }
                });
    }

    private void refreshButtons() {
        for (int i = 0; i < rowButtons.size(); i++) {
            ButtonWidget btn = rowButtons.get(i);
            int idx = scrollTop + i;
            if (idx >= 0 && idx < filtered.size()) {
                String rel = filtered.get(idx);
                String label = rel.equals(selectedPath) ? "> " + rel : rel;
                int maxW = btn.getWidth() - 10;
                if (this.textRenderer.getWidth(label) > maxW) {
                    label = "..." + this.textRenderer.trimToWidth(label, Math.max(20, maxW - 10), true);
                }
                btn.setMessage(Text.literal(label));
                btn.visible = true;
                btn.active = true;
            } else {
                btn.visible = false;
                btn.active = false;
            }
        }
        if (importBtn != null) {
            boolean allowed = ClientLitematicaHandler.canImportNow(this.client);
            Summary s = selectedPath != null ? summaryCache.get(selectedPath) : null;
            importBtn.active = allowed && selectedPath != null && s != null && isSummaryCompatible(s);
        }
    }

    private boolean isSummaryCompatible(Summary s) {
        if (!s.isReadable()) {
            return false;
        }
        int tier = ClientLitematicaHandler.resolveEffectiveTier(this.client);
        int maxEdge = SpatialImprintRules.maxEdgeForTier(tier);
        int maxVol = SpatialImprintRules.maxVolumeForTier(tier);
        int maxSide = Math.max(s.width(), Math.max(s.height(), s.depth()));
        return maxEdge > 0 && maxSide <= maxEdge && s.totalVolume() <= maxVol;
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
                    refreshButtons();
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
                6, 0, 6, 0,
                ArDrawHelper.COLOR_BG_DEEP, ArDrawHelper.COLOR_CYAN
        );

        context.drawText(this.textRenderer, this.title, boxLeft + 12, boxTop + 10, ArDrawHelper.COLOR_TEXT_MAIN, false);
        String countText = filtered.size() + " / " + allFiles.size();
        int cw = this.textRenderer.getWidth(countText);
        context.drawText(this.textRenderer, countText, boxLeft + boxW - 12 - cw, boxTop + 10, ArDrawHelper.COLOR_CYAN_SOFT, false);

        if (filtered.isEmpty()) {
            Text empty = Text.translatable("gui.neurolink.litematica_import_empty_list");
            context.drawCenteredTextWithShadow(this.textRenderer, empty, boxLeft + boxW / 2, listTop + 16, ArDrawHelper.COLOR_AMBER);
        } else if (filtered.size() > visibleRows) {
            int trackX = boxLeft + boxW - 16;
            int trackH = visibleRows * ROW_PITCH - 2;
            context.fill(trackX, listTop, trackX + 3, listTop + trackH, 0xFF14242E);
            int maxTop = Math.max(1, filtered.size() - visibleRows);
            int thumbH = Math.max(12, Math.round(trackH * (visibleRows / (float) filtered.size())));
            int thumbTravel = Math.max(0, trackH - thumbH);
            int thumbY = listTop + Math.round(thumbTravel * (scrollTop / (float) maxTop));
            context.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, ArDrawHelper.COLOR_CYAN);
        }

        // Metadata preview box above bottom buttons
        int px = boxLeft + 12;
        int py = boxTop + boxH - 64;
        int pw = boxW - 24;
        int ph = 32;
        context.fill(px, py, px + pw, py + ph, 0x90071A24);
        context.drawBorder(px, py, pw, ph, 0x802CF5E6);

        if (selectedPath == null) {
            context.drawText(this.textRenderer, Text.translatable("gui.neurolink.litematica_preview_none"),
                    px + 6, py + 12, ArDrawHelper.COLOR_CYAN_SOFT, false);
        } else {
            Summary s = summaryCache.get(selectedPath);
            if (s == null) {
                context.drawText(this.textRenderer, Text.translatable("gui.neurolink.litematica_preview_loading"),
                        px + 6, py + 12, ArDrawHelper.COLOR_CYAN_SOFT, false);
            } else if (!s.isReadable()) {
                int tier = ClientLitematicaHandler.resolveEffectiveTier(this.client);
                Text err = ClientLitematicaHandler.formatDecodeError(
                        s.status(), s.detail(),
                        SpatialImprintRules.maxEdgeForTier(tier),
                        SpatialImprintRules.maxVolumeForTier(tier)
                );
                String clipped = this.textRenderer.trimToWidth(err.getString(), pw - 12);
                context.drawText(this.textRenderer, clipped, px + 6, py + 12, ArDrawHelper.COLOR_RED_ALERT, false);
            } else {
                int tier = ClientLitematicaHandler.resolveEffectiveTier(this.client);
                int maxEdge = SpatialImprintRules.maxEdgeForTier(tier);
                int maxVol = SpatialImprintRules.maxVolumeForTier(tier);
                Text line1 = Text.translatable(
                        "gui.neurolink.litematica_preview_stats",
                        s.width(), s.height(), s.depth(), s.nonAirCount(), s.formatVersion(), s.regionCount()
                );
                context.drawText(this.textRenderer, this.textRenderer.trimToWidth(line1.getString(), pw - 12),
                        px + 6, py + 5, ArDrawHelper.COLOR_TEXT_MAIN, false);

                boolean fit = isSummaryCompatible(s);
                Text line2;
                int color2;
                if (fit) {
                    line2 = Text.translatable("gui.neurolink.litematica_preview_fit", tier, maxEdge, maxVol);
                    color2 = ArDrawHelper.COLOR_CYAN;
                } else if (Math.max(s.width(), Math.max(s.height(), s.depth())) > maxEdge) {
                    line2 = Text.translatable("gui.neurolink.litematica_preview_exceed_edge", tier, maxEdge);
                    color2 = ArDrawHelper.COLOR_RED_ALERT;
                } else {
                    line2 = Text.translatable("gui.neurolink.litematica_preview_exceed_vol", tier, maxVol);
                    color2 = ArDrawHelper.COLOR_RED_ALERT;
                }
                context.drawText(this.textRenderer, this.textRenderer.trimToWidth(line2.getString(), pw - 12),
                        px + 6, py + 18, color2, false);
            }
        }

        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
