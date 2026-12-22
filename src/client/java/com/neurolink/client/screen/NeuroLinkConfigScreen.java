package com.neurolink.client.screen;

import com.neurolink.client.screen.config.ConfigCategoryBuilder;
import com.neurolink.client.screen.config.ConfigCategoryBuilder.Category;
import com.neurolink.client.screen.config.ConfigCategoryBuilder.DraftConfig;
import com.neurolink.client.screen.config.ConfigOptionRows.OptionRow;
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
import java.util.List;

/**
 * Native Minecraft screen for browsing and editing NeuroLink's 5 configuration categories.
 * Enforces read-only protection on server-controlled gameplay tabs when connected to a remote multiplayer server.
 */
public class NeuroLinkConfigScreen extends Screen {
    private static final int ROW_HEIGHT = 22;
    private static final int ROW_PITCH = 26;

    private final @Nullable Screen parent;
    private final DraftConfig draft;
    private final List<OptionRow> rows = new ArrayList<>();
    private final Category[] categories = Category.values();

    private Category selectedCategory = Category.INTERFACES;
    private int topRowIndex = 0;
    private int panelLeft;
    private int panelWidth;
    private int viewportTop;
    private int viewportBottom;
    private int visibleRowsCount = 1;
    private boolean hasInvalidTextInput = false;

    public NeuroLinkConfigScreen(@Nullable Screen parent) {
        super(Text.translatable("config.neurolink.title"));
        this.parent = parent;
        this.draft = isRemoteMultiplayer()
                ? DraftConfig.fromConfigs(NeuroLinkConfigManager.getActive(), NeuroLinkConfigManager.getLocal().client())
                : DraftConfig.fromConfigs(NeuroLinkConfigManager.getLocal(), NeuroLinkConfigManager.getLocal().client());
    }

    private boolean isRemoteMultiplayer() {
        MinecraftClient mc = this.client != null ? this.client : MinecraftClient.getInstance();
        return mc != null && mc.world != null && mc.getServer() == null;
    }

    private boolean isCurrentCategoryEditable() {
        return !isRemoteMultiplayer() || !selectedCategory.serverControlled;
    }

    @Override
    protected void init() {
        super.init();
        rows.clear();

        panelWidth = Math.min(480, Math.max(280, this.width - 24));
        panelLeft = (this.width - panelWidth) / 2;
        boolean remote = isRemoteMultiplayer();
        viewportTop = remote ? 70 : 56;
        viewportBottom = Math.max(viewportTop + ROW_PITCH, this.height - 36);
        visibleRowsCount = Math.max(1, (viewportBottom - viewportTop) / ROW_PITCH);

        int tabCount = categories.length;
        int tabGap = 4;
        int totalGap = tabGap * (tabCount - 1);
        int tabW = (panelWidth - totalGap) / tabCount;
        int tabY = 26;
        for (int i = 0; i < tabCount; i++) {
            Category cat = categories[i];
            int tabX = panelLeft + i * (tabW + tabGap);
            int curW = (i == tabCount - 1) ? (panelLeft + panelWidth - tabX) : tabW;
            boolean activeTab = cat == selectedCategory;
            Text tabLabel = activeTab ? Text.literal("> ").append(cat.displayName()) : cat.displayName();
            ButtonWidget tabBtn = ButtonWidget.builder(tabLabel, btn -> {
                if (selectedCategory != cat) {
                    selectedCategory = cat;
                    topRowIndex = 0;
                    clearAndInit();
                }
            }).dimensions(tabX, tabY, curW, 18).build();
            if (activeTab) {
                tabBtn.active = false;
            }
            addDrawableChild(tabBtn);
        }

        boolean editable = isCurrentCategoryEditable();
        rows.addAll(ConfigCategoryBuilder.buildRows(selectedCategory, draft, this::recheckValidationState));
        topRowIndex = clampTopRow(topRowIndex);

        int controlW = getControlWidth();
        int controlX = panelLeft + panelWidth - controlW - 14;
        for (OptionRow row : rows) {
            row.attachWidgets(this.textRenderer, controlX, controlW, viewportTop, editable);
            for (ClickableWidget w : row.allWidgets()) {
                addDrawableChild(w);
            }
        }
        updateRowVisibilityAndPositions();

        int footerY = this.height - 28;
        int btnGap = 6;
        int btnW = Math.min(126, (panelWidth - btnGap * 2) / 3);
        int startBtnX = (this.width - (btnW * 3 + btnGap * 2)) / 2;

        ButtonWidget resetBtn = ButtonWidget.builder(
                Text.translatable("config.neurolink.reset_defaults"),
                btn -> {
                    if (isRemoteMultiplayer()) {
                        draft.resetClientOnly();
                    } else {
                        draft.resetAll();
                    }
                    clearAndInit();
                }
        ).dimensions(startBtnX, footerY, btnW, 20).build();
        resetBtn.setTooltip(Tooltip.of(Text.translatable(isRemoteMultiplayer()
                ? "config.neurolink.reset_client_tooltip"
                : "config.neurolink.reset_all_tooltip")));
        addDrawableChild(resetBtn);

        ButtonWidget cancelBtn = ButtonWidget.builder(
                Text.translatable("config.neurolink.cancel"),
                btn -> close()
        ).dimensions(startBtnX + btnW + btnGap, footerY, btnW, 20).build();
        addDrawableChild(cancelBtn);

        ButtonWidget saveBtn = ButtonWidget.builder(
                Text.translatable("config.neurolink.save_close"),
                btn -> saveAndClose()
        ).dimensions(startBtnX + (btnW + btnGap) * 2, footerY, btnW, 20).build();
        addDrawableChild(saveBtn);
    }

    private int getControlWidth() {
        return Math.min(136, Math.max(88, panelWidth / 3));
    }

    private void recheckValidationState() {
        boolean anyInvalid = false;
        for (OptionRow row : rows) {
            if (!row.isValid()) {
                anyInvalid = true;
                break;
            }
        }
        hasInvalidTextInput = anyInvalid;
    }

    private int clampTopRow(int candidate) {
        int maxTop = Math.max(0, rows.size() - visibleRowsCount);
        return MathHelper.clamp(candidate, 0, maxTop);
    }

    private void updateRowVisibilityAndPositions() {
        boolean editable = isCurrentCategoryEditable();
        int controlRight = panelLeft + panelWidth - 14;
        for (int i = 0; i < rows.size(); i++) {
            OptionRow row = rows.get(i);
            int rel = i - topRowIndex;
            boolean visible = rel >= 0 && rel < visibleRowsCount;
            int ry = viewportTop + rel * ROW_PITCH;
            row.layout(controlRight, ry, visible, editable);
        }
        recheckValidationState();
    }

    private void saveAndClose() {
        if (isRemoteMultiplayer()) {
            NeuroLinkConfigManager.saveClientOnly(draft.toClientConfig());
            close();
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
        close();
    }

    @Override
    public void close() {
        if (this.client != null) {
            this.client.setScreen(parent);
        }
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

        context.fill(panelLeft - 2, 18, panelLeft + panelWidth + 2, this.height - 32, 0xCC0C141A);
        context.fill(panelLeft, 20, panelLeft + panelWidth, this.height - 34, 0xDD0E171D);
        context.fill(panelLeft, 46, panelLeft + panelWidth, 47, 0xFF288B8C);

        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 8, 0xFFE6FAFF);

        if (isRemoteMultiplayer()) {
            Text banner = selectedCategory.serverControlled
                    ? Text.translatable("config.neurolink.readonly_banner")
                    : Text.translatable("config.neurolink.client_tab_editable_hint");
            int col = selectedCategory.serverControlled ? 0xFFF5B041 : 0xFF5FE89D;
            context.fill(panelLeft + 6, 51, panelLeft + panelWidth - 6, 65,
                    selectedCategory.serverControlled ? 0x553B2406 : 0x44103025);
            context.drawCenteredTextWithShadow(this.textRenderer, banner, this.width / 2, 54, col);
        } else if (hasInvalidTextInput) {
            Text warn = Text.translatable("config.neurolink.invalid_number_hint");
            context.drawCenteredTextWithShadow(this.textRenderer, warn, this.width / 2, viewportBottom - 10, 0xFFFF6E6E);
        }

        int controlW = getControlWidth();
        int labelMaxW = panelWidth - controlW - 30;
        Text hoveredTooltip = null;

        for (int i = 0; i < rows.size(); i++) {
            int rel = i - topRowIndex;
            if (rel < 0 || rel >= visibleRowsCount) {
                continue;
            }
            OptionRow row = rows.get(i);
            int ry = viewportTop + rel * ROW_PITCH;
            boolean rowHovered = mouseX >= panelLeft + 6 && mouseX <= panelLeft + panelWidth - 10
                    && mouseY >= ry && mouseY < ry + ROW_HEIGHT;
            int bg = rowHovered ? 0xAA162630 : 0x88101C24;
            int border = !row.isValid() ? 0xFFFF4D4D : (rowHovered ? 0xFF2CE6D8 : 0xFF1B313C);

            context.fill(panelLeft + 6, ry, panelLeft + panelWidth - 10, ry + ROW_HEIGHT, border);
            context.fill(panelLeft + 7, ry + 1, panelLeft + panelWidth - 11, ry + ROW_HEIGHT - 1, bg);

            String rawLabel = row.label().getString();
            String trimmedLabel = this.textRenderer.getWidth(rawLabel) > labelMaxW
                    ? this.textRenderer.trimToWidth(rawLabel, Math.max(20, labelMaxW - this.textRenderer.getWidth("..."))) + "..."
                    : rawLabel;
            int labelColor = isCurrentCategoryEditable() ? 0xFFE4FAFA : 0xFF8EA3AE;
            context.drawTextWithShadow(this.textRenderer, trimmedLabel, panelLeft + 12, ry + 7, labelColor);

            if (rowHovered && mouseX < panelLeft + panelWidth - controlW - 14) {
                hoveredTooltip = row.tooltip();
            }
        }

        if (rows.size() > visibleRowsCount) {
            int trackX = panelLeft + panelWidth - 6;
            int trackY = viewportTop;
            int trackH = visibleRowsCount * ROW_PITCH - 4;
            context.fill(trackX, trackY, trackX + 3, trackY + trackH, 0xFF14242E);
            int maxTop = Math.max(1, rows.size() - visibleRowsCount);
            int thumbH = Math.max(16, Math.round(trackH * (visibleRowsCount / (float) rows.size())));
            int thumbTravel = Math.max(0, trackH - thumbH);
            int thumbY = trackY + Math.round(thumbTravel * (topRowIndex / (float) maxTop));
            context.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, 0xFF2CE6D8);
        }

        super.render(context, mouseX, mouseY, delta);

        if (hoveredTooltip != null) {
            context.drawOrderedTooltip(this.textRenderer, this.textRenderer.wrapLines(hoveredTooltip, 220), mouseX, mouseY);
        }
    }
}
