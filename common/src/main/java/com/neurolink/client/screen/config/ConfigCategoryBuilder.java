package com.neurolink.client.screen.config;

import com.neurolink.client.screen.config.ConfigOptionRows.ActionButtonRow;
import com.neurolink.client.screen.config.ConfigOptionRows.BooleanRow;
import com.neurolink.client.screen.config.ConfigOptionRows.DoubleFieldRow;
import com.neurolink.client.screen.config.ConfigOptionRows.DoubleSliderRow;
import com.neurolink.client.screen.config.ConfigOptionRows.IntFieldRow;
import com.neurolink.client.screen.config.ConfigOptionRows.IntSliderRow;
import com.neurolink.client.screen.config.ConfigOptionRows.OptionRow;
import com.neurolink.client.screen.config.ConfigOptionRows.SectionHeaderRow;
import com.neurolink.client.screen.config.ConfigOptionRows.TicksSecondsSliderRow;
import com.neurolink.config.NeuroLinkConfig;
import com.neurolink.config.NeuroLinkConfig.AbilitiesConfig;
import com.neurolink.config.NeuroLinkConfig.ClientConfig;
import com.neurolink.config.NeuroLinkConfig.EnergyConfig;
import com.neurolink.config.NeuroLinkConfig.InterfacesConfig;
import com.neurolink.config.NeuroLinkConfig.OverloadConfig;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import net.minecraft.network.chat.Component;

/**
 * Defines configuration categories, mutable draft state with dirty comparison,
 * section headers, and row-list construction for each NeuroLink configuration tab.
 */
public final class ConfigCategoryBuilder {
    public enum Category {
        INTERFACES("interfaces", true),
        ENERGY("energy", true),
        OVERLOAD("overload", true),
        ABILITIES("abilities", true),
        CLIENT("client", false);

        public final String key;
        public final boolean serverControlled;

        Category(String key, boolean serverControlled) {
            this.key = key;
            this.serverControlled = serverControlled;
        }

        public Component displayName() {
            return Component.translatable("config.neurolink.category." + key);
        }
    }

    private ConfigCategoryBuilder() {
    }

    public static List<OptionRow> buildRows(
            Category category,
            DraftConfig draft,
            boolean readOnly,
            Runnable onStateChange,
            Runnable onOpenChargerFuels
    ) {
        List<OptionRow> rows = new ArrayList<>();
        InterfacesConfig defI = InterfacesConfig.DEFAULTS;
        EnergyConfig defE = EnergyConfig.DEFAULTS;
        OverloadConfig defO = OverloadConfig.DEFAULTS;
        AbilitiesConfig defA = AbilitiesConfig.DEFAULTS;
        ClientConfig defC = ClientConfig.DEFAULTS;

        switch (category) {
            case INTERFACES -> {
                addSection(rows, "interfaces_specs");
                addIntField(rows, "t1_max_energy", InterfacesConfig.MIN_ENERGY, InterfacesConfig.MAX_ENERGY, defI.t1MaxEnergy(),
                        () -> draft.t1MaxEnergy, v -> draft.t1MaxEnergy = v, onStateChange);
                addIntField(rows, "t2_max_energy", InterfacesConfig.MIN_ENERGY, InterfacesConfig.MAX_ENERGY, defI.t2MaxEnergy(),
                        () -> draft.t2MaxEnergy, v -> draft.t2MaxEnergy = v, onStateChange);
                addIntField(rows, "t3_max_energy", InterfacesConfig.MIN_ENERGY, InterfacesConfig.MAX_ENERGY, defI.t3MaxEnergy(),
                        () -> draft.t3MaxEnergy, v -> draft.t3MaxEnergy = v, onStateChange);
                addIntField(rows, "t1_signal_radius", InterfacesConfig.MIN_RADIUS, InterfacesConfig.MAX_RADIUS, defI.t1SignalRadius(),
                        () -> draft.t1SignalRadius, v -> draft.t1SignalRadius = v, onStateChange);
                addIntField(rows, "t2_signal_radius", InterfacesConfig.MIN_RADIUS, InterfacesConfig.MAX_RADIUS, defI.t2SignalRadius(),
                        () -> draft.t2SignalRadius, v -> draft.t2SignalRadius = v, onStateChange);
                addIntField(rows, "t3_signal_radius", InterfacesConfig.MIN_RADIUS, InterfacesConfig.MAX_RADIUS, defI.t3SignalRadius(),
                        () -> draft.t3SignalRadius, v -> draft.t3SignalRadius = v, onStateChange);

                addSection(rows, "interfaces_charger");
                addIntField(rows, "charger_max_buffer", InterfacesConfig.MIN_ENERGY, InterfacesConfig.MAX_ENERGY, defI.chargerMaxBuffer(),
                        () -> draft.chargerMaxBuffer, v -> draft.chargerMaxBuffer = v, onStateChange);
                addIntField(rows, "charger_rate_per_tick", InterfacesConfig.MIN_CHARGER_RATE, InterfacesConfig.MAX_CHARGER_RATE, defI.chargerRatePerTick(),
                        () -> draft.chargerRatePerTick, v -> draft.chargerRatePerTick = v, onStateChange);
            }
            case ENERGY -> {
                addSection(rows, "energy_multipliers");
                addDoubleSlider(rows, "energy_cost_multiplier", EnergyConfig.MIN_MULTIPLIER, EnergyConfig.MAX_MULTIPLIER, 0.1, defE.energyCostMultiplier(),
                        v -> ConfigOptionRows.formatDouble(v) + "x",
                        () -> draft.energyCostMultiplier, v -> draft.energyCostMultiplier = v, onStateChange);
                addDoubleSlider(rows, "projection_energy_multiplier", EnergyConfig.MIN_MULTIPLIER, EnergyConfig.MAX_MULTIPLIER, 0.1, defE.projectionEnergyMultiplier(),
                        v -> ConfigOptionRows.formatDouble(v) + "x",
                        () -> draft.projectionEnergyMultiplier, v -> draft.projectionEnergyMultiplier = v, onStateChange);

                addSection(rows, "energy_abilities");
                addIntField(rows, "remote_pull_cost", EnergyConfig.MIN_COST, EnergyConfig.MAX_COST, defE.remotePullCost(),
                        () -> draft.remotePullCost, v -> draft.remotePullCost = v, onStateChange);
                addIntField(rows, "remote_interact_cost", EnergyConfig.MIN_COST, EnergyConfig.MAX_COST, defE.remoteInteractCost(),
                        () -> draft.remoteInteractCost, v -> draft.remoteInteractCost = v, onStateChange);
                addIntField(rows, "projectile_tracking_cost", EnergyConfig.MIN_COST, EnergyConfig.MAX_COST, defE.projectileTrackingCost(),
                        () -> draft.projectileTrackingCost, v -> draft.projectileTrackingCost = v, onStateChange);
                addIntField(rows, "telekinetic_hover_cost", EnergyConfig.MIN_COST, EnergyConfig.MAX_COST, defE.telekineticHoverCost(),
                        () -> draft.telekineticHoverCost, v -> draft.telekineticHoverCost = v, onStateChange);
                addIntField(rows, "telekinetic_action_cost", EnergyConfig.MIN_COST, EnergyConfig.MAX_COST, defE.telekineticActionCost(),
                        () -> draft.telekineticActionCost, v -> draft.telekineticActionCost = v, onStateChange);
                addIntSlider(rows, "danger_scan_cost", EnergyConfig.MIN_DANGER_SCAN_COST, EnergyConfig.MAX_DANGER_SCAN_COST, defE.dangerScanCost(), " NL",
                        () -> draft.dangerScanCost, v -> draft.dangerScanCost = v, onStateChange);

                addSection(rows, "energy_stealth");
                addIntField(rows, "stealth_start_cost", EnergyConfig.MIN_STEALTH_START_COST, EnergyConfig.MAX_STEALTH_START_COST, defE.stealthStartCost(),
                        () -> draft.stealthStartCost, v -> draft.stealthStartCost = v, onStateChange);
                addIntField(rows, "stealth_cost_per_second", EnergyConfig.MIN_STEALTH_PER_SEC_COST, EnergyConfig.MAX_STEALTH_PER_SEC_COST, defE.stealthCostPerSecond(),
                        () -> draft.stealthCostPerSecond, v -> draft.stealthCostPerSecond = v, onStateChange);

                addSection(rows, "energy_fuels");
                rows.add(new ActionButtonRow(
                        Component.translatable("config.neurolink.option.charger_fuels"),
                        Component.translatable("config.neurolink.tooltip.charger_fuels"),
                        () -> Component.translatable(
                                readOnly ? "config.neurolink.charger_fuels.view" : "config.neurolink.charger_fuels.manage",
                                draft.chargerFuels.size()
                        ),
                        onOpenChargerFuels,
                        () -> !draft.chargerFuels.equals(defE.chargerFuels()),
                        () -> {
                            draft.chargerFuels = new LinkedHashMap<>(defE.chargerFuels());
                            onStateChange.run();
                        }
                ));
            }
            case OVERLOAD -> {
                addSection(rows, "overload_rules");
                addDoubleSlider(rows, "natural_decay_per_second", OverloadConfig.MIN_DECAY, OverloadConfig.MAX_DECAY, 0.1, defO.naturalDecayPerSecond(),
                        v -> ConfigOptionRows.formatDouble(v) + "/s",
                        () -> draft.naturalDecayPerSecond, v -> draft.naturalDecayPerSecond = v, onStateChange);
                addDoubleSlider(rows, "damage_overload_multiplier", OverloadConfig.MIN_DAMAGE_MULT, OverloadConfig.MAX_DAMAGE_MULT, 0.25, defO.damageOverloadMultiplier(),
                        v -> ConfigOptionRows.formatDouble(v) + "x",
                        () -> draft.damageOverloadMultiplier, v -> draft.damageOverloadMultiplier = v, onStateChange);
                addDoubleSlider(rows, "out_of_range_disconnect_seconds", OverloadConfig.MIN_OOR_SECONDS, OverloadConfig.MAX_OOR_SECONDS, 0.5, defO.outOfRangeDisconnectSeconds(),
                        v -> ConfigOptionRows.formatDouble(v) + "s",
                        () -> draft.outOfRangeDisconnectSeconds, v -> draft.outOfRangeDisconnectSeconds = v, onStateChange);
                addDoubleSlider(rows, "backlash_cooldown_seconds", OverloadConfig.MIN_COOLDOWN_SECONDS, OverloadConfig.MAX_COOLDOWN_SECONDS, 1.0, defO.backlashCooldownSeconds(),
                        v -> ConfigOptionRows.formatDouble(v) + "s",
                        () -> draft.backlashCooldownSeconds, v -> draft.backlashCooldownSeconds = v, onStateChange);
            }
            case ABILITIES -> {
                addSection(rows, "abilities_remote");
                addDoubleField(rows, "remote_pull_max_range", AbilitiesConfig.MIN_RANGE, AbilitiesConfig.MAX_RANGE, defA.remotePullMaxRange(),
                        () -> draft.remotePullMaxRange, v -> draft.remotePullMaxRange = v, onStateChange);
                addDoubleField(rows, "remote_interact_max_range", AbilitiesConfig.MIN_RANGE, AbilitiesConfig.MAX_RANGE, defA.remoteInteractMaxRange(),
                        () -> draft.remoteInteractMaxRange, v -> draft.remoteInteractMaxRange = v, onStateChange);
                addIntSlider(rows, "remote_interact_max_bindings", AbilitiesConfig.MIN_BINDINGS, AbilitiesConfig.MAX_BINDINGS, defA.remoteInteractMaxBindings(), "",
                        () -> draft.remoteInteractMaxBindings, v -> draft.remoteInteractMaxBindings = v, onStateChange);

                addSection(rows, "abilities_telekinetic");
                addDoubleField(rows, "telekinetic_work_t1_range", AbilitiesConfig.MIN_RANGE, AbilitiesConfig.MAX_RANGE, defA.telekineticWorkT1Range(),
                        () -> draft.telekineticWorkT1Range, v -> draft.telekineticWorkT1Range = v, onStateChange);
                addDoubleField(rows, "telekinetic_work_t2_range", AbilitiesConfig.MIN_RANGE, AbilitiesConfig.MAX_RANGE, defA.telekineticWorkT2Range(),
                        () -> draft.telekineticWorkT2Range, v -> draft.telekineticWorkT2Range = v, onStateChange);
                addDoubleField(rows, "telekinetic_work_t3_range", AbilitiesConfig.MIN_RANGE, AbilitiesConfig.MAX_RANGE, defA.telekineticWorkT3Range(),
                        () -> draft.telekineticWorkT3Range, v -> draft.telekineticWorkT3Range = v, onStateChange);

                addSection(rows, "abilities_tracking");
                addDoubleField(rows, "projectile_tracking_max_range", AbilitiesConfig.MIN_TRACK_RANGE, AbilitiesConfig.MAX_TRACK_RANGE, defA.projectileTrackingMaxRange(),
                        () -> draft.projectileTrackingMaxRange, v -> draft.projectileTrackingMaxRange = v, onStateChange);
                addDoubleSlider(rows, "projectile_tracking_cone_half_angle", AbilitiesConfig.MIN_CONE_ANGLE, AbilitiesConfig.MAX_CONE_ANGLE, 1.0, defA.projectileTrackingConeHalfAngle(),
                        v -> ConfigOptionRows.formatDouble(v) + "°",
                        () -> draft.projectileTrackingConeHalfAngle, v -> draft.projectileTrackingConeHalfAngle = v, onStateChange);

                addSection(rows, "abilities_stealth");
                addDoubleField(rows, "stealth_max_range", AbilitiesConfig.MIN_STEALTH_RANGE, AbilitiesConfig.MAX_STEALTH_RANGE, defA.stealthMaxRange(),
                        () -> draft.stealthMaxRange, v -> draft.stealthMaxRange = v, onStateChange);
                addTicksSecondsSlider(rows, "stealth_cooldown_ticks",
                        AbilitiesConfig.MIN_STEALTH_COOLDOWN_TICKS, AbilitiesConfig.MAX_STEALTH_COOLDOWN_TICKS, defA.stealthCooldownTicks(),
                        () -> draft.stealthCooldownTicks, v -> draft.stealthCooldownTicks = v, onStateChange);

                addSection(rows, "abilities_danger_scan");
                addDoubleSlider(rows, "danger_scan_radius", AbilitiesConfig.MIN_DANGER_SCAN_RADIUS, AbilitiesConfig.MAX_DANGER_SCAN_RADIUS, 1.0, defA.dangerScanRadius(),
                        v -> ConfigOptionRows.formatDouble(v) + "m",
                        () -> draft.dangerScanRadius, v -> draft.dangerScanRadius = v, onStateChange);
                addTicksSecondsSlider(rows, "danger_scan_cooldown_ticks",
                        AbilitiesConfig.MIN_DANGER_SCAN_COOLDOWN_TICKS, AbilitiesConfig.MAX_DANGER_SCAN_COOLDOWN_TICKS, defA.dangerScanCooldownTicks(),
                        () -> draft.dangerScanCooldownTicks, v -> draft.dangerScanCooldownTicks = v, onStateChange);
            }
            case CLIENT -> {
                addSection(rows, "client_hud");
                addBooleanToggle(rows, "enable_ar_hud", defC.enableArHud(),
                        () -> draft.enableArHud, v -> draft.enableArHud = v, onStateChange);
                addDoubleSlider(rows, "hud_opacity", ClientConfig.MIN_OPACITY, ClientConfig.MAX_OPACITY, 0.05, defC.hudOpacity(),
                        ConfigOptionRows::formatPercent,
                        () -> draft.hudOpacity, v -> draft.hudOpacity = v, onStateChange);
                addBooleanToggle(rows, "show_crosshair_action_cards", defC.showCrosshairActionCards(),
                        () -> draft.showCrosshairActionCards, v -> draft.showCrosshairActionCards = v, onStateChange);

                addSection(rows, "client_terminal");
                addBooleanToggle(rows, "show_inventory_terminal_tabs", defC.showInventoryTerminalTabs(),
                        () -> draft.showInventoryTerminalTabs, v -> draft.showInventoryTerminalTabs = v, onStateChange);
                addIntSlider(rows, "inventory_terminal_tab_offset_x",
                        ClientConfig.MIN_TAB_OFFSET_X, ClientConfig.MAX_TAB_OFFSET_X, defC.inventoryTerminalTabOffsetX(), "px",
                        () -> draft.inventoryTerminalTabOffsetX, v -> draft.inventoryTerminalTabOffsetX = v, onStateChange);
                addIntSlider(rows, "inventory_terminal_tab_offset_y",
                        ClientConfig.MIN_TAB_OFFSET_Y, ClientConfig.MAX_TAB_OFFSET_Y, defC.inventoryTerminalTabOffsetY(), "px",
                        () -> draft.inventoryTerminalTabOffsetY, v -> draft.inventoryTerminalTabOffsetY = v, onStateChange);
            }
        }
        return rows;
    }

    private static void addSection(List<OptionRow> rows, String key) {
        rows.add(new SectionHeaderRow(Component.translatable("config.neurolink.section." + key)));
    }

    private static void addIntField(
            List<OptionRow> rows,
            String key,
            int min,
            int max,
            int defaultValue,
            IntSupplier getter,
            IntConsumer setter,
            Runnable onStateChange
    ) {
        Component label = Component.translatable("config.neurolink.option." + key);
        Component tip = Component.translatable("config.neurolink.tooltip." + key)
                .append("\n")
                .append(Component.translatable("config.neurolink.range_hint", min + " – " + max));
        rows.add(new IntFieldRow(label, tip, min, max, defaultValue, getter, setter, onStateChange));
    }

    private static void addDoubleField(
            List<OptionRow> rows,
            String key,
            double min,
            double max,
            double defaultValue,
            DoubleSupplier getter,
            DoubleConsumer setter,
            Runnable onStateChange
    ) {
        Component label = Component.translatable("config.neurolink.option." + key);
        Component tip = Component.translatable("config.neurolink.tooltip." + key)
                .append("\n")
                .append(Component.translatable("config.neurolink.range_hint",
                        ConfigOptionRows.formatDouble(min) + " – " + ConfigOptionRows.formatDouble(max)));
        rows.add(new DoubleFieldRow(label, tip, min, max, defaultValue, getter, setter, onStateChange));
    }

    private static void addDoubleSlider(
            List<OptionRow> rows,
            String key,
            double min,
            double max,
            double step,
            double defaultValue,
            DoubleFunction<String> formatter,
            DoubleSupplier getter,
            DoubleConsumer setter,
            Runnable onStateChange
    ) {
        Component label = Component.translatable("config.neurolink.option." + key);
        Component tip = Component.translatable("config.neurolink.tooltip." + key);
        rows.add(new DoubleSliderRow(label, tip, min, max, step, defaultValue, formatter, getter, setter, onStateChange));
    }

    private static void addTicksSecondsSlider(
            List<OptionRow> rows,
            String key,
            int minTicks,
            int maxTicks,
            int defaultTicks,
            IntSupplier getter,
            IntConsumer setter,
            Runnable onStateChange
    ) {
        Component label = Component.translatable("config.neurolink.option." + key);
        Component tip = Component.translatable("config.neurolink.tooltip." + key);
        rows.add(new TicksSecondsSliderRow(label, tip, minTicks, maxTicks, defaultTicks, 0.5, getter, setter, onStateChange));
    }

    private static void addIntSlider(
            List<OptionRow> rows,
            String key,
            int min,
            int max,
            int defaultValue,
            String unitSuffix,
            IntSupplier getter,
            IntConsumer setter,
            Runnable onStateChange
    ) {
        Component label = Component.translatable("config.neurolink.option." + key);
        Component tip = Component.translatable("config.neurolink.tooltip." + key);
        rows.add(new IntSliderRow(label, tip, min, max, defaultValue, unitSuffix, getter, setter, onStateChange));
    }

    private static void addBooleanToggle(
            List<OptionRow> rows,
            String key,
            boolean defaultValue,
            BooleanSupplier getter,
            Consumer<Boolean> setter,
            Runnable onStateChange
    ) {
        Component label = Component.translatable("config.neurolink.option." + key);
        Component tip = Component.translatable("config.neurolink.tooltip." + key);
        rows.add(new BooleanRow(label, tip, defaultValue, getter, setter, onStateChange));
    }

    private static boolean diff(double a, double b) {
        return Math.abs(a - b) > 1.0E-5;
    }

    public static final class DraftConfig {
        public int t1MaxEnergy;
        public int t2MaxEnergy;
        public int t3MaxEnergy;
        public int t1SignalRadius;
        public int t2SignalRadius;
        public int t3SignalRadius;
        public int chargerMaxBuffer;
        public int chargerRatePerTick;

        public double energyCostMultiplier;
        public int remotePullCost;
        public int remoteInteractCost;
        public int projectileTrackingCost;
        public int telekineticHoverCost;
        public int telekineticActionCost;
        public double projectionEnergyMultiplier;
        public int stealthStartCost;
        public int stealthCostPerSecond;
        public int dangerScanCost;
        public Map<String, Integer> chargerFuels = new LinkedHashMap<>(EnergyConfig.DEFAULT_CHARGER_FUELS);

        public double naturalDecayPerSecond;
        public double damageOverloadMultiplier;
        public double outOfRangeDisconnectSeconds;
        public double backlashCooldownSeconds;

        public double remotePullMaxRange;
        public double telekineticWorkT1Range;
        public double telekineticWorkT2Range;
        public double telekineticWorkT3Range;
        public double remoteInteractMaxRange;
        public int remoteInteractMaxBindings;
        public double projectileTrackingMaxRange;
        public double projectileTrackingConeHalfAngle;
        public double stealthMaxRange;
        public int stealthCooldownTicks;
        public double dangerScanRadius;
        public int dangerScanCooldownTicks;

        public boolean enableArHud;
        public double hudOpacity;
        public boolean showCrosshairActionCards;
        public boolean showInventoryTerminalTabs;
        public int inventoryTerminalTabOffsetX;
        public int inventoryTerminalTabOffsetY;

        public static DraftConfig fromConfigs(NeuroLinkConfig gameplay, ClientConfig clientCfg) {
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
            d.stealthStartCost = gameplay.energy().stealthStartCost();
            d.stealthCostPerSecond = gameplay.energy().stealthCostPerSecond();
            d.dangerScanCost = gameplay.energy().dangerScanCost();
            d.chargerFuels = new LinkedHashMap<>(gameplay.energy().chargerFuels());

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
            d.stealthMaxRange = gameplay.abilities().stealthMaxRange();
            d.stealthCooldownTicks = gameplay.abilities().stealthCooldownTicks();
            d.dangerScanRadius = gameplay.abilities().dangerScanRadius();
            d.dangerScanCooldownTicks = gameplay.abilities().dangerScanCooldownTicks();

            d.enableArHud = clientCfg.enableArHud();
            d.hudOpacity = clientCfg.hudOpacity();
            d.showCrosshairActionCards = clientCfg.showCrosshairActionCards();
            d.showInventoryTerminalTabs = clientCfg.showInventoryTerminalTabs();
            d.inventoryTerminalTabOffsetX = clientCfg.inventoryTerminalTabOffsetX();
            d.inventoryTerminalTabOffsetY = clientCfg.inventoryTerminalTabOffsetY();
            return d;
        }

        public DraftConfig copy() {
            DraftConfig c = new DraftConfig();
            c.copyGameplayFrom(this);
            c.enableArHud = this.enableArHud;
            c.hudOpacity = this.hudOpacity;
            c.showCrosshairActionCards = this.showCrosshairActionCards;
            c.showInventoryTerminalTabs = this.showInventoryTerminalTabs;
            c.inventoryTerminalTabOffsetX = this.inventoryTerminalTabOffsetX;
            c.inventoryTerminalTabOffsetY = this.inventoryTerminalTabOffsetY;
            return c;
        }

        public boolean isCategoryDirty(Category category, DraftConfig other) {
            return switch (category) {
                case INTERFACES -> t1MaxEnergy != other.t1MaxEnergy
                        || t2MaxEnergy != other.t2MaxEnergy
                        || t3MaxEnergy != other.t3MaxEnergy
                        || t1SignalRadius != other.t1SignalRadius
                        || t2SignalRadius != other.t2SignalRadius
                        || t3SignalRadius != other.t3SignalRadius
                        || chargerMaxBuffer != other.chargerMaxBuffer
                        || chargerRatePerTick != other.chargerRatePerTick;
                case ENERGY -> diff(energyCostMultiplier, other.energyCostMultiplier)
                        || diff(projectionEnergyMultiplier, other.projectionEnergyMultiplier)
                        || remotePullCost != other.remotePullCost
                        || remoteInteractCost != other.remoteInteractCost
                        || projectileTrackingCost != other.projectileTrackingCost
                        || telekineticHoverCost != other.telekineticHoverCost
                        || telekineticActionCost != other.telekineticActionCost
                        || stealthStartCost != other.stealthStartCost
                        || stealthCostPerSecond != other.stealthCostPerSecond
                        || dangerScanCost != other.dangerScanCost
                        || !chargerFuels.equals(other.chargerFuels);
                case OVERLOAD -> diff(naturalDecayPerSecond, other.naturalDecayPerSecond)
                        || diff(damageOverloadMultiplier, other.damageOverloadMultiplier)
                        || diff(outOfRangeDisconnectSeconds, other.outOfRangeDisconnectSeconds)
                        || diff(backlashCooldownSeconds, other.backlashCooldownSeconds);
                case ABILITIES -> diff(remotePullMaxRange, other.remotePullMaxRange)
                        || diff(telekineticWorkT1Range, other.telekineticWorkT1Range)
                        || diff(telekineticWorkT2Range, other.telekineticWorkT2Range)
                        || diff(telekineticWorkT3Range, other.telekineticWorkT3Range)
                        || diff(remoteInteractMaxRange, other.remoteInteractMaxRange)
                        || remoteInteractMaxBindings != other.remoteInteractMaxBindings
                        || diff(projectileTrackingMaxRange, other.projectileTrackingMaxRange)
                        || diff(projectileTrackingConeHalfAngle, other.projectileTrackingConeHalfAngle)
                        || diff(stealthMaxRange, other.stealthMaxRange)
                        || stealthCooldownTicks != other.stealthCooldownTicks
                        || diff(dangerScanRadius, other.dangerScanRadius)
                        || dangerScanCooldownTicks != other.dangerScanCooldownTicks;
                case CLIENT -> enableArHud != other.enableArHud
                        || diff(hudOpacity, other.hudOpacity)
                        || showCrosshairActionCards != other.showCrosshairActionCards
                        || showInventoryTerminalTabs != other.showInventoryTerminalTabs
                        || inventoryTerminalTabOffsetX != other.inventoryTerminalTabOffsetX
                        || inventoryTerminalTabOffsetY != other.inventoryTerminalTabOffsetY;
            };
        }

        public boolean isAnyDirty(DraftConfig other, boolean remote) {
            if (remote) {
                return isCategoryDirty(Category.CLIENT, other);
            }
            for (Category c : Category.values()) {
                if (isCategoryDirty(c, other)) {
                    return true;
                }
            }
            return false;
        }

        public void resetAll() {
            DraftConfig defaults = fromConfigs(NeuroLinkConfig.DEFAULTS, ClientConfig.DEFAULTS);
            copyGameplayFrom(defaults);
            resetClientOnly();
        }

        public void resetClientOnly() {
            ClientConfig c = ClientConfig.DEFAULTS;
            enableArHud = c.enableArHud();
            hudOpacity = c.hudOpacity();
            showCrosshairActionCards = c.showCrosshairActionCards();
            showInventoryTerminalTabs = c.showInventoryTerminalTabs();
            inventoryTerminalTabOffsetX = c.inventoryTerminalTabOffsetX();
            inventoryTerminalTabOffsetY = c.inventoryTerminalTabOffsetY();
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
            stealthStartCost = other.stealthStartCost;
            stealthCostPerSecond = other.stealthCostPerSecond;
            dangerScanCost = other.dangerScanCost;
            chargerFuels = new LinkedHashMap<>(other.chargerFuels);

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
            stealthMaxRange = other.stealthMaxRange;
            stealthCooldownTicks = other.stealthCooldownTicks;
            dangerScanRadius = other.dangerScanRadius;
            dangerScanCooldownTicks = other.dangerScanCooldownTicks;
        }

        public ClientConfig toClientConfig() {
            return new ClientConfig(
                    enableArHud,
                    hudOpacity,
                    showCrosshairActionCards,
                    showInventoryTerminalTabs,
                    inventoryTerminalTabOffsetX,
                    inventoryTerminalTabOffsetY
            );
        }

        public NeuroLinkConfig toConfig() {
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
                            projectionEnergyMultiplier,
                            stealthStartCost, stealthCostPerSecond,
                            dangerScanCost,
                            chargerFuels
                    ),
                    new OverloadConfig(
                            naturalDecayPerSecond, damageOverloadMultiplier,
                            outOfRangeDisconnectSeconds, backlashCooldownSeconds
                    ),
                    new AbilitiesConfig(
                            remotePullMaxRange,
                            telekineticWorkT1Range, telekineticWorkT2Range, telekineticWorkT3Range,
                            remoteInteractMaxRange, remoteInteractMaxBindings,
                            projectileTrackingMaxRange, projectileTrackingConeHalfAngle,
                            stealthMaxRange, stealthCooldownTicks,
                            dangerScanRadius, dangerScanCooldownTicks
                    ),
                    toClientConfig()
            );
        }
    }
}
