package com.neurolink.client.screen;

import com.neurolink.client.ClientLitematicaHandler;
import com.neurolink.client.ClientVirtualSpaceState;
import com.neurolink.client.compat.LitematicaCompat;
import com.neurolink.client.hud.ArDrawHelper;
import com.neurolink.logic.VirtualSpaceInteractionRules.BuildBounds;
import com.neurolink.logic.litematica.LitematicaPathRules;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Cyber dark-cyan modal screen for exporting the active Virtual Space build to a standard v6 {@code .litematic} file,
 * with explicit overwrite vs. numeric-suffix confirmation and optional Litematica auto-load toggle.
 */
public class LitematicaExportScreen extends Screen {
    private final @Nullable Screen parent;
    private TextFieldWidget nameField;
    private ButtonWidget autoLoadBtn;
    private ButtonWidget exportBtn;
    private ButtonWidget overwriteBtn;
    private ButtonWidget saveNewBtn;
    private ButtonWidget cancelBtn;

    private boolean autoLoadInLitematica = LitematicaCompat.isLoaded();
    private boolean confirmingOverwrite = false;
    private String pendingConflictBase = "";
    private String suggestedSuffixBase = "";
    private int boxLeft;
    private int boxTop;
    private int boxW;
    private int boxH;

    public LitematicaExportScreen(@Nullable Screen parent) {
        super(Text.translatable("gui.neurolink.litematica_export_title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        super.init();
        this.boxW = Math.min(340, Math.max(230, this.width - 20));
        this.boxH = confirmingOverwrite ? 156 : 140;
        this.boxLeft = (this.width - this.boxW) / 2;
        this.boxTop = (this.height - this.boxH) / 2;

        int pad = 12;
        int innerW = this.boxW - pad * 2;
        String prevName = nameField != null ? nameField.getText() : LitematicaPathRules.DEFAULT_EXPORT_NAME;

        nameField = new TextFieldWidget(
                this.textRenderer,
                this.boxLeft + pad,
                this.boxTop + 40,
                innerW,
                18,
                Text.translatable("gui.neurolink.litematica_export_name_hint")
        );
        nameField.setMaxLength(LitematicaPathRules.MAX_NAME_LENGTH);
        nameField.setText(prevName);
        nameField.setPlaceholder(Text.translatable("gui.neurolink.litematica_export_name_hint").formatted(Formatting.DARK_GRAY));
        nameField.setEditableColor(0xFFE4FAFA);
        nameField.setEditable(!confirmingOverwrite);
        addDrawableChild(nameField);
        if (!confirmingOverwrite) {
            setInitialFocus(nameField);
        }

        autoLoadBtn = addDrawableChild(ButtonWidget.builder(
                formatAutoLoadLabel(),
                btn -> {
                    if (LitematicaCompat.isLoaded()) {
                        autoLoadInLitematica = !autoLoadInLitematica;
                        btn.setMessage(formatAutoLoadLabel());
                    }
                }
        ).dimensions(this.boxLeft + pad, this.boxTop + 76, innerW, 20).build());
        autoLoadBtn.active = LitematicaCompat.isLoaded() && !confirmingOverwrite;

        int btnY = this.boxTop + this.boxH - 28;
        if (confirmingOverwrite) {
            int gap = 4;
            int cancelW = 52;
            int newW = Math.max(82, (innerW - cancelW - gap * 2) / 2);
            int overW = innerW - newW - cancelW - gap * 2;

            overwriteBtn = addDrawableChild(ButtonWidget.builder(
                    Text.translatable("gui.neurolink.litematica_overwrite_btn"),
                    btn -> performExport(pendingConflictBase)
            ).dimensions(this.boxLeft + pad, btnY, overW, 20).build());

            saveNewBtn = addDrawableChild(ButtonWidget.builder(
                    Text.translatable("gui.neurolink.litematica_save_new_btn", suggestedSuffixBase),
                    btn -> performExport(suggestedSuffixBase)
            ).dimensions(this.boxLeft + pad + overW + gap, btnY, newW, 20).build());

            cancelBtn = addDrawableChild(ButtonWidget.builder(
                    Text.translatable("gui.neurolink.aibuild_cancel"),
                    btn -> {
                        confirmingOverwrite = false;
                        clearAndInit();
                    }
            ).dimensions(this.boxLeft + pad + overW + newW + gap * 2, btnY, cancelW, 20).build());
        } else {
            int gap = 6;
            int cancelW = 68;
            int expW = innerW - cancelW - gap;
            exportBtn = addDrawableChild(ButtonWidget.builder(
                    Text.translatable("gui.neurolink.litematica_export_confirm"),
                    btn -> onExportPressed()
            ).dimensions(this.boxLeft + pad, btnY, expW, 20).build());
            exportBtn.active = ClientVirtualSpaceState.getActiveBuildBounds() != null;

            cancelBtn = addDrawableChild(ButtonWidget.builder(
                    Text.translatable("gui.neurolink.aibuild_close"),
                    btn -> close()
            ).dimensions(this.boxLeft + pad + expW + gap, btnY, cancelW, 20).build());
        }
    }

    private void onExportPressed() {
        String raw = nameField != null ? nameField.getText() : "";
        String sanitized = LitematicaPathRules.sanitizeExportBaseName(raw);
        Path target = ClientLitematicaHandler.resolveExportFile(this.client, sanitized);
        if (Files.exists(target)) {
            confirmingOverwrite = true;
            pendingConflictBase = sanitized;
            suggestedSuffixBase = ClientLitematicaHandler.findNextAvailableBaseName(this.client, sanitized);
            clearAndInit();
            return;
        }
        performExport(sanitized);
    }

    private void performExport(String baseName) {
        ClientLitematicaHandler.requestExport(this.client, baseName, autoLoadInLitematica);
        close();
    }

    private Text formatAutoLoadLabel() {
        if (!LitematicaCompat.isLoaded()) {
            return Text.translatable("gui.neurolink.litematica_autoload_unavailable");
        }
        return Text.translatable(autoLoadInLitematica
                ? "gui.neurolink.litematica_autoload_on"
                : "gui.neurolink.litematica_autoload_off");
    }

    @Override
    public void tick() {
        super.tick();
        if (nameField != null) {
            nameField.tick();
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
        BuildBounds active = ClientVirtualSpaceState.getActiveBuildBounds();
        if (active != null) {
            String dim = active.width() + "x" + active.height() + "x" + active.depth();
            int dw = this.textRenderer.getWidth(dim);
            context.drawText(this.textRenderer, dim, boxLeft + boxW - 12 - dw, boxTop + 10, ArDrawHelper.COLOR_CYAN_SOFT, false);
        }

        String previewBase = confirmingOverwrite
                ? pendingConflictBase
                : LitematicaPathRules.sanitizeExportBaseName(nameField != null ? nameField.getText() : "");
        Text pathHint = Text.translatable(
                "gui.neurolink.litematica_export_path_preview",
                LitematicaPathRules.NEUROLINK_SUBDIR + "/" + previewBase + LitematicaPathRules.EXTENSION
        );
        context.drawText(this.textRenderer, pathHint, boxLeft + 12, boxTop + 27, ArDrawHelper.COLOR_CYAN_SOFT, false);

        String sanitizedPreview = LitematicaPathRules.NEUROLINK_SUBDIR + "/" + previewBase + LitematicaPathRules.EXTENSION;
        if (this.textRenderer.getWidth(sanitizedPreview) > boxW - 24) {
            sanitizedPreview = this.textRenderer.trimToWidth(sanitizedPreview, boxW - 34) + "...";
        }
        context.drawText(this.textRenderer, sanitizedPreview, boxLeft + 12, boxTop + 62, 0xFF7FA3B0, false);

        if (confirmingOverwrite) {
            Text warn = Text.translatable(
                    "gui.neurolink.litematica_file_exists_warn",
                    pendingConflictBase + LitematicaPathRules.EXTENSION
            );
            context.drawCenteredTextWithShadow(this.textRenderer, warn, boxLeft + boxW / 2, boxTop + 106, ArDrawHelper.COLOR_AMBER);
        }

        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
