package com.neurolink.client.screen.config;

import com.neurolink.config.ConfigFormRules;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * Reusable row widget definitions for the NeuroLink configuration screen,
 * including section headers, unit-formatted sliders, tick-to-second controls,
 * sub-screen action buttons, and per-row reset support.
 */
public final class ConfigOptionRows {
    private ConfigOptionRows() {
    }

    public static String formatDouble(double value) {
        if (Math.abs(value - Math.round(value)) < 1.0E-5) {
            return String.format(Locale.ROOT, "%.1f", value);
        }
        String formatted = String.format(Locale.ROOT, "%.2f", value);
        if (formatted.endsWith("0")) {
            formatted = formatted.substring(0, formatted.length() - 1);
        }
        return formatted;
    }

    public static String formatPercent(double ratio) {
        return Math.round(ratio * 100.0) + "%";
    }

    public interface OptionRow {
        Component label();

        Component tooltip();

        default @Nullable AbstractWidget widget() {
            return null;
        }

        default List<AbstractWidget> allWidgets() {
            AbstractWidget w = widget();
            return w != null ? List.of(w) : List.of();
        }

        default void attachWidgets(Font textRenderer, int controlX, int controlW, int initialY, boolean editable) {
        }

        default void layout(int controlRight, int rowY, boolean visible, boolean editable) {
        }

        default boolean isHeader() {
            return false;
        }

        default boolean isValid() {
            return true;
        }

        default boolean isModified() {
            return false;
        }

        default boolean supportsReset() {
            return false;
        }

        default void resetToDefault() {
        }

        default void tick() {
        }
    }

    public static final class SectionHeaderRow implements OptionRow {
        private final Component title;

        public SectionHeaderRow(Component title) {
            this.title = title;
        }

        @Override
        public Component label() {
            return title;
        }

        @Override
        public Component tooltip() {
            return Component.empty();
        }

        @Override
        public boolean isHeader() {
            return true;
        }
    }

    public static final class ActionButtonRow implements OptionRow {
        private final Component label;
        private final Component tooltip;
        private final Supplier<Component> buttonLabelSupplier;
        private final Runnable onPress;
        private final BooleanSupplier modifiedSupplier;
        private final Runnable resetAction;
        private Button button;

        public ActionButtonRow(
                Component label,
                Component tooltip,
                Supplier<Component> buttonLabelSupplier,
                Runnable onPress,
                BooleanSupplier modifiedSupplier,
                Runnable resetAction
        ) {
            this.label = label;
            this.tooltip = tooltip;
            this.buttonLabelSupplier = buttonLabelSupplier;
            this.onPress = onPress;
            this.modifiedSupplier = modifiedSupplier;
            this.resetAction = resetAction;
        }

        @Override
        public Component label() {
            return label;
        }

        @Override
        public Component tooltip() {
            return tooltip;
        }

        @Override
        public AbstractWidget widget() {
            return button;
        }

        @Override
        public void attachWidgets(Font textRenderer, int controlX, int controlW, int initialY, boolean editable) {
            button = Button.builder(buttonLabelSupplier.get(), btn -> onPress.run())
                    .bounds(controlX, initialY + 1, controlW, 20)
                    .build();
            button.setTooltip(Tooltip.create(tooltip));
            button.active = true; // Sub-screen remains accessible for read-only browsing in multiplayer
        }

        @Override
        public void layout(int controlRight, int rowY, boolean visible, boolean editable) {
            button.setX(controlRight - button.getWidth());
            button.setY(rowY + 1);
            button.visible = visible;
            button.active = visible;
            button.setMessage(buttonLabelSupplier.get());
        }

        @Override
        public boolean supportsReset() {
            return true;
        }

        @Override
        public boolean isModified() {
            return modifiedSupplier.getAsBoolean();
        }

        @Override
        public void resetToDefault() {
            resetAction.run();
            if (button != null) {
                button.setMessage(buttonLabelSupplier.get());
            }
        }
    }

    public static final class IntFieldRow implements OptionRow {
        private final Component label;
        private final Component tooltip;
        private final int min;
        private final int max;
        private final int defaultValue;
        private final IntSupplier getter;
        private final IntConsumer setter;
        private final Runnable onStateChange;
        private EditBox field;
        private boolean valid = true;
        private boolean suppressingChange = false;

        public IntFieldRow(
                Component label,
                Component tooltip,
                int min,
                int max,
                int defaultValue,
                IntSupplier getter,
                IntConsumer setter,
                Runnable onStateChange
        ) {
            this.label = label;
            this.tooltip = tooltip;
            this.min = min;
            this.max = max;
            this.defaultValue = defaultValue;
            this.getter = getter;
            this.setter = setter;
            this.onStateChange = onStateChange;
        }

        @Override
        public Component label() {
            return label;
        }

        @Override
        public Component tooltip() {
            return tooltip;
        }

        @Override
        public AbstractWidget widget() {
            return field;
        }

        @Override
        public void attachWidgets(Font textRenderer, int controlX, int controlW, int initialY, boolean editable) {
            field = new EditBox(textRenderer, controlX, initialY + 2, controlW, 18, label);
            field.setMaxLength(10);
            suppressingChange = true;
            field.setValue(Integer.toString(getter.getAsInt()));
            suppressingChange = false;
            field.setTextColorUneditable(ConfigUiDraw.COLOR_TEXT_MUTED);
            field.setTextColor(ConfigUiDraw.COLOR_TEXT_MAIN);
            field.setEditable(editable);
            field.setTooltip(Tooltip.create(tooltip));
            field.setResponder(text -> {
                try {
                    int parsed = Integer.parseInt(text.trim());
                    if (parsed < min || parsed > max) {
                        valid = false;
                        field.setTextColor(ConfigUiDraw.COLOR_RED);
                    } else {
                        valid = true;
                        field.setTextColor(ConfigUiDraw.COLOR_TEXT_MAIN);
                        setter.accept(parsed);
                    }
                } catch (NumberFormatException ex) {
                    valid = false;
                    field.setTextColor(ConfigUiDraw.COLOR_RED);
                }
                if (!suppressingChange) {
                    onStateChange.run();
                }
            });
        }

        @Override
        public void layout(int controlRight, int rowY, boolean visible, boolean editable) {
            field.setX(controlRight - field.getWidth());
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
        public boolean supportsReset() {
            return true;
        }

        @Override
        public boolean isModified() {
            return !valid || getter.getAsInt() != defaultValue;
        }

        @Override
        public void resetToDefault() {
            setter.accept(defaultValue);
            valid = true;
            if (field != null) {
                suppressingChange = true;
                field.setValue(Integer.toString(defaultValue));
                field.setTextColor(ConfigUiDraw.COLOR_TEXT_MAIN);
                suppressingChange = false;
            }
            onStateChange.run();
        }

        @Override
        public void tick() {
            if (field != null && field.isVisible()) {
                field.tick();
            }
        }
    }

    public static final class DoubleFieldRow implements OptionRow {
        private final Component label;
        private final Component tooltip;
        private final double min;
        private final double max;
        private final double defaultValue;
        private final DoubleSupplier getter;
        private final DoubleConsumer setter;
        private final Runnable onStateChange;
        private EditBox field;
        private boolean valid = true;
        private boolean suppressingChange = false;

        public DoubleFieldRow(
                Component label,
                Component tooltip,
                double min,
                double max,
                double defaultValue,
                DoubleSupplier getter,
                DoubleConsumer setter,
                Runnable onStateChange
        ) {
            this.label = label;
            this.tooltip = tooltip;
            this.min = min;
            this.max = max;
            this.defaultValue = defaultValue;
            this.getter = getter;
            this.setter = setter;
            this.onStateChange = onStateChange;
        }

        @Override
        public Component label() {
            return label;
        }

        @Override
        public Component tooltip() {
            return tooltip;
        }

        @Override
        public AbstractWidget widget() {
            return field;
        }

        @Override
        public void attachWidgets(Font textRenderer, int controlX, int controlW, int initialY, boolean editable) {
            field = new EditBox(textRenderer, controlX, initialY + 2, controlW, 18, label);
            field.setMaxLength(12);
            suppressingChange = true;
            field.setValue(formatDouble(getter.getAsDouble()));
            suppressingChange = false;
            field.setTextColorUneditable(ConfigUiDraw.COLOR_TEXT_MUTED);
            field.setTextColor(ConfigUiDraw.COLOR_TEXT_MAIN);
            field.setEditable(editable);
            field.setTooltip(Tooltip.create(tooltip));
            field.setResponder(text -> {
                try {
                    double parsed = Double.parseDouble(text.trim());
                    if (!Double.isFinite(parsed) || parsed < min || parsed > max) {
                        valid = false;
                        field.setTextColor(ConfigUiDraw.COLOR_RED);
                    } else {
                        valid = true;
                        field.setTextColor(ConfigUiDraw.COLOR_TEXT_MAIN);
                        setter.accept(parsed);
                    }
                } catch (NumberFormatException ex) {
                    valid = false;
                    field.setTextColor(ConfigUiDraw.COLOR_RED);
                }
                if (!suppressingChange) {
                    onStateChange.run();
                }
            });
        }

        @Override
        public void layout(int controlRight, int rowY, boolean visible, boolean editable) {
            field.setX(controlRight - field.getWidth());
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
        public boolean supportsReset() {
            return true;
        }

        @Override
        public boolean isModified() {
            return !valid || Math.abs(getter.getAsDouble() - defaultValue) > 1.0E-5;
        }

        @Override
        public void resetToDefault() {
            setter.accept(defaultValue);
            valid = true;
            if (field != null) {
                suppressingChange = true;
                field.setValue(formatDouble(defaultValue));
                field.setTextColor(ConfigUiDraw.COLOR_TEXT_MAIN);
                suppressingChange = false;
            }
            onStateChange.run();
        }

        @Override
        public void tick() {
            if (field != null && field.isVisible()) {
                field.tick();
            }
        }
    }

    public static final class DoubleSliderRow implements OptionRow {
        private final Component label;
        private final Component tooltip;
        private final double min;
        private final double max;
        private final double step;
        private final double defaultValue;
        private final DoubleFunction<String> formatter;
        private final DoubleSupplier getter;
        private final DoubleConsumer setter;
        private final Runnable onStateChange;
        private ValueSlider slider;

        public DoubleSliderRow(
                Component label,
                Component tooltip,
                double min,
                double max,
                double step,
                double defaultValue,
                DoubleFunction<String> formatter,
                DoubleSupplier getter,
                DoubleConsumer setter,
                Runnable onStateChange
        ) {
            this.label = label;
            this.tooltip = tooltip;
            this.min = min;
            this.max = max;
            this.step = step;
            this.defaultValue = defaultValue;
            this.formatter = formatter;
            this.getter = getter;
            this.setter = setter;
            this.onStateChange = onStateChange;
        }

        @Override
        public Component label() {
            return label;
        }

        @Override
        public Component tooltip() {
            return tooltip;
        }

        @Override
        public AbstractWidget widget() {
            return slider;
        }

        @Override
        public void attachWidgets(Font textRenderer, int controlX, int controlW, int initialY, boolean editable) {
            double norm = Mth.clamp((getter.getAsDouble() - min) / Math.max(1.0E-6, max - min), 0.0, 1.0);
            slider = new ValueSlider(controlX, initialY + 1, controlW, 20, norm, getter.getAsDouble());
            slider.setTooltip(Tooltip.create(tooltip));
            slider.active = editable;
        }

        @Override
        public void layout(int controlRight, int rowY, boolean visible, boolean editable) {
            slider.setX(controlRight - slider.getWidth());
            slider.setY(rowY + 1);
            slider.visible = visible;
            slider.active = visible && editable;
        }

        @Override
        public boolean supportsReset() {
            return true;
        }

        @Override
        public boolean isModified() {
            return Math.abs(getter.getAsDouble() - defaultValue) > 1.0E-5;
        }

        @Override
        public void resetToDefault() {
            setter.accept(defaultValue);
            if (slider != null) {
                double norm = Mth.clamp((defaultValue - min) / Math.max(1.0E-6, max - min), 0.0, 1.0);
                slider.setRawProgress(norm, defaultValue);
            }
            onStateChange.run();
        }

        private final class ValueSlider extends AbstractSliderButton {
            private double displayedValue;
            private boolean exactInitial;

            ValueSlider(int x, int y, int width, int height, double norm, double initialValue) {
                super(x, y, width, height, Component.empty(), norm);
                this.displayedValue = initialValue;
                this.exactInitial = true;
                updateMessage();
            }

            void setRawProgress(double norm, double value) {
                this.value = norm;
                this.displayedValue = value;
                this.exactInitial = true;
                updateMessage();
            }

            private double snapValue() {
                double raw = min + this.value * (max - min);
                return ConfigFormRules.snapToStep(raw, min, max, step);
            }

            @Override
            protected void updateMessage() {
                double val = exactInitial ? displayedValue : snapValue();
                setMessage(Component.literal(formatter.apply(val)));
            }

            @Override
            protected void applyValue() {
                exactInitial = false;
                displayedValue = snapValue();
                setter.accept(displayedValue);
                onStateChange.run();
            }
        }
    }

    public static final class TicksSecondsSliderRow implements OptionRow {
        private final Component label;
        private final Component baseTooltip;
        private final int minTicks;
        private final int maxTicks;
        private final int defaultTicks;
        private final double stepSeconds;
        private final IntSupplier getter;
        private final IntConsumer setter;
        private final Runnable onStateChange;
        private TickSlider slider;

        public TicksSecondsSliderRow(
                Component label,
                Component baseTooltip,
                int minTicks,
                int maxTicks,
                int defaultTicks,
                double stepSeconds,
                IntSupplier getter,
                IntConsumer setter,
                Runnable onStateChange
        ) {
            this.label = label;
            this.baseTooltip = baseTooltip;
            this.minTicks = minTicks;
            this.maxTicks = maxTicks;
            this.defaultTicks = defaultTicks;
            this.stepSeconds = stepSeconds;
            this.getter = getter;
            this.setter = setter;
            this.onStateChange = onStateChange;
        }

        private Component buildTooltip(int currentTicks) {
            return baseTooltip.copy()
                    .append("\n")
                    .append(Component.translatable("config.neurolink.ticks_hint", currentTicks));
        }

        @Override
        public Component label() {
            return label;
        }

        @Override
        public Component tooltip() {
            return buildTooltip(getter.getAsInt());
        }

        @Override
        public AbstractWidget widget() {
            return slider;
        }

        @Override
        public void attachWidgets(Font textRenderer, int controlX, int controlW, int initialY, boolean editable) {
            int initialTicks = getter.getAsInt();
            double norm = Mth.clamp((initialTicks - minTicks) / (double) Math.max(1, maxTicks - minTicks), 0.0, 1.0);
            slider = new TickSlider(controlX, initialY + 1, controlW, 20, norm, initialTicks);
            slider.setTooltip(Tooltip.create(buildTooltip(initialTicks)));
            slider.active = editable;
        }

        @Override
        public void layout(int controlRight, int rowY, boolean visible, boolean editable) {
            slider.setX(controlRight - slider.getWidth());
            slider.setY(rowY + 1);
            slider.visible = visible;
            slider.active = visible && editable;
        }

        @Override
        public boolean supportsReset() {
            return true;
        }

        @Override
        public boolean isModified() {
            return getter.getAsInt() != defaultTicks;
        }

        @Override
        public void resetToDefault() {
            setter.accept(defaultTicks);
            if (slider != null) {
                double norm = Mth.clamp((defaultTicks - minTicks) / (double) Math.max(1, maxTicks - minTicks), 0.0, 1.0);
                slider.setTicksProgress(norm, defaultTicks);
                slider.setTooltip(Tooltip.create(buildTooltip(defaultTicks)));
            }
            onStateChange.run();
        }

        private final class TickSlider extends AbstractSliderButton {
            private int displayedTicks;
            private boolean preserveInitial;

            TickSlider(int x, int y, int width, int height, double norm, int initialTicks) {
                super(x, y, width, height, Component.empty(), norm);
                this.displayedTicks = initialTicks;
                this.preserveInitial = true;
                updateMessage();
            }

            void setTicksProgress(double norm, int ticks) {
                this.value = norm;
                this.displayedTicks = ticks;
                this.preserveInitial = true;
                updateMessage();
            }

            private int computeSnappedTicks() {
                double minSec = ConfigFormRules.ticksToSeconds(minTicks);
                double maxSec = ConfigFormRules.ticksToSeconds(maxTicks);
                double rawSec = minSec + this.value * (maxSec - minSec);
                double snappedSec = ConfigFormRules.snapToStep(rawSec, minSec, maxSec, stepSeconds);
                return ConfigFormRules.secondsToTicks(snappedSec, minTicks, maxTicks);
            }

            @Override
            protected void updateMessage() {
                int ticks = preserveInitial ? displayedTicks : computeSnappedTicks();
                setMessage(Component.literal(formatDouble(ConfigFormRules.ticksToSeconds(ticks)) + "s"));
            }

            @Override
            protected void applyValue() {
                preserveInitial = false;
                displayedTicks = computeSnappedTicks();
                setter.accept(displayedTicks);
                setTooltip(Tooltip.create(buildTooltip(displayedTicks)));
                onStateChange.run();
            }
        }
    }

    public static final class IntSliderRow implements OptionRow {
        private final Component label;
        private final Component tooltip;
        private final int min;
        private final int max;
        private final int defaultValue;
        private final String unitSuffix;
        private final IntSupplier getter;
        private final IntConsumer setter;
        private final Runnable onStateChange;
        private IntSlider slider;

        public IntSliderRow(
                Component label,
                Component tooltip,
                int min,
                int max,
                int defaultValue,
                String unitSuffix,
                IntSupplier getter,
                IntConsumer setter,
                Runnable onStateChange
        ) {
            this.label = label;
            this.tooltip = tooltip;
            this.min = min;
            this.max = max;
            this.defaultValue = defaultValue;
            this.unitSuffix = unitSuffix;
            this.getter = getter;
            this.setter = setter;
            this.onStateChange = onStateChange;
        }

        @Override
        public Component label() {
            return label;
        }

        @Override
        public Component tooltip() {
            return tooltip;
        }

        @Override
        public AbstractWidget widget() {
            return slider;
        }

        @Override
        public void attachWidgets(Font textRenderer, int controlX, int controlW, int initialY, boolean editable) {
            double norm = Mth.clamp((getter.getAsInt() - min) / (double) Math.max(1, max - min), 0.0, 1.0);
            slider = new IntSlider(controlX, initialY + 1, controlW, 20, norm);
            slider.setTooltip(Tooltip.create(tooltip));
            slider.active = editable;
        }

        @Override
        public void layout(int controlRight, int rowY, boolean visible, boolean editable) {
            slider.setX(controlRight - slider.getWidth());
            slider.setY(rowY + 1);
            slider.visible = visible;
            slider.active = visible && editable;
        }

        @Override
        public boolean supportsReset() {
            return true;
        }

        @Override
        public boolean isModified() {
            return getter.getAsInt() != defaultValue;
        }

        @Override
        public void resetToDefault() {
            setter.accept(defaultValue);
            if (slider != null) {
                double norm = Mth.clamp((defaultValue - min) / (double) Math.max(1, max - min), 0.0, 1.0);
                slider.setRawProgress(norm);
            }
            onStateChange.run();
        }

        private final class IntSlider extends AbstractSliderButton {
            IntSlider(int x, int y, int width, int height, double norm) {
                super(x, y, width, height, Component.empty(), norm);
                updateMessage();
            }

            void setRawProgress(double norm) {
                this.value = norm;
                updateMessage();
            }

            private int snapValue() {
                int snapped = (int) Math.round(min + this.value * (max - min));
                return Mth.clamp(snapped, min, max);
            }

            @Override
            protected void updateMessage() {
                setMessage(Component.literal(snapValue() + unitSuffix));
            }

            @Override
            protected void applyValue() {
                setter.accept(snapValue());
                onStateChange.run();
            }
        }
    }

    public static final class BooleanRow implements OptionRow {
        private final Component label;
        private final Component tooltip;
        private final boolean defaultValue;
        private final BooleanSupplier getter;
        private final Consumer<Boolean> setter;
        private final Runnable onStateChange;
        private CycleButton<Boolean> toggle;

        public BooleanRow(
                Component label,
                Component tooltip,
                boolean defaultValue,
                BooleanSupplier getter,
                Consumer<Boolean> setter,
                Runnable onStateChange
        ) {
            this.label = label;
            this.tooltip = tooltip;
            this.defaultValue = defaultValue;
            this.getter = getter;
            this.setter = setter;
            this.onStateChange = onStateChange;
        }

        @Override
        public Component label() {
            return label;
        }

        @Override
        public Component tooltip() {
            return tooltip;
        }

        @Override
        public AbstractWidget widget() {
            return toggle;
        }

        @Override
        public void attachWidgets(Font textRenderer, int controlX, int controlW, int initialY, boolean editable) {
            toggle = CycleButton.onOffBuilder(getter.getAsBoolean())
                    .displayOnlyValue()
                    .create(controlX, initialY + 1, controlW, 20, label, (btn, val) -> {
                        setter.accept(val);
                        onStateChange.run();
                    });
            toggle.setTooltip(Tooltip.create(tooltip));
            toggle.active = editable;
        }

        @Override
        public void layout(int controlRight, int rowY, boolean visible, boolean editable) {
            toggle.setX(controlRight - toggle.getWidth());
            toggle.setY(rowY + 1);
            toggle.visible = visible;
            toggle.active = visible && editable;
        }

        @Override
        public boolean supportsReset() {
            return true;
        }

        @Override
        public boolean isModified() {
            return getter.getAsBoolean() != defaultValue;
        }

        @Override
        public void resetToDefault() {
            setter.accept(defaultValue);
            if (toggle != null) {
                toggle.setValue(defaultValue);
            }
            onStateChange.run();
        }
    }
}
