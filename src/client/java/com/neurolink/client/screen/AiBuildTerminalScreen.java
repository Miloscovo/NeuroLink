package com.neurolink.client.screen;

import com.neurolink.client.ClientAiBuildState;
import com.neurolink.client.ClientVirtualSpaceState;
import com.neurolink.client.hud.ArDrawHelper;
import com.neurolink.logic.aibuild.AiBuildMode;
import com.neurolink.logic.aibuild.AiBuilderManager;
import com.neurolink.network.ModNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.EditBoxWidget;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;

/**
 * Cyber dark-cyan terminal screen for submitting natural-language AI building & partial remodeling
 * requests inside Neural Network Space.
 */
public class AiBuildTerminalScreen extends Screen {
    private static final int MAX_BOX_W = 340;
    private static final int MAX_BOX_H = 198;

    private AiBuildMode selectedMode;
    private EditBoxWidget promptBox;
    private ButtonWidget scratchBtn;
    private ButtonWidget remodelBtn;
    private ButtonWidget submitBtn;
    private ButtonWidget undoBtn;
    private ButtonWidget cancelBtn;
    private ButtonWidget importBtn;
    private ButtonWidget exportBtn;
    private ButtonWidget configBtn;
    private int boxLeft;
    private int boxTop;
    private int boxW;
    private int boxH;

    public AiBuildTerminalScreen() {
        super(Text.translatable("gui.neurolink.aibuild_title"));
        boolean hasActive = ClientVirtualSpaceState.getActiveBuildBounds() != null;
        this.selectedMode = hasActive ? AiBuildMode.REMODEL : AiBuildMode.SCRATCH;
        ClientAiBuildState.setLastMode(this.selectedMode);
    }

    @Override
    protected void init() {
        super.init();
        ClientPlayNetworking.send(ModNetworking.AI_BUILD_STATUS_REQUEST_C2S, PacketByteBufs.empty());

        this.boxW = Math.min(MAX_BOX_W, Math.max(220, this.width - 16));
        this.boxH = Math.min(MAX_BOX_H, Math.max(166, this.height - 16));
        this.boxLeft = (this.width - this.boxW) / 2;
        this.boxTop = (this.height - this.boxH) / 2;

        int pad = 12;
        int innerW = this.boxW - pad * 2;
        int cfgBtnW = 32;
        int ioBtnW = 32;
        int topBtnGap = 3;
        int cfgX = this.boxLeft + this.boxW - pad - cfgBtnW;
        int expX = cfgX - topBtnGap - ioBtnW;
        int impX = expX - topBtnGap - ioBtnW;

        importBtn = addDrawableChild(ButtonWidget.builder(
                Text.translatable("gui.neurolink.aibuild_import"),
                btn -> {
                    if (this.client != null) {
                        this.client.setScreen(new LitematicaImportScreen(this));
                    }
                }
        ).dimensions(impX, this.boxTop + 8, ioBtnW, 16).build());

        exportBtn = addDrawableChild(ButtonWidget.builder(
                Text.translatable("gui.neurolink.aibuild_export"),
                btn -> {
                    if (this.client != null) {
                        this.client.setScreen(new LitematicaExportScreen(this));
                    }
                }
        ).dimensions(expX, this.boxTop + 8, ioBtnW, 16).build());

        configBtn = addDrawableChild(ButtonWidget.builder(
                Text.translatable("gui.neurolink.aibuild_settings"),
                btn -> {
                    if (this.client != null) {
                        this.client.setScreen(new NeuroLinkConfigScreen(this, true));
                    }
                }
        ).dimensions(cfgX, this.boxTop + 8, cfgBtnW, 16).build());
        int modeW = (innerW - 6) / 2;
        int modeY = this.boxTop + 34;

        scratchBtn = addDrawableChild(ButtonWidget.builder(
                formatModeLabel(AiBuildMode.SCRATCH),
                btn -> {
                    selectedMode = AiBuildMode.SCRATCH;
                    ClientAiBuildState.setLastMode(selectedMode);
                    refreshButtons();
                }
        ).dimensions(this.boxLeft + pad, modeY, modeW, 20).build());

        remodelBtn = addDrawableChild(ButtonWidget.builder(
                formatModeLabel(AiBuildMode.REMODEL),
                btn -> {
                    selectedMode = AiBuildMode.REMODEL;
                    ClientAiBuildState.setLastMode(selectedMode);
                    refreshButtons();
                }
        ).dimensions(this.boxLeft + pad + modeW + 6, modeY, innerW - modeW - 6, 20).build());

        int inputY = modeY + 26;
        int bottomAreaH = 54;
        int inputH = Math.max(44, this.boxH - (inputY - this.boxTop) - bottomAreaH);

        String preserved = promptBox != null ? promptBox.getText() : ClientAiBuildState.getDraftPrompt();
        promptBox = new EditBoxWidget(
                this.textRenderer,
                this.boxLeft + pad,
                inputY,
                innerW,
                inputH,
                Text.translatable("gui.neurolink.aibuild_prompt_placeholder"),
                this.title
        );
        promptBox.setMaxLength(AiBuilderManager.MAX_PROMPT_LENGTH);
        promptBox.setText(preserved);
        promptBox.setChangeListener(text -> {
            ClientAiBuildState.setDraftPrompt(text);
            refreshButtons();
        });
        addDrawableChild(promptBox);
        setInitialFocus(promptBox);

        int btnY = this.boxTop + this.boxH - 28;
        int gap = 4;
        int closeW = 46;
        int cancelW = 58;
        int undoW = 76;
        int submitW = Math.max(70, innerW - undoW - cancelW - closeW - gap * 3);

        submitBtn = addDrawableChild(ButtonWidget.builder(
                Text.translatable("gui.neurolink.aibuild_submit"),
                btn -> submitRequest()
        ).dimensions(this.boxLeft + pad, btnY, submitW, 20).build());

        undoBtn = addDrawableChild(ButtonWidget.builder(
                formatUndoLabel(),
                btn -> ClientPlayNetworking.send(ModNetworking.AI_BUILD_UNDO_C2S, PacketByteBufs.empty())
        ).dimensions(this.boxLeft + pad + submitW + gap, btnY, undoW, 20).build());

        cancelBtn = addDrawableChild(ButtonWidget.builder(
                Text.translatable("gui.neurolink.aibuild_cancel"),
                btn -> ClientPlayNetworking.send(ModNetworking.AI_BUILD_CANCEL_C2S, PacketByteBufs.empty())
        ).dimensions(this.boxLeft + pad + submitW + undoW + gap * 2, btnY, cancelW, 20).build());

        addDrawableChild(ButtonWidget.builder(
                Text.translatable("gui.neurolink.aibuild_close"),
                btn -> close()
        ).dimensions(this.boxLeft + pad + submitW + undoW + cancelW + gap * 3, btnY,
                innerW - submitW - undoW - cancelW - gap * 3, 20).build());

        refreshButtons();
    }

    @Override
    public void tick() {
        super.tick();
        if (promptBox != null) {
            promptBox.tick();
        }
        refreshButtons();
    }

    private void refreshButtons() {
        if (scratchBtn == null || remodelBtn == null || submitBtn == null || undoBtn == null || cancelBtn == null) {
            return;
        }
        scratchBtn.setMessage(formatModeLabel(AiBuildMode.SCRATCH));
        remodelBtn.setMessage(formatModeLabel(AiBuildMode.REMODEL));
        undoBtn.setMessage(formatUndoLabel());

        boolean busy = ClientAiBuildState.isBusy();
        boolean hasPrompt = promptBox != null && !promptBox.getText().trim().isEmpty();
        boolean hasActiveZone = ClientVirtualSpaceState.getActiveBuildBounds() != null;
        boolean readyToSubmit = ClientAiBuildState.isEnabled()
                && ClientAiBuildState.isAuthReady()
                && !busy
                && hasPrompt
                && ClientAiBuildState.getCooldownRemainingSeconds() <= 0
                && (selectedMode == AiBuildMode.SCRATCH || hasActiveZone);

        submitBtn.active = readyToSubmit;
        undoBtn.active = !busy && ClientAiBuildState.getUndoDepth() > 0;
        cancelBtn.active = busy;
        if (importBtn != null) {
            importBtn.active = !busy;
        }
        if (exportBtn != null) {
            exportBtn.active = hasActiveZone;
        }
    }

    private Text formatModeLabel(AiBuildMode mode) {
        String key = mode == AiBuildMode.SCRATCH
                ? "gui.neurolink.aibuild_mode_scratch"
                : "gui.neurolink.aibuild_mode_remodel";
        Text base = Text.translatable(key);
        return selectedMode == mode ? Text.literal("> ").append(base).append(" <") : base;
    }

    private Text formatUndoLabel() {
        int depth = ClientAiBuildState.getUndoDepth();
        return depth > 0
                ? Text.translatable("gui.neurolink.aibuild_undo_count", depth)
                : Text.translatable("gui.neurolink.aibuild_undo");
    }

    private void submitRequest() {
        if (promptBox == null) {
            return;
        }
        String prompt = promptBox.getText().trim();
        if (prompt.isEmpty()) {
            return;
        }
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeBoolean(selectedMode == AiBuildMode.REMODEL);
        buf.writeString(prompt, AiBuilderManager.MAX_PROMPT_LENGTH);
        ClientPlayNetworking.send(ModNetworking.AI_BUILD_REQUEST_C2S, buf);
        refreshButtons();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);
        ArDrawHelper.drawPixelChamferedPanel(
                context,
                this.boxLeft,
                this.boxTop,
                this.boxW,
                this.boxH,
                6,
                0,
                6,
                0,
                ArDrawHelper.COLOR_BG_DEEP,
                ArDrawHelper.COLOR_CYAN
        );

        context.drawText(this.textRenderer, this.title, this.boxLeft + 12, this.boxTop + 11, ArDrawHelper.COLOR_TEXT_MAIN, false);
        Text status = resolveStatusText();
        int statusColor = resolveStatusColor();
        int statusW = this.textRenderer.getWidth(status);
        int statusRight = (importBtn != null ? importBtn.getX() - 6 : (configBtn != null ? configBtn.getX() - 6 : this.boxLeft + this.boxW - 12));
        int titleRight = this.boxLeft + 12 + this.textRenderer.getWidth(this.title) + 6;
        int availW = statusRight - titleRight;
        if (availW >= 32) {
            if (statusW <= availW) {
                context.drawText(this.textRenderer, status, statusRight - statusW, this.boxTop + 11, statusColor, false);
            } else {
                String clipped = this.textRenderer.trimToWidth(status.getString(), availW);
                context.drawText(this.textRenderer, clipped, statusRight - this.textRenderer.getWidth(clipped), this.boxTop + 11, statusColor, false);
            }
        }

        // Progress strip above bottom buttons
        int barX = this.boxLeft + 12;
        int barY = this.boxTop + this.boxH - 44;
        int barW = this.boxW - 24;
        int barH = 10;
        context.fill(barX, barY, barX + barW, barY + barH, 0x90071A24);
        context.drawBorder(barX, barY, barW, barH, 0x802CF5E6);

        byte phase = ClientAiBuildState.getPhase();
        if (phase == AiBuilderManager.PHASE_REQUESTING) {
            int segW = Math.max(24, barW / 4);
            long t = (System.currentTimeMillis() / 16L) % Math.max(1, barW + segW);
            int sx = (int) Math.max(barX + 1, Math.min(barX + barW - 1, barX + t - segW));
            int ex = (int) Math.max(sx, Math.min(barX + barW - 1, barX + t));
            context.fill(sx, barY + 1, ex, barY + barH - 1, ArDrawHelper.COLOR_CYAN);
            Text label = Text.translatable("hud.neurolink.aibuild_parsing");
            context.drawCenteredTextWithShadow(this.textRenderer, label, barX + barW / 2, barY + 1, ArDrawHelper.COLOR_TEXT_MAIN);
        } else if (phase == AiBuilderManager.PHASE_PRINTING) {
            int pct = ClientAiBuildState.getProgressPercent();
            int fillW = (int) Math.round(((barW - 2) * pct) / 100.0);
            if (fillW > 0) {
                context.fill(barX + 1, barY + 1, barX + 1 + fillW, barY + barH - 1, 0xCC1FC7C1);
            }
            Text label = Text.translatable("hud.neurolink.aibuild_printing", pct);
            context.drawCenteredTextWithShadow(this.textRenderer, label, barX + barW / 2, barY + 1, ArDrawHelper.COLOR_TEXT_MAIN);
        } else if (selectedMode == AiBuildMode.REMODEL && ClientVirtualSpaceState.getActiveBuildBounds() == null) {
            Text hint = Text.translatable("gui.neurolink.aibuild_need_active_zone");
            context.drawCenteredTextWithShadow(this.textRenderer, hint, barX + barW / 2, barY + 1, ArDrawHelper.COLOR_AMBER);
        } else {
            Text hint = Text.translatable("gui.neurolink.aibuild_ready_hint");
            context.drawCenteredTextWithShadow(this.textRenderer, hint, barX + barW / 2, barY + 1, ArDrawHelper.COLOR_CYAN_SOFT);
        }

        super.render(context, mouseX, mouseY, delta);
    }

    private Text resolveStatusText() {
        if (!ClientAiBuildState.isEnabled()) {
            return Text.translatable("gui.neurolink.aibuild_status_disabled");
        }
        if (!ClientAiBuildState.isAuthReady()) {
            return Text.translatable("gui.neurolink.aibuild_status_no_key");
        }
        byte phase = ClientAiBuildState.getPhase();
        if (phase == AiBuilderManager.PHASE_REQUESTING) {
            return Text.translatable("hud.neurolink.aibuild_parsing");
        }
        if (phase == AiBuilderManager.PHASE_PRINTING) {
            return Text.translatable("hud.neurolink.aibuild_printing", ClientAiBuildState.getProgressPercent());
        }
        int cd = ClientAiBuildState.getCooldownRemainingSeconds();
        if (cd > 0) {
            return Text.translatable("gui.neurolink.aibuild_status_cooldown", cd);
        }
        return Text.translatable("gui.neurolink.aibuild_status_ready");
    }

    private int resolveStatusColor() {
        if (!ClientAiBuildState.isEnabled() || !ClientAiBuildState.isAuthReady()) {
            return ArDrawHelper.COLOR_RED_ALERT;
        }
        if (ClientAiBuildState.isBusy()) {
            return ArDrawHelper.COLOR_CYAN;
        }
        if (ClientAiBuildState.getCooldownRemainingSeconds() > 0) {
            return ArDrawHelper.COLOR_AMBER;
        }
        return ArDrawHelper.COLOR_CYAN_SOFT;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
