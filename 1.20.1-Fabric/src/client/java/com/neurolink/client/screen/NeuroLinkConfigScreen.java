package com.neurolink.client.screen;

import com.neurolink.config.NeuroLinkConfig;
import com.neurolink.config.NeuroLinkConfig.AbilitiesConfig;
import com.neurolink.config.NeuroLinkConfig.AiBuilderConfig;
import com.neurolink.config.NeuroLinkConfig.ClientConfig;
import com.neurolink.config.NeuroLinkConfig.EnergyConfig;
import com.neurolink.config.NeuroLinkConfig.InterfacesConfig;
import com.neurolink.config.NeuroLinkConfig.OverloadConfig;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.logic.aibuild.AiBuilderHttpClient;
import com.neurolink.network.ModNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.server.MinecraftServer;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.MathHelper;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Native Minecraft screen for browsing and editing NeuroLink's 5 configuration categories.
 * Enforces read-only protection on server-controlled gameplay tabs when connected to a remote multiplayer server.
 */
public class NeuroLinkConfigScreen extends Screen {
    private enum Category {
        INTERFACES("interfaces", true),
        ENERGY("energy", true),
        OVERLOAD("overload", true),
        ABILITIES("abilities", true),
        AI_BUILDER("ai_builder", true),
        CLIENT("client", false);

        final String key;
        final boolean serverControlled;

        Category(String key, boolean serverControlled) {
            this.key = key;
            this.serverControlled = serverControlled;
        }

        Text displayName() {
            return Text.translatable("config.neurolink.category." + key);
        }
    }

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
    private boolean fetchingModels = false;
    private @Nullable CompletableFuture<AiBuilderHttpClient.ModelsResult> modelFetchFuture = null;
    private @Nullable Text aiModelStatusText = null;
    private boolean aiModelStatusError = false;
    private @Nullable ButtonWidget fetchModelsBtn = null;

    public NeuroLinkConfigScreen(@Nullable Screen parent) {
        this(parent, false);
    }

    public NeuroLinkConfigScreen(@Nullable Screen parent, boolean focusAiBuilderTab) {
        super(Text.translatable("config.neurolink.title"));
        this.parent = parent;
        if (focusAiBuilderTab) {
            this.selectedCategory = Category.AI_BUILDER;
        }
        this.draft = isRemoteMultiplayer()
                ? DraftConfig.fromConfigs(NeuroLinkConfigManager.getActive(), NeuroLinkConfigManager.getLocal().client(), AiBuilderConfig.DEFAULTS)
                : DraftConfig.fromConfigs(NeuroLinkConfigManager.getLocal(), NeuroLinkConfigManager.getLocal().client(), NeuroLinkConfigManager.getLocal().aiBuilder());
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
        fetchModelsBtn = null;

        panelWidth = Math.min(480, Math.max(280, this.width - 24));
        panelLeft = (this.width - panelWidth) / 2;
        boolean remote = isRemoteMultiplayer();
        viewportTop = remote ? 70 : 56;
        viewportBottom = Math.max(viewportTop + ROW_PITCH, this.height - 36);
        visibleRowsCount = Math.max(1, (viewportBottom - viewportTop) / ROW_PITCH);

        // Top category tabs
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

        // Build rows for selected category
        boolean editable = isCurrentCategoryEditable();
        buildCategoryRows(editable);
        topRowIndex = clampTopRow(topRowIndex);

        int controlW = getControlWidth();
        int controlX = panelLeft + panelWidth - controlW - 14;
        for (OptionRow row : rows) {
            row.attachWidgets(controlX, controlW, editable);
            for (ClickableWidget w : row.allWidgets()) {
                addDrawableChild(w);
            }
        }
        updateRowVisibilityAndPositions();

        // Bottom action bar: Reset Defaults / Cancel / Save & Close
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
                btn -> {
                    saveAndClose();
                }
        ).dimensions(startBtnX + (btnW + btnGap) * 2, footerY, btnW, 20).build();
        addDrawableChild(saveBtn);
    }

    private void buildCategoryRows(boolean editable) {
        switch (selectedCategory) {
            case INTERFACES -> {
                addIntField("t1_max_energy", InterfacesConfig.MIN_ENERGY, InterfacesConfig.MAX_ENERGY,
                        () -> draft.t1MaxEnergy, v -> draft.t1MaxEnergy = v, editable);
                addIntField("t2_max_energy", InterfacesConfig.MIN_ENERGY, InterfacesConfig.MAX_ENERGY,
                        () -> draft.t2MaxEnergy, v -> draft.t2MaxEnergy = v, editable);
                addIntField("t3_max_energy", InterfacesConfig.MIN_ENERGY, InterfacesConfig.MAX_ENERGY,
                        () -> draft.t3MaxEnergy, v -> draft.t3MaxEnergy = v, editable);
                addIntField("t1_signal_radius", InterfacesConfig.MIN_RADIUS, InterfacesConfig.MAX_RADIUS,
                        () -> draft.t1SignalRadius, v -> draft.t1SignalRadius = v, editable);
                addIntField("t2_signal_radius", InterfacesConfig.MIN_RADIUS, InterfacesConfig.MAX_RADIUS,
                        () -> draft.t2SignalRadius, v -> draft.t2SignalRadius = v, editable);
                addIntField("t3_signal_radius", InterfacesConfig.MIN_RADIUS, InterfacesConfig.MAX_RADIUS,
                        () -> draft.t3SignalRadius, v -> draft.t3SignalRadius = v, editable);
                addIntField("charger_max_buffer", InterfacesConfig.MIN_ENERGY, InterfacesConfig.MAX_ENERGY,
                        () -> draft.chargerMaxBuffer, v -> draft.chargerMaxBuffer = v, editable);
                addIntField("charger_rate_per_tick", InterfacesConfig.MIN_CHARGER_RATE, InterfacesConfig.MAX_CHARGER_RATE,
                        () -> draft.chargerRatePerTick, v -> draft.chargerRatePerTick = v, editable);
            }
            case ENERGY -> {
                addDoubleSlider("energy_cost_multiplier", EnergyConfig.MIN_MULTIPLIER, EnergyConfig.MAX_MULTIPLIER, 0.1, "x",
                        () -> draft.energyCostMultiplier, v -> draft.energyCostMultiplier = v, editable);
                addDoubleSlider("projection_energy_multiplier", EnergyConfig.MIN_MULTIPLIER, EnergyConfig.MAX_MULTIPLIER, 0.1, "x",
                        () -> draft.projectionEnergyMultiplier, v -> draft.projectionEnergyMultiplier = v, editable);
                addIntField("remote_pull_cost", EnergyConfig.MIN_COST, EnergyConfig.MAX_COST,
                        () -> draft.remotePullCost, v -> draft.remotePullCost = v, editable);
                addIntField("remote_interact_cost", EnergyConfig.MIN_COST, EnergyConfig.MAX_COST,
                        () -> draft.remoteInteractCost, v -> draft.remoteInteractCost = v, editable);
                addIntField("projectile_tracking_cost", EnergyConfig.MIN_COST, EnergyConfig.MAX_COST,
                        () -> draft.projectileTrackingCost, v -> draft.projectileTrackingCost = v, editable);
                addIntField("telekinetic_hover_cost", EnergyConfig.MIN_COST, EnergyConfig.MAX_COST,
                        () -> draft.telekineticHoverCost, v -> draft.telekineticHoverCost = v, editable);
                addIntField("telekinetic_action_cost", EnergyConfig.MIN_COST, EnergyConfig.MAX_COST,
                        () -> draft.telekineticActionCost, v -> draft.telekineticActionCost = v, editable);
            }
            case OVERLOAD -> {
                addDoubleSlider("natural_decay_per_second", OverloadConfig.MIN_DECAY, OverloadConfig.MAX_DECAY, 0.1, "/s",
                        () -> draft.naturalDecayPerSecond, v -> draft.naturalDecayPerSecond = v, editable);
                addDoubleSlider("damage_overload_multiplier", OverloadConfig.MIN_DAMAGE_MULT, OverloadConfig.MAX_DAMAGE_MULT, 0.25, "x",
                        () -> draft.damageOverloadMultiplier, v -> draft.damageOverloadMultiplier = v, editable);
                addDoubleSlider("out_of_range_disconnect_seconds", OverloadConfig.MIN_OOR_SECONDS, OverloadConfig.MAX_OOR_SECONDS, 0.5, "s",
                        () -> draft.outOfRangeDisconnectSeconds, v -> draft.outOfRangeDisconnectSeconds = v, editable);
                addDoubleSlider("backlash_cooldown_seconds", OverloadConfig.MIN_COOLDOWN_SECONDS, OverloadConfig.MAX_COOLDOWN_SECONDS, 1.0, "s",
                        () -> draft.backlashCooldownSeconds, v -> draft.backlashCooldownSeconds = v, editable);
            }
            case ABILITIES -> {
                addDoubleField("remote_pull_max_range", AbilitiesConfig.MIN_RANGE, AbilitiesConfig.MAX_RANGE,
                        () -> draft.remotePullMaxRange, v -> draft.remotePullMaxRange = v, editable);
                addDoubleField("telekinetic_work_t1_range", AbilitiesConfig.MIN_RANGE, AbilitiesConfig.MAX_RANGE,
                        () -> draft.telekineticWorkT1Range, v -> draft.telekineticWorkT1Range = v, editable);
                addDoubleField("telekinetic_work_t2_range", AbilitiesConfig.MIN_RANGE, AbilitiesConfig.MAX_RANGE,
                        () -> draft.telekineticWorkT2Range, v -> draft.telekineticWorkT2Range = v, editable);
                addDoubleField("telekinetic_work_t3_range", AbilitiesConfig.MIN_RANGE, AbilitiesConfig.MAX_RANGE,
                        () -> draft.telekineticWorkT3Range, v -> draft.telekineticWorkT3Range = v, editable);
                addDoubleField("remote_interact_max_range", AbilitiesConfig.MIN_RANGE, AbilitiesConfig.MAX_RANGE,
                        () -> draft.remoteInteractMaxRange, v -> draft.remoteInteractMaxRange = v, editable);
                addIntSlider("remote_interact_max_bindings", AbilitiesConfig.MIN_BINDINGS, AbilitiesConfig.MAX_BINDINGS,
                        () -> draft.remoteInteractMaxBindings, v -> draft.remoteInteractMaxBindings = v, editable);
                addDoubleField("projectile_tracking_max_range", AbilitiesConfig.MIN_TRACK_RANGE, AbilitiesConfig.MAX_TRACK_RANGE,
                        () -> draft.projectileTrackingMaxRange, v -> draft.projectileTrackingMaxRange = v, editable);
                addDoubleSlider("projectile_tracking_cone_half_angle", AbilitiesConfig.MIN_CONE_ANGLE, AbilitiesConfig.MAX_CONE_ANGLE, 1.0, "°",
                        () -> draft.projectileTrackingConeHalfAngle, v -> draft.projectileTrackingConeHalfAngle = v, editable);
            }
            case AI_BUILDER -> {
                addBooleanToggle("ai_enabled", () -> draft.aiEnabled, v -> draft.aiEnabled = v, editable);
                addStringField("ai_api_base_url", 256,
                        Text.literal(AiBuilderConfig.DEFAULT_BASE_URL),
                        () -> isRemoteMultiplayer() ? "" : draft.aiApiBaseUrl,
                        v -> draft.aiApiBaseUrl = v, editable);
                addSecretField("ai_api_key", 256,
                        Text.translatable(isRemoteMultiplayer()
                                ? "config.neurolink.ai_api_key_remote_placeholder"
                                : "config.neurolink.ai_api_key_placeholder").formatted(Formatting.DARK_GRAY),
                        () -> isRemoteMultiplayer() ? "" : draft.aiApiKey,
                        v -> draft.aiApiKey = v, editable);
                addModelField("ai_model", 128,
                        Text.literal(AiBuilderConfig.DEFAULT_MODEL),
                        () -> isRemoteMultiplayer() ? "" : draft.aiModel,
                        v -> draft.aiModel = v, editable);
                addIntField("ai_timeout_seconds", AiBuilderConfig.MIN_TIMEOUT_SECONDS, AiBuilderConfig.MAX_TIMEOUT_SECONDS,
                        () -> draft.aiTimeoutSeconds, v -> draft.aiTimeoutSeconds = v, editable);
                addIntField("ai_max_build_size", AiBuilderConfig.MIN_BUILD_SIZE, AiBuilderConfig.MAX_BUILD_SIZE,
                        () -> draft.aiMaxBuildSize, v -> draft.aiMaxBuildSize = v, editable);
                addIntField("ai_max_primitives", AiBuilderConfig.MIN_PRIMITIVES, AiBuilderConfig.MAX_PRIMITIVES,
                        () -> draft.aiMaxPrimitivesPerRequest, v -> draft.aiMaxPrimitivesPerRequest = v, editable);
                addIntField("ai_max_blocks_per_build", AiBuilderConfig.MIN_BLOCKS_PER_BUILD, AiBuilderConfig.MAX_BLOCKS_PER_BUILD,
                        () -> draft.aiMaxBlocksPerBuild, v -> draft.aiMaxBlocksPerBuild = v, editable);
                addIntField("ai_blocks_per_tick", AiBuilderConfig.MIN_BLOCKS_PER_TICK, AiBuilderConfig.MAX_BLOCKS_PER_TICK,
                        () -> draft.aiBlocksPerTick, v -> draft.aiBlocksPerTick = v, editable);
                addIntField("ai_cooldown_seconds", AiBuilderConfig.MIN_COOLDOWN_SECONDS, AiBuilderConfig.MAX_COOLDOWN_SECONDS,
                        () -> draft.aiCooldownSeconds, v -> draft.aiCooldownSeconds = v, editable);
                addIntField("ai_energy_cost", AiBuilderConfig.MIN_ENERGY_COST, AiBuilderConfig.MAX_ENERGY_COST,
                        () -> draft.aiEnergyCost, v -> draft.aiEnergyCost = v, editable);
            }
            case CLIENT -> {
                addBooleanToggle("enable_ar_hud", () -> draft.enableArHud, v -> draft.enableArHud = v, editable);
                addDoubleSlider("hud_opacity", ClientConfig.MIN_OPACITY, ClientConfig.MAX_OPACITY, 0.05, "",
                        () -> draft.hudOpacity, v -> draft.hudOpacity = v, editable);
                addBooleanToggle("show_crosshair_action_cards",
                        () -> draft.showCrosshairActionCards, v -> draft.showCrosshairActionCards = v, editable);
            }
        }
    }

    private void addIntField(String key, int min, int max, IntSupplier getter, IntConsumer setter, boolean editable) {
        Text label = Text.translatable("config.neurolink.option." + key);
        Text tip = Text.translatable("config.neurolink.tooltip." + key)
                .append("\n")
                .append(Text.translatable("config.neurolink.range_hint", min + " – " + max));
        rows.add(new IntFieldRow(label, tip, min, max, getter, setter, this::recheckValidationState));
    }

    private void addDoubleField(String key, double min, double max, DoubleSupplier getter, DoubleConsumer setter, boolean editable) {
        Text label = Text.translatable("config.neurolink.option." + key);
        Text tip = Text.translatable("config.neurolink.tooltip." + key)
                .append("\n")
                .append(Text.translatable("config.neurolink.range_hint", formatDouble(min) + " – " + formatDouble(max)));
        rows.add(new DoubleFieldRow(label, tip, min, max, getter, setter, this::recheckValidationState));
    }

    private void addDoubleSlider(
            String key,
            double min,
            double max,
            double step,
            String unitSuffix,
            DoubleSupplier getter,
            DoubleConsumer setter,
            boolean editable
    ) {
        Text label = Text.translatable("config.neurolink.option." + key);
        Text tip = Text.translatable("config.neurolink.tooltip." + key);
        rows.add(new DoubleSliderRow(label, tip, min, max, step, unitSuffix, getter, setter));
    }

    private void addIntSlider(String key, int min, int max, IntSupplier getter, IntConsumer setter, boolean editable) {
        Text label = Text.translatable("config.neurolink.option." + key);
        Text tip = Text.translatable("config.neurolink.tooltip." + key);
        rows.add(new IntSliderRow(label, tip, min, max, getter, setter));
    }

    private int getControlWidth() {
        if (selectedCategory == Category.AI_BUILDER) {
            return Math.min(220, Math.max(132, (panelWidth * 9) / 20));
        }
        return Math.min(136, Math.max(88, panelWidth / 3));
    }

    private void addSecretField(
            String key,
            int maxLen,
            Text placeholder,
            java.util.function.Supplier<String> getter,
            java.util.function.Consumer<String> setter,
            boolean editable
    ) {
        Text label = Text.translatable("config.neurolink.option." + key);
        Text tip = Text.translatable("config.neurolink.tooltip." + key);
        rows.add(new StringFieldRow(label, tip, maxLen, placeholder, getter, setter, true, null, null));
    }

    private void addModelField(
            String key,
            int maxLen,
            Text placeholder,
            java.util.function.Supplier<String> getter,
            java.util.function.Consumer<String> setter,
            boolean editable
    ) {
        Text label = Text.translatable("config.neurolink.option." + key);
        Text tip = Text.translatable("config.neurolink.tooltip." + key);
        rows.add(new StringFieldRow(
                label, tip, maxLen, placeholder, getter, setter, false,
                this::triggerFetchModels,
                btn -> fetchModelsBtn = btn
        ));
    }

    private void addStringField(
            String key,
            int maxLen,
            Text placeholder,
            java.util.function.Supplier<String> getter,
            java.util.function.Consumer<String> setter,
            boolean editable
    ) {
        Text label = Text.translatable("config.neurolink.option." + key);
        Text tip = Text.translatable("config.neurolink.tooltip." + key);
        rows.add(new StringFieldRow(label, tip, maxLen, placeholder, getter, setter, false, null, null));
    }

    private void triggerFetchModels() {
        if (isRemoteMultiplayer() || fetchingModels) {
            return;
        }
        AiBuilderConfig probe = new AiBuilderConfig(
                true, draft.aiApiBaseUrl, draft.aiApiKey, draft.aiModel,
                15, 24, 80, 12000, 32, 10, 80
        );
        if (!probe.hasUsableAuth()) {
            aiModelStatusError = true;
            aiModelStatusText = Text.translatable("config.neurolink.ai_fetch_need_key");
            return;
        }
        MinecraftClient mc = this.client != null ? this.client : MinecraftClient.getInstance();
        if (mc == null) {
            return;
        }
        fetchingModels = true;
        aiModelStatusError = false;
        aiModelStatusText = Text.translatable("config.neurolink.ai_fetch_loading");
        refreshFetchButtonState();

        CompletableFuture<AiBuilderHttpClient.ModelsResult> future =
                AiBuilderHttpClient.requestModelsAsync(draft.aiApiBaseUrl, draft.aiApiKey);
        modelFetchFuture = future;
        future.thenAccept(result -> mc.execute(() -> {
            if (modelFetchFuture != future) {
                return;
            }
            fetchingModels = false;
            modelFetchFuture = null;
            if (mc.currentScreen != this) {
                return;
            }
            if (result.isSuccess()) {
                aiModelStatusText = null;
                aiModelStatusError = false;
                refreshFetchButtonState();
                mc.setScreen(new AiModelPickerScreen(this, result.models(), draft.aiModel, chosen -> {
                    draft.aiModel = chosen;
                    aiModelStatusText = Text.translatable("config.neurolink.ai_fetch_selected", chosen);
                    aiModelStatusError = false;
                }));
            } else {
                aiModelStatusError = true;
                String msg = (result.errorMessage() == null || result.errorMessage().isBlank())
                        ? "Unknown error"
                        : result.errorMessage();
                aiModelStatusText = Text.translatable("config.neurolink.ai_fetch_failed", msg);
                refreshFetchButtonState();
            }
        }));
    }

    private void refreshFetchButtonState() {
        if (fetchModelsBtn != null) {
            fetchModelsBtn.setMessage(Text.translatable(
                    fetchingModels ? "config.neurolink.ai_fetch_busy" : "config.neurolink.ai_fetch_models"
            ));
            fetchModelsBtn.active = fetchModelsBtn.visible && isCurrentCategoryEditable() && !fetchingModels;
        }
    }

    private void addBooleanToggle(String key, java.util.function.BooleanSupplier getter, java.util.function.Consumer<Boolean> setter, boolean editable) {
        Text label = Text.translatable("config.neurolink.option." + key);
        Text tip = Text.translatable("config.neurolink.tooltip." + key);
        rows.add(new BooleanRow(label, tip, getter, setter));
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
        for (int i = 0; i < rows.size(); i++) {
            OptionRow row = rows.get(i);
            int rel = i - topRowIndex;
            boolean visible = rel >= 0 && rel < visibleRowsCount;
            int ry = viewportTop + rel * ROW_PITCH;
            row.layout(ry, visible, editable);
        }
        recheckValidationState();
    }

    private void saveAndClose() {
        if (isRemoteMultiplayer()) {
            ClientConfig savedClient = new ClientConfig(
                    draft.enableArHud,
                    draft.hudOpacity,
                    draft.showCrosshairActionCards
            );
            NeuroLinkConfigManager.saveClientOnly(savedClient);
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
        if (modelFetchFuture != null) {
            modelFetchFuture.cancel(true);
            modelFetchFuture = null;
        }
        fetchingModels = false;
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

        // Backdrop panel frame
        context.fill(panelLeft - 2, 18, panelLeft + panelWidth + 2, this.height - 32, 0xCC0C141A);
        context.fill(panelLeft, 20, panelLeft + panelWidth, this.height - 34, 0xDD0E171D);
        context.fill(panelLeft, 46, panelLeft + panelWidth, 47, 0xFF288B8C);

        // Header Title
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 8, 0xFFE6FAFF);

        // Read-only multiplayer banner or invalid-text warning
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
        } else if (selectedCategory == Category.AI_BUILDER && aiModelStatusText != null) {
            int col = aiModelStatusError ? 0xFFFF6E6E : (fetchingModels ? 0xFF2CE6D8 : 0xFF5FE89D);
            String raw = aiModelStatusText.getString();
            String shown = this.textRenderer.getWidth(raw) > panelWidth - 20
                    ? this.textRenderer.trimToWidth(raw, Math.max(40, panelWidth - 32)) + "..."
                    : raw;
            context.drawCenteredTextWithShadow(this.textRenderer, shown, this.width / 2, viewportBottom - 10, col);
        }

        // Draw option row backgrounds & labels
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

        // Draw slim scrollbar when content overflows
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

    private static String formatDouble(double value) {
        if (Math.abs(value - Math.round(value)) < 1.0E-5) {
            return String.format(Locale.ROOT, "%.1f", value);
        }
        String formatted = String.format(Locale.ROOT, "%.2f", value);
        if (formatted.endsWith("0")) {
            formatted = formatted.substring(0, formatted.length() - 1);
        }
        return formatted;
    }

    private interface OptionRow {
        Text label();

        Text tooltip();

        ClickableWidget widget();

        default List<ClickableWidget> allWidgets() {
            return List.of(widget());
        }

        void attachWidgets(int controlX, int controlW, boolean editable);

        void layout(int rowY, boolean visible, boolean editable);

        default boolean isValid() {
            return true;
        }

        default void tick() {
        }
    }

    private final class IntFieldRow implements OptionRow {
        private final Text label;
        private final Text tooltip;
        private final int min;
        private final int max;
        private final IntSupplier getter;
        private final IntConsumer setter;
        private final Runnable onValidationChange;
        private TextFieldWidget field;
        private boolean valid = true;

        IntFieldRow(Text label, Text tooltip, int min, int max, IntSupplier getter, IntConsumer setter, Runnable onValidationChange) {
            this.label = label;
            this.tooltip = tooltip;
            this.min = min;
            this.max = max;
            this.getter = getter;
            this.setter = setter;
            this.onValidationChange = onValidationChange;
        }

        @Override
        public Text label() {
            return label;
        }

        @Override
        public Text tooltip() {
            return tooltip;
        }

        @Override
        public ClickableWidget widget() {
            return field;
        }

        @Override
        public void attachWidgets(int controlX, int controlW, boolean editable) {
            field = new TextFieldWidget(textRenderer, controlX, viewportTop + 2, controlW, 18, label);
            field.setMaxLength(10);
            field.setText(Integer.toString(getter.getAsInt()));
            field.setUneditableColor(0xFF8EA3AE);
            field.setEditable(editable);
            field.setTooltip(Tooltip.of(tooltip));
            field.setChangedListener(text -> {
                try {
                    int parsed = Integer.parseInt(text.trim());
                    if (parsed < min || parsed > max) {
                        valid = false;
                        field.setEditableColor(0xFFFF6E6E);
                    } else {
                        valid = true;
                        field.setEditableColor(0xFFE4FAFA);
                        setter.accept(parsed);
                    }
                } catch (NumberFormatException ex) {
                    valid = false;
                    field.setEditableColor(0xFFFF6E6E);
                }
                onValidationChange.run();
            });
        }

        @Override
        public void layout(int rowY, boolean visible, boolean editable) {
            field.setX(panelLeft + panelWidth - field.getWidth() - 14);
            field.setY(rowY + 2);
            field.setVisible(visible);
            field.active = visible && editable;
            field.setEditable(visible && editable);
        }

        @Override
        public boolean isValid() {
            return valid;
        }

        @Override
        public void tick() {
            if (field != null && field.isVisible()) {
                field.tick();
            }
        }
    }

    private final class DoubleFieldRow implements OptionRow {
        private final Text label;
        private final Text tooltip;
        private final double min;
        private final double max;
        private final DoubleSupplier getter;
        private final DoubleConsumer setter;
        private final Runnable onValidationChange;
        private TextFieldWidget field;
        private boolean valid = true;

        DoubleFieldRow(Text label, Text tooltip, double min, double max, DoubleSupplier getter, DoubleConsumer setter, Runnable onValidationChange) {
            this.label = label;
            this.tooltip = tooltip;
            this.min = min;
            this.max = max;
            this.getter = getter;
            this.setter = setter;
            this.onValidationChange = onValidationChange;
        }

        @Override
        public Text label() {
            return label;
        }

        @Override
        public Text tooltip() {
            return tooltip;
        }

        @Override
        public ClickableWidget widget() {
            return field;
        }

        @Override
        public void attachWidgets(int controlX, int controlW, boolean editable) {
            field = new TextFieldWidget(textRenderer, controlX, viewportTop + 2, controlW, 18, label);
            field.setMaxLength(12);
            field.setText(formatDouble(getter.getAsDouble()));
            field.setUneditableColor(0xFF8EA3AE);
            field.setEditable(editable);
            field.setTooltip(Tooltip.of(tooltip));
            field.setChangedListener(text -> {
                try {
                    double parsed = Double.parseDouble(text.trim());
                    if (!Double.isFinite(parsed) || parsed < min || parsed > max) {
                        valid = false;
                        field.setEditableColor(0xFFFF6E6E);
                    } else {
                        valid = true;
                        field.setEditableColor(0xFFE4FAFA);
                        setter.accept(parsed);
                    }
                } catch (NumberFormatException ex) {
                    valid = false;
                    field.setEditableColor(0xFFFF6E6E);
                }
                onValidationChange.run();
            });
        }

        @Override
        public void layout(int rowY, boolean visible, boolean editable) {
            field.setX(panelLeft + panelWidth - field.getWidth() - 14);
            field.setY(rowY + 2);
            field.setVisible(visible);
            field.active = visible && editable;
            field.setEditable(visible && editable);
        }

        @Override
        public boolean isValid() {
            return valid;
        }

        @Override
        public void tick() {
            if (field != null && field.isVisible()) {
                field.tick();
            }
        }
    }

    private final class DoubleSliderRow implements OptionRow {
        private final Text label;
        private final Text tooltip;
        private final double min;
        private final double max;
        private final double step;
        private final String unitSuffix;
        private final DoubleSupplier getter;
        private final DoubleConsumer setter;
        private SliderWidget slider;

        DoubleSliderRow(
                Text label,
                Text tooltip,
                double min,
                double max,
                double step,
                String unitSuffix,
                DoubleSupplier getter,
                DoubleConsumer setter
        ) {
            this.label = label;
            this.tooltip = tooltip;
            this.min = min;
            this.max = max;
            this.step = step;
            this.unitSuffix = unitSuffix;
            this.getter = getter;
            this.setter = setter;
        }

        @Override
        public Text label() {
            return label;
        }

        @Override
        public Text tooltip() {
            return tooltip;
        }

        @Override
        public ClickableWidget widget() {
            return slider;
        }

        @Override
        public void attachWidgets(int controlX, int controlW, boolean editable) {
            double norm = MathHelper.clamp((getter.getAsDouble() - min) / Math.max(1.0E-6, max - min), 0.0, 1.0);
            slider = new SliderWidget(controlX, viewportTop + 1, controlW, 20, Text.empty(), norm) {
                {
                    updateMessage();
                }

                private double snapValue() {
                    double raw = min + this.value * (max - min);
                    double snapped = Math.round(raw / step) * step;
                    return MathHelper.clamp(Math.round(snapped * 100.0) / 100.0, min, max);
                }

                @Override
                protected void updateMessage() {
                    setMessage(Text.literal(formatDouble(snapValue()) + unitSuffix));
                }

                @Override
                protected void applyValue() {
                    setter.accept(snapValue());
                }
            };
            slider.setTooltip(Tooltip.of(tooltip));
            slider.active = editable;
        }

        @Override
        public void layout(int rowY, boolean visible, boolean editable) {
            slider.setX(panelLeft + panelWidth - slider.getWidth() - 14);
            slider.setY(rowY + 1);
            slider.visible = visible;
            slider.active = visible && editable;
        }
    }

    private final class IntSliderRow implements OptionRow {
        private final Text label;
        private final Text tooltip;
        private final int min;
        private final int max;
        private final IntSupplier getter;
        private final IntConsumer setter;
        private SliderWidget slider;

        IntSliderRow(Text label, Text tooltip, int min, int max, IntSupplier getter, IntConsumer setter) {
            this.label = label;
            this.tooltip = tooltip;
            this.min = min;
            this.max = max;
            this.getter = getter;
            this.setter = setter;
        }

        @Override
        public Text label() {
            return label;
        }

        @Override
        public Text tooltip() {
            return tooltip;
        }

        @Override
        public ClickableWidget widget() {
            return slider;
        }

        @Override
        public void attachWidgets(int controlX, int controlW, boolean editable) {
            double norm = MathHelper.clamp((getter.getAsInt() - min) / (double) Math.max(1, max - min), 0.0, 1.0);
            slider = new SliderWidget(controlX, viewportTop + 1, controlW, 20, Text.empty(), norm) {
                {
                    updateMessage();
                }

                private int snapValue() {
                    int snapped = (int) Math.round(min + this.value * (max - min));
                    return MathHelper.clamp(snapped, min, max);
                }

                @Override
                protected void updateMessage() {
                    setMessage(Text.literal(Integer.toString(snapValue())));
                }

                @Override
                protected void applyValue() {
                    setter.accept(snapValue());
                }
            };
            slider.setTooltip(Tooltip.of(tooltip));
            slider.active = editable;
        }

        @Override
        public void layout(int rowY, boolean visible, boolean editable) {
            slider.setX(panelLeft + panelWidth - slider.getWidth() - 14);
            slider.setY(rowY + 1);
            slider.visible = visible;
            slider.active = visible && editable;
        }
    }

    private final class BooleanRow implements OptionRow {
        private final Text label;
        private final Text tooltip;
        private final java.util.function.BooleanSupplier getter;
        private final java.util.function.Consumer<Boolean> setter;
        private CyclingButtonWidget<Boolean> toggle;

        BooleanRow(Text label, Text tooltip, java.util.function.BooleanSupplier getter, java.util.function.Consumer<Boolean> setter) {
            this.label = label;
            this.tooltip = tooltip;
            this.getter = getter;
            this.setter = setter;
        }

        @Override
        public Text label() {
            return label;
        }

        @Override
        public Text tooltip() {
            return tooltip;
        }

        @Override
        public ClickableWidget widget() {
            return toggle;
        }

        @Override
        public void attachWidgets(int controlX, int controlW, boolean editable) {
            toggle = CyclingButtonWidget.onOffBuilder(getter.getAsBoolean())
                    .omitKeyText()
                    .build(controlX, viewportTop + 1, controlW, 20, label, (btn, val) -> setter.accept(val));
            toggle.setTooltip(Tooltip.of(tooltip));
            toggle.active = editable;
        }

        @Override
        public void layout(int rowY, boolean visible, boolean editable) {
            toggle.setX(panelLeft + panelWidth - toggle.getWidth() - 14);
            toggle.setY(rowY + 1);
            toggle.visible = visible;
            toggle.active = visible && editable;
        }
    }

    private final class StringFieldRow implements OptionRow {
        private final Text label;
        private final Text tooltip;
        private final int maxLen;
        private final Text placeholder;
        private final java.util.function.Supplier<String> getter;
        private final java.util.function.Consumer<String> setter;
        private final boolean secret;
        private final @Nullable Runnable actionCallback;
        private final @Nullable java.util.function.Consumer<ButtonWidget> actionButtonRef;
        private boolean revealSecret = false;
        private TextFieldWidget field;
        private ButtonWidget sideBtn;

        StringFieldRow(
                Text label,
                Text tooltip,
                int maxLen,
                Text placeholder,
                java.util.function.Supplier<String> getter,
                java.util.function.Consumer<String> setter,
                boolean secret,
                @Nullable Runnable actionCallback,
                @Nullable java.util.function.Consumer<ButtonWidget> actionButtonRef
        ) {
            this.label = label;
            this.tooltip = tooltip;
            this.maxLen = maxLen;
            this.placeholder = placeholder;
            this.getter = getter;
            this.setter = setter;
            this.secret = secret;
            this.actionCallback = actionCallback;
            this.actionButtonRef = actionButtonRef;
        }

        @Override
        public Text label() {
            return label;
        }

        @Override
        public Text tooltip() {
            return tooltip;
        }

        @Override
        public ClickableWidget widget() {
            return field;
        }

        @Override
        public List<ClickableWidget> allWidgets() {
            return sideBtn != null ? List.of(field, sideBtn) : List.of(field);
        }

        @Override
        public void attachWidgets(int controlX, int controlW, boolean editable) {
            boolean hasSideBtn = secret || actionCallback != null;
            int btnW = hasSideBtn ? 34 : 0;
            int gap = hasSideBtn ? 4 : 0;
            int fieldW = Math.max(54, controlW - btnW - gap);

            field = new TextFieldWidget(textRenderer, controlX, viewportTop + 2, fieldW, 18, label);
            field.setMaxLength(maxLen);
            field.setText(getter.get() != null ? getter.get() : "");
            if (placeholder != null) {
                field.setPlaceholder(placeholder);
            }
            field.setEditableColor(0xFFE4FAFA);
            field.setUneditableColor(0xFF8EA3AE);
            field.setEditable(editable);
            field.setTooltip(Tooltip.of(tooltip));
            field.setChangedListener(text -> {
                if (editable) {
                    setter.accept(text);
                }
            });
            if (secret) {
                field.setRenderTextProvider((str, firstCharIdx) -> {
                    if (revealSecret || str == null || str.isEmpty()) {
                        return OrderedText.styledForwardsVisitedString(str == null ? "" : str, Style.EMPTY);
                    }
                    return OrderedText.styledForwardsVisitedString("•".repeat(str.length()), Style.EMPTY);
                });
                sideBtn = ButtonWidget.builder(
                        revealButtonLabel(),
                        btn -> {
                            revealSecret = !revealSecret;
                            btn.setMessage(revealButtonLabel());
                        }
                ).dimensions(controlX + fieldW + gap, viewportTop + 2, btnW, 18).build();
                sideBtn.active = editable;
            } else if (actionCallback != null) {
                sideBtn = ButtonWidget.builder(
                        Text.translatable(fetchingModels ? "config.neurolink.ai_fetch_busy" : "config.neurolink.ai_fetch_models"),
                        btn -> actionCallback.run()
                ).dimensions(controlX + fieldW + gap, viewportTop + 2, btnW, 18).build();
                sideBtn.setTooltip(Tooltip.of(Text.translatable("config.neurolink.ai_fetch_tooltip")));
                sideBtn.active = editable && !fetchingModels;
                if (actionButtonRef != null) {
                    actionButtonRef.accept(sideBtn);
                }
            }
        }

        private Text revealButtonLabel() {
            return Text.translatable(revealSecret ? "config.neurolink.secret_hide" : "config.neurolink.secret_show");
        }

        @Override
        public void layout(int rowY, boolean visible, boolean editable) {
            boolean hasSideBtn = sideBtn != null;
            int btnW = hasSideBtn ? 34 : 0;
            int gap = hasSideBtn ? 4 : 0;
            int rightEdge = panelLeft + panelWidth - 14;
            if (sideBtn != null) {
                sideBtn.setX(rightEdge - btnW);
                sideBtn.setY(rowY + 2);
                sideBtn.visible = visible;
                sideBtn.active = visible && editable && (secret || !fetchingModels);
                field.setX(rightEdge - btnW - gap - field.getWidth());
            } else {
                field.setX(rightEdge - field.getWidth());
            }
            field.setY(rowY + 2);
            field.setVisible(visible);
            field.active = visible && editable;
            field.setEditable(visible && editable);
        }

        @Override
        public void tick() {
            if (field != null && field.isVisible()) {
                field.tick();
            }
        }
    }

    private static final class DraftConfig {
        int t1MaxEnergy;
        int t2MaxEnergy;
        int t3MaxEnergy;
        int t1SignalRadius;
        int t2SignalRadius;
        int t3SignalRadius;
        int chargerMaxBuffer;
        int chargerRatePerTick;

        double energyCostMultiplier;
        int remotePullCost;
        int remoteInteractCost;
        int projectileTrackingCost;
        int telekineticHoverCost;
        int telekineticActionCost;
        double projectionEnergyMultiplier;

        double naturalDecayPerSecond;
        double damageOverloadMultiplier;
        double outOfRangeDisconnectSeconds;
        double backlashCooldownSeconds;

        double remotePullMaxRange;
        double telekineticWorkT1Range;
        double telekineticWorkT2Range;
        double telekineticWorkT3Range;
        double remoteInteractMaxRange;
        int remoteInteractMaxBindings;
        double projectileTrackingMaxRange;
        double projectileTrackingConeHalfAngle;

        boolean enableArHud;
        double hudOpacity;
        boolean showCrosshairActionCards;

        boolean aiEnabled;
        String aiApiBaseUrl;
        String aiApiKey;
        String aiModel;
        int aiTimeoutSeconds;
        int aiMaxBuildSize;
        int aiMaxPrimitivesPerRequest;
        int aiMaxBlocksPerBuild;
        int aiBlocksPerTick;
        int aiCooldownSeconds;
        int aiEnergyCost;
        int virtualSpaceRadius=96;
        AiBuilderConfig policy=AiBuilderConfig.DEFAULTS;

        static DraftConfig fromConfigs(NeuroLinkConfig gameplay, ClientConfig clientCfg, AiBuilderConfig aiCfg) {
            DraftConfig d = new DraftConfig();
            d.t1MaxEnergy = gameplay.interfaces().t1MaxEnergy();
            d.t2MaxEnergy = gameplay.interfaces().t2MaxEnergy();
            d.t3MaxEnergy = gameplay.interfaces().t3MaxEnergy();
            d.t1SignalRadius = gameplay.interfaces().t1SignalRadius();
            d.t2SignalRadius = gameplay.interfaces().t2SignalRadius();
            d.t3SignalRadius = gameplay.interfaces().t3SignalRadius();
            d.chargerMaxBuffer = gameplay.interfaces().chargerMaxBuffer();
            d.chargerRatePerTick = gameplay.interfaces().chargerRatePerTick();

            d.energyCostMultiplier = gameplay.energy().energyCostMultiplier();
            d.remotePullCost = gameplay.energy().remotePullCost();
            d.remoteInteractCost = gameplay.energy().remoteInteractCost();
            d.projectileTrackingCost = gameplay.energy().projectileTrackingCost();
            d.telekineticHoverCost = gameplay.energy().telekineticHoverCost();
            d.telekineticActionCost = gameplay.energy().telekineticActionCost();
            d.projectionEnergyMultiplier = gameplay.energy().projectionEnergyMultiplier();

            d.naturalDecayPerSecond = gameplay.overload().naturalDecayPerSecond();
            d.damageOverloadMultiplier = gameplay.overload().damageOverloadMultiplier();
            d.outOfRangeDisconnectSeconds = gameplay.overload().outOfRangeDisconnectSeconds();
            d.backlashCooldownSeconds = gameplay.overload().backlashCooldownSeconds();

            d.remotePullMaxRange = gameplay.abilities().remotePullMaxRange();
            d.telekineticWorkT1Range = gameplay.abilities().telekineticWorkT1Range();
            d.telekineticWorkT2Range = gameplay.abilities().telekineticWorkT2Range();
            d.telekineticWorkT3Range = gameplay.abilities().telekineticWorkT3Range();
            d.remoteInteractMaxRange = gameplay.abilities().remoteInteractMaxRange();
            d.remoteInteractMaxBindings = gameplay.abilities().remoteInteractMaxBindings();
            d.projectileTrackingMaxRange = gameplay.abilities().projectileTrackingMaxRange();
            d.projectileTrackingConeHalfAngle = gameplay.abilities().projectileTrackingConeHalfAngle();

            d.enableArHud = clientCfg.enableArHud();
            d.hudOpacity = clientCfg.hudOpacity();
            d.showCrosshairActionCards = clientCfg.showCrosshairActionCards();

            AiBuilderConfig safeAi = aiCfg != null ? aiCfg : AiBuilderConfig.DEFAULTS;
            d.aiEnabled = safeAi.enabled();
            d.aiApiBaseUrl = safeAi.apiBaseUrl();
            d.aiApiKey = safeAi.apiKey();
            d.aiModel = safeAi.model();
            d.aiTimeoutSeconds = safeAi.timeoutSeconds();
            d.aiMaxBuildSize = safeAi.maxBuildSize();
            d.aiMaxPrimitivesPerRequest = safeAi.maxPrimitivesPerRequest();
            d.aiMaxBlocksPerBuild = safeAi.maxBlocksPerBuild();
            d.aiBlocksPerTick = safeAi.blocksPerTick();
            d.aiCooldownSeconds = safeAi.cooldownSeconds();
            d.virtualSpaceRadius=gameplay.abilities().virtualSpaceRadius();
            d.policy=safeAi;
            d.aiEnergyCost = safeAi.energyCost();
            return d;
        }

        void resetAll() {
            DraftConfig defaults = fromConfigs(NeuroLinkConfig.DEFAULTS, ClientConfig.DEFAULTS, AiBuilderConfig.DEFAULTS);
            copyGameplayFrom(defaults);
            copyAiBuilderFrom(defaults);
            resetClientOnly();
        }

        void resetClientOnly() {
            ClientConfig c = ClientConfig.DEFAULTS;
            enableArHud = c.enableArHud();
            hudOpacity = c.hudOpacity();
            showCrosshairActionCards = c.showCrosshairActionCards();
        }

        private void copyGameplayFrom(DraftConfig other) {
            t1MaxEnergy = other.t1MaxEnergy;
            t2MaxEnergy = other.t2MaxEnergy;
            t3MaxEnergy = other.t3MaxEnergy;
            t1SignalRadius = other.t1SignalRadius;
            t2SignalRadius = other.t2SignalRadius;
            t3SignalRadius = other.t3SignalRadius;
            chargerMaxBuffer = other.chargerMaxBuffer;
            chargerRatePerTick = other.chargerRatePerTick;

            energyCostMultiplier = other.energyCostMultiplier;
            remotePullCost = other.remotePullCost;
            remoteInteractCost = other.remoteInteractCost;
            projectileTrackingCost = other.projectileTrackingCost;
            telekineticHoverCost = other.telekineticHoverCost;
            telekineticActionCost = other.telekineticActionCost;
            projectionEnergyMultiplier = other.projectionEnergyMultiplier;

            naturalDecayPerSecond = other.naturalDecayPerSecond;
            damageOverloadMultiplier = other.damageOverloadMultiplier;
            outOfRangeDisconnectSeconds = other.outOfRangeDisconnectSeconds;
            backlashCooldownSeconds = other.backlashCooldownSeconds;

            remotePullMaxRange = other.remotePullMaxRange;
            telekineticWorkT1Range = other.telekineticWorkT1Range;
            telekineticWorkT2Range = other.telekineticWorkT2Range;
            telekineticWorkT3Range = other.telekineticWorkT3Range;
            remoteInteractMaxRange = other.remoteInteractMaxRange;
            remoteInteractMaxBindings = other.remoteInteractMaxBindings;
            projectileTrackingMaxRange = other.projectileTrackingMaxRange;
            projectileTrackingConeHalfAngle = other.projectileTrackingConeHalfAngle;
        }

        private void copyAiBuilderFrom(DraftConfig other) {
            aiEnabled = other.aiEnabled;
            aiApiBaseUrl = other.aiApiBaseUrl;
            aiApiKey = other.aiApiKey;
            aiModel = other.aiModel;
            aiTimeoutSeconds = other.aiTimeoutSeconds;
            aiMaxBuildSize = other.aiMaxBuildSize;
            aiMaxPrimitivesPerRequest = other.aiMaxPrimitivesPerRequest;
            aiMaxBlocksPerBuild = other.aiMaxBlocksPerBuild;
            aiBlocksPerTick = other.aiBlocksPerTick;
            aiCooldownSeconds = other.aiCooldownSeconds;
            virtualSpaceRadius=other.virtualSpaceRadius;
            policy=other.policy;
            aiEnergyCost = other.aiEnergyCost;
        }

        NeuroLinkConfig toConfig() {
            return new NeuroLinkConfig(
                    new InterfacesConfig(
                            t1MaxEnergy, t2MaxEnergy, t3MaxEnergy,
                            t1SignalRadius, t2SignalRadius, t3SignalRadius,
                            chargerMaxBuffer, chargerRatePerTick
                    ),
                    new EnergyConfig(
                            energyCostMultiplier,
                            remotePullCost, remoteInteractCost, projectileTrackingCost,
                            telekineticHoverCost, telekineticActionCost,
                            projectionEnergyMultiplier
                    ),
                    new OverloadConfig(
                            naturalDecayPerSecond, damageOverloadMultiplier,
                            outOfRangeDisconnectSeconds, backlashCooldownSeconds
                    ),
                    new AbilitiesConfig(
                            remotePullMaxRange,
                            telekineticWorkT1Range, telekineticWorkT2Range, telekineticWorkT3Range,
                            remoteInteractMaxRange, remoteInteractMaxBindings,
                            projectileTrackingMaxRange, projectileTrackingConeHalfAngle, virtualSpaceRadius
                    ),
                    new ClientConfig(enableArHud, hudOpacity, showCrosshairActionCards),
                    new AiBuilderConfig(
                            aiEnabled, aiApiBaseUrl, aiApiKey, aiModel,
                            aiTimeoutSeconds, aiMaxBuildSize, aiMaxPrimitivesPerRequest,
                            aiMaxBlocksPerBuild, aiBlocksPerTick, aiCooldownSeconds, aiEnergyCost,
                            policy.blocksPerEnergy(),policy.globalBlocksPerTick(),policy.maxConcurrentRequests(),policy.dailyCallLimit(),policy.allowVision(),policy.allowedModBlocks(),policy.maxProjectSize()
                    )
            );
        }
    }
}
