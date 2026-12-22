package com.neurolink.client.screen.config;

import com.neurolink.client.screen.config.ConfigOptionRows.BooleanRow;
import com.neurolink.client.screen.config.ConfigOptionRows.DoubleFieldRow;
import com.neurolink.client.screen.config.ConfigOptionRows.DoubleSliderRow;
import com.neurolink.client.screen.config.ConfigOptionRows.IntFieldRow;
import com.neurolink.client.screen.config.ConfigOptionRows.IntSliderRow;
import com.neurolink.client.screen.config.ConfigOptionRows.OptionRow;
import com.neurolink.config.NeuroLinkConfig;
import com.neurolink.config.NeuroLinkConfig.AbilitiesConfig;
import com.neurolink.config.NeuroLinkConfig.ClientConfig;
import com.neurolink.config.NeuroLinkConfig.EnergyConfig;
import com.neurolink.config.NeuroLinkConfig.InterfacesConfig;
import com.neurolink.config.NeuroLinkConfig.OverloadConfig;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Defines configuration categories, mutable draft state (preserving non-GUI maps such as chargerFuels),
 * and row-list construction for each NeuroLink configuration tab.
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

        public Text displayName() {
            return Text.translatable("config.neurolink.category." + key);
        }
    }

    private ConfigCategoryBuilder() {
    }

    public static List<OptionRow> buildRows(Category category, DraftConfig draft, Runnable onValidationChange) {
        List<OptionRow> rows = new ArrayList<>();
        switch (category) {
            case INTERFACES -> {
                addIntField(rows, "t1_max_energy", InterfacesConfig.MIN_ENERGY, InterfacesConfig.MAX_ENERGY,
                        () -> draft.t1MaxEnergy, v -> draft.t1MaxEnergy = v, onValidationChange);
                addIntField(rows, "t2_max_energy", InterfacesConfig.MIN_ENERGY, InterfacesConfig.MAX_ENERGY,
                        () -> draft.t2MaxEnergy, v -> draft.t2MaxEnergy = v, onValidationChange);
                addIntField(rows, "t3_max_energy", InterfacesConfig.MIN_ENERGY, InterfacesConfig.MAX_ENERGY,
                        () -> draft.t3MaxEnergy, v -> draft.t3MaxEnergy = v, onValidationChange);
                addIntField(rows, "t1_signal_radius", InterfacesConfig.MIN_RADIUS, InterfacesConfig.MAX_RADIUS,
                        () -> draft.t1SignalRadius, v -> draft.t1SignalRadius = v, onValidationChange);
                addIntField(rows, "t2_signal_radius", InterfacesConfig.MIN_RADIUS, InterfacesConfig.MAX_RADIUS,
                        () -> draft.t2SignalRadius, v -> draft.t2SignalRadius = v, onValidationChange);
                addIntField(rows, "t3_signal_radius", InterfacesConfig.MIN_RADIUS, InterfacesConfig.MAX_RADIUS,
                        () -> draft.t3SignalRadius, v -> draft.t3SignalRadius = v, onValidationChange);
                addIntField(rows, "charger_max_buffer", InterfacesConfig.MIN_ENERGY, InterfacesConfig.MAX_ENERGY,
                        () -> draft.chargerMaxBuffer, v -> draft.chargerMaxBuffer = v, onValidationChange);
                addIntField(rows, "charger_rate_per_tick", InterfacesConfig.MIN_CHARGER_RATE, InterfacesConfig.MAX_CHARGER_RATE,
                        () -> draft.chargerRatePerTick, v -> draft.chargerRatePerTick = v, onValidationChange);
            }
            case ENERGY -> {
                addDoubleSlider(rows, "energy_cost_multiplier", EnergyConfig.MIN_MULTIPLIER, EnergyConfig.MAX_MULTIPLIER, 0.1, "x",
                        () -> draft.energyCostMultiplier, v -> draft.energyCostMultiplier = v);
                addDoubleSlider(rows, "projection_energy_multiplier", EnergyConfig.MIN_MULTIPLIER, EnergyConfig.MAX_MULTIPLIER, 0.1, "x",
                        () -> draft.projectionEnergyMultiplier, v -> draft.projectionEnergyMultiplier = v);
                addIntField(rows, "remote_pull_cost", EnergyConfig.MIN_COST, EnergyConfig.MAX_COST,
                        () -> draft.remotePullCost, v -> draft.remotePullCost = v, onValidationChange);
                addIntField(rows, "remote_interact_cost", EnergyConfig.MIN_COST, EnergyConfig.MAX_COST,
                        () -> draft.remoteInteractCost, v -> draft.remoteInteractCost = v, onValidationChange);
                addIntField(rows, "projectile_tracking_cost", EnergyConfig.MIN_COST, EnergyConfig.MAX_COST,
                        () -> draft.projectileTrackingCost, v -> draft.projectileTrackingCost = v, onValidationChange);
                addIntField(rows, "telekinetic_hover_cost", EnergyConfig.MIN_COST, EnergyConfig.MAX_COST,
                        () -> draft.telekineticHoverCost, v -> draft.telekineticHoverCost = v, onValidationChange);
                addIntField(rows, "telekinetic_action_cost", EnergyConfig.MIN_COST, EnergyConfig.MAX_COST,
                        () -> draft.telekineticActionCost, v -> draft.telekineticActionCost = v, onValidationChange);
            }
            case OVERLOAD -> {
                addDoubleSlider(rows, "natural_decay_per_second", OverloadConfig.MIN_DECAY, OverloadConfig.MAX_DECAY, 0.1, "/s",
                        () -> draft.naturalDecayPerSecond, v -> draft.naturalDecayPerSecond = v);
                addDoubleSlider(rows, "damage_overload_multiplier", OverloadConfig.MIN_DAMAGE_MULT, OverloadConfig.MAX_DAMAGE_MULT, 0.25, "x",
                        () -> draft.damageOverloadMultiplier, v -> draft.damageOverloadMultiplier = v);
                addDoubleSlider(rows, "out_of_range_disconnect_seconds", OverloadConfig.MIN_OOR_SECONDS, OverloadConfig.MAX_OOR_SECONDS, 0.5, "s",
                        () -> draft.outOfRangeDisconnectSeconds, v -> draft.outOfRangeDisconnectSeconds = v);
                addDoubleSlider(rows, "backlash_cooldown_seconds", OverloadConfig.MIN_COOLDOWN_SECONDS, OverloadConfig.MAX_COOLDOWN_SECONDS, 1.0, "s",
                        () -> draft.backlashCooldownSeconds, v -> draft.backlashCooldownSeconds = v);
            }
            case ABILITIES -> {
                addDoubleField(rows, "remote_pull_max_range", AbilitiesConfig.MIN_RANGE, AbilitiesConfig.MAX_RANGE,
                        () -> draft.remotePullMaxRange, v -> draft.remotePullMaxRange = v, onValidationChange);
                addDoubleField(rows, "telekinetic_work_t1_range", AbilitiesConfig.MIN_RANGE, AbilitiesConfig.MAX_RANGE,
                        () -> draft.telekineticWorkT1Range, v -> draft.telekineticWorkT1Range = v, onValidationChange);
                addDoubleField(rows, "telekinetic_work_t2_range", AbilitiesConfig.MIN_RANGE, AbilitiesConfig.MAX_RANGE,
                        () -> draft.telekineticWorkT2Range, v -> draft.telekineticWorkT2Range = v, onValidationChange);
                addDoubleField(rows, "telekinetic_work_t3_range", AbilitiesConfig.MIN_RANGE, AbilitiesConfig.MAX_RANGE,
                        () -> draft.telekineticWorkT3Range, v -> draft.telekineticWorkT3Range = v, onValidationChange);
                addDoubleField(rows, "remote_interact_max_range", AbilitiesConfig.MIN_RANGE, AbilitiesConfig.MAX_RANGE,
                        () -> draft.remoteInteractMaxRange, v -> draft.remoteInteractMaxRange = v, onValidationChange);
                addIntSlider(rows, "remote_interact_max_bindings", AbilitiesConfig.MIN_BINDINGS, AbilitiesConfig.MAX_BINDINGS,
                        () -> draft.remoteInteractMaxBindings, v -> draft.remoteInteractMaxBindings = v);
                addDoubleField(rows, "projectile_tracking_max_range", AbilitiesConfig.MIN_TRACK_RANGE, AbilitiesConfig.MAX_TRACK_RANGE,
                        () -> draft.projectileTrackingMaxRange, v -> draft.projectileTrackingMaxRange = v, onValidationChange);
                addDoubleSlider(rows, "projectile_tracking_cone_half_angle", AbilitiesConfig.MIN_CONE_ANGLE, AbilitiesConfig.MAX_CONE_ANGLE, 1.0, "°",
                        () -> draft.projectileTrackingConeHalfAngle, v -> draft.projectileTrackingConeHalfAngle = v);
            }
            case CLIENT -> {
                addBooleanToggle(rows, "enable_ar_hud", () -> draft.enableArHud, v -> draft.enableArHud = v);
                addDoubleSlider(rows, "hud_opacity", ClientConfig.MIN_OPACITY, ClientConfig.MAX_OPACITY, 0.05, "",
                        () -> draft.hudOpacity, v -> draft.hudOpacity = v);
                addBooleanToggle(rows, "show_crosshair_action_cards",
                        () -> draft.showCrosshairActionCards, v -> draft.showCrosshairActionCards = v);
                addBooleanToggle(rows, "show_inventory_terminal_tabs",
                        () -> draft.showInventoryTerminalTabs, v -> draft.showInventoryTerminalTabs = v);
                addIntSlider(rows, "inventory_terminal_tab_offset_x",
                        ClientConfig.MIN_TAB_OFFSET_X, ClientConfig.MAX_TAB_OFFSET_X,
                        () -> draft.inventoryTerminalTabOffsetX, v -> draft.inventoryTerminalTabOffsetX = v);
                addIntSlider(rows, "inventory_terminal_tab_offset_y",
                        ClientConfig.MIN_TAB_OFFSET_Y, ClientConfig.MAX_TAB_OFFSET_Y,
                        () -> draft.inventoryTerminalTabOffsetY, v -> draft.inventoryTerminalTabOffsetY = v);
            }
        }
        return rows;
    }

    private static void addIntField(
            List<OptionRow> rows,
            String key,
            int min,
            int max,
            IntSupplier getter,
            IntConsumer setter,
            Runnable onValidationChange
    ) {
        Text label = Text.translatable("config.neurolink.option." + key);
        Text tip = Text.translatable("config.neurolink.tooltip." + key)
                .append("\n")
                .append(Text.translatable("config.neurolink.range_hint", min + " – " + max));
        rows.add(new IntFieldRow(label, tip, min, max, getter, setter, onValidationChange));
    }

    private static void addDoubleField(
            List<OptionRow> rows,
            String key,
            double min,
            double max,
            DoubleSupplier getter,
            DoubleConsumer setter,
            Runnable onValidationChange
    ) {
        Text label = Text.translatable("config.neurolink.option." + key);
        Text tip = Text.translatable("config.neurolink.tooltip." + key)
                .append("\n")
                .append(Text.translatable("config.neurolink.range_hint",
                        ConfigOptionRows.formatDouble(min) + " – " + ConfigOptionRows.formatDouble(max)));
        rows.add(new DoubleFieldRow(label, tip, min, max, getter, setter, onValidationChange));
    }

    private static void addDoubleSlider(
            List<OptionRow> rows,
            String key,
            double min,
            double max,
            double step,
            String unitSuffix,
            DoubleSupplier getter,
            DoubleConsumer setter
    ) {
        Text label = Text.translatable("config.neurolink.option." + key);
        Text tip = Text.translatable("config.neurolink.tooltip." + key);
        rows.add(new DoubleSliderRow(label, tip, min, max, step, unitSuffix, getter, setter));
    }

    private static void addIntSlider(
            List<OptionRow> rows,
            String key,
            int min,
            int max,
            IntSupplier getter,
            IntConsumer setter
    ) {
        Text label = Text.translatable("config.neurolink.option." + key);
        Text tip = Text.translatable("config.neurolink.tooltip." + key);
        rows.add(new IntSliderRow(label, tip, min, max, getter, setter));
    }

    private static void addBooleanToggle(
            List<OptionRow> rows,
            String key,
            BooleanSupplier getter,
            Consumer<Boolean> setter
    ) {
        Text label = Text.translatable("config.neurolink.option." + key);
        Text tip = Text.translatable("config.neurolink.tooltip." + key);
        rows.add(new BooleanRow(label, tip, getter, setter));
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

            d.enableArHud = clientCfg.enableArHud();
            d.hudOpacity = clientCfg.hudOpacity();
            d.showCrosshairActionCards = clientCfg.showCrosshairActionCards();
            d.showInventoryTerminalTabs = clientCfg.showInventoryTerminalTabs();
            d.inventoryTerminalTabOffsetX = clientCfg.inventoryTerminalTabOffsetX();
            d.inventoryTerminalTabOffsetY = clientCfg.inventoryTerminalTabOffsetY();
            return d;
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
                            projectileTrackingMaxRange, projectileTrackingConeHalfAngle
                    ),
                    toClientConfig()
            );
        }
    }
}
