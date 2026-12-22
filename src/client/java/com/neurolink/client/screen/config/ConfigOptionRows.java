package com.neurolink.client.screen.config;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Reusable row widget definitions for the NeuroLink configuration screen.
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

    public interface OptionRow {
        Text label();

        Text tooltip();

        ClickableWidget widget();

        default List<ClickableWidget> allWidgets() {
            return List.of(widget());
        }

        void attachWidgets(TextRenderer textRenderer, int controlX, int controlW, int initialY, boolean editable);

        void layout(int controlRight, int rowY, boolean visible, boolean editable);

        default boolean isValid() {
            return true;
        }

        default void tick() {
        }
    }

    public static final class IntFieldRow implements OptionRow {
        private final Text label;
        private final Text tooltip;
        private final int min;
        private final int max;
        private final IntSupplier getter;
        private final IntConsumer setter;
        private final Runnable onValidationChange;
        private TextFieldWidget field;
        private boolean valid = true;

        public IntFieldRow(
                Text label,
                Text tooltip,
                int min,
                int max,
                IntSupplier getter,
                IntConsumer setter,
                Runnable onValidationChange
        ) {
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
        public void attachWidgets(TextRenderer textRenderer, int controlX, int controlW, int initialY, boolean editable) {
            field = new TextFieldWidget(textRenderer, controlX, initialY + 2, controlW, 18, label);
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
        public void tick() {
            if (field != null && field.isVisible()) {
                field.tick();
            }
        }
    }

    public static final class DoubleFieldRow implements OptionRow {
        private final Text label;
        private final Text tooltip;
        private final double min;
        private final double max;
        private final DoubleSupplier getter;
        private final DoubleConsumer setter;
        private final Runnable onValidationChange;
        private TextFieldWidget field;
        private boolean valid = true;

        public DoubleFieldRow(
                Text label,
                Text tooltip,
                double min,
                double max,
                DoubleSupplier getter,
                DoubleConsumer setter,
                Runnable onValidationChange
        ) {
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
        public void attachWidgets(TextRenderer textRenderer, int controlX, int controlW, int initialY, boolean editable) {
            field = new TextFieldWidget(textRenderer, controlX, initialY + 2, controlW, 18, label);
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
        public void tick() {
            if (field != null && field.isVisible()) {
                field.tick();
            }
        }
    }

    public static final class DoubleSliderRow implements OptionRow {
        private final Text label;
        private final Text tooltip;
        private final double min;
        private final double max;
        private final double step;
        private final String unitSuffix;
        private final DoubleSupplier getter;
        private final DoubleConsumer setter;
        private SliderWidget slider;

        public DoubleSliderRow(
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
        public void attachWidgets(TextRenderer textRenderer, int controlX, int controlW, int initialY, boolean editable) {
            double norm = MathHelper.clamp((getter.getAsDouble() - min) / Math.max(1.0E-6, max - min), 0.0, 1.0);
            slider = new SliderWidget(controlX, initialY + 1, controlW, 20, Text.empty(), norm) {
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
        public void layout(int controlRight, int rowY, boolean visible, boolean editable) {
            slider.setX(controlRight - slider.getWidth());
            slider.setY(rowY + 1);
            slider.visible = visible;
            slider.active = visible && editable;
        }
    }

    public static final class IntSliderRow implements OptionRow {
        private final Text label;
        private final Text tooltip;
        private final int min;
        private final int max;
        private final IntSupplier getter;
        private final IntConsumer setter;
        private SliderWidget slider;

        public IntSliderRow(Text label, Text tooltip, int min, int max, IntSupplier getter, IntConsumer setter) {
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
        public void attachWidgets(TextRenderer textRenderer, int controlX, int controlW, int initialY, boolean editable) {
            double norm = MathHelper.clamp((getter.getAsInt() - min) / (double) Math.max(1, max - min), 0.0, 1.0);
            slider = new SliderWidget(controlX, initialY + 1, controlW, 20, Text.empty(), norm) {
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
        public void layout(int controlRight, int rowY, boolean visible, boolean editable) {
            slider.setX(controlRight - slider.getWidth());
            slider.setY(rowY + 1);
            slider.visible = visible;
            slider.active = visible && editable;
        }
    }

    public static final class BooleanRow implements OptionRow {
        private final Text label;
        private final Text tooltip;
        private final BooleanSupplier getter;
        private final Consumer<Boolean> setter;
        private CyclingButtonWidget<Boolean> toggle;

        public BooleanRow(Text label, Text tooltip, BooleanSupplier getter, Consumer<Boolean> setter) {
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
        public void attachWidgets(TextRenderer textRenderer, int controlX, int controlW, int initialY, boolean editable) {
            toggle = CyclingButtonWidget.onOffBuilder(getter.getAsBoolean())
                    .omitKeyText()
                    .build(controlX, initialY + 1, controlW, 20, label, (btn, val) -> setter.accept(val));
            toggle.setTooltip(Tooltip.of(tooltip));
            toggle.active = editable;
        }

        @Override
        public void layout(int controlRight, int rowY, boolean visible, boolean editable) {
            toggle.setX(controlRight - toggle.getWidth());
            toggle.setY(rowY + 1);
            toggle.visible = visible;
            toggle.active = visible && editable;
        }
    }
}
