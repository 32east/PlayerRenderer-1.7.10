package com.playerrenderer.config.gui;

import com.playerrenderer.ModInfo;
import com.playerrenderer.config.gui.widget.ConfigButton;
import com.playerrenderer.config.gui.widget.ConfigList;
import com.playerrenderer.config.gui.widget.ConfigSlider;
import com.playerrenderer.config.gui.widget.ConfigTextField;
import com.playerrenderer.config.gui.widget.Label;
import com.playerrenderer.config.gui.widget.Widget;
import com.playerrenderer.config.model.ConfigOption;
import com.playerrenderer.config.model.RangedConfigOption;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Builds the row for an option: a label, the widget that edits it, and a reset button. The widget depends on the
 * option's type, as in the 1.21 version: on/off button, cycling button, slider, or text field.
 */
public final class ConfigWidgetRegistry {
    public static final int RESET_BUTTON_WIDTH = 50;
    public static final int WIDGET_WIDTH = 150;
    public static final int WIDGET_HEIGHT = 20;
    private static final String ON_LANGKEY = "config." + ModInfo.MOD_ID + ".on";
    private static final String OFF_LANGKEY = "config." + ModInfo.MOD_ID + ".off";
    private static final String RESET_LANGKEY = "config." + ModInfo.MOD_ID + ".reset";

    private ConfigWidgetRegistry() {
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static ConfigList.Entry getConfigEntry(ConfigOption<?> option) {
        Class<?> type = option.getType();
        if (type == Boolean.class) return getOnOffButton((ConfigOption<Boolean>) option);
        if (type.isEnum()) return getEnumCycleButton((ConfigOption) option);
        if (type == Double.class && option instanceof RangedConfigOption) return getDoubleSlider((RangedConfigOption<Double>) option);
        if (type == Integer.class && option instanceof RangedConfigOption) return getIntegerSlider((RangedConfigOption<Integer>) option);
        if (type == String.class) return getStringField((ConfigOption<String>) option);
        return null;
    }

    private static <T> ConfigButton getResetButton(ConfigOption<T> option, ConfigValueUpdater<T> setter) {
        ConfigButton reset = new ConfigButton(RESET_BUTTON_WIDTH, WIDGET_HEIGHT, I18n.format(RESET_LANGKEY),
                self -> setter.setValue(option.getDefaultValue()));
        reset.active = !option.isValueDefault();
        return reset;
    }

    private static ConfigList.Entry getStringField(ConfigOption<String> option) {
        ConfigValueUpdater<String> setter = new ConfigValueUpdater<>();
        ConfigTextField field = new ConfigTextField(WIDGET_WIDTH, WIDGET_HEIGHT);
        field.setValue(option.getValue());
        field.setResponder(setter::setValue);
        ConfigButton reset = getResetButton(option, setter);
        setter.setUpdateHandler(val -> {
            option.setValue(val);
            field.setValue(option.getValue());
            reset.active = !option.isValueDefault();
        });
        return new ConfigEntry(option, field, reset);
    }

    private static ConfigList.Entry getDoubleSlider(RangedConfigOption<Double> option) {
        ConfigValueUpdater<Double> setter = new ConfigValueUpdater<>();
        final double min = option.getMin(), max = option.getMax();
        ConfigSlider slider = new ConfigSlider(WIDGET_WIDTH, WIDGET_HEIGHT,
                (option.getValue() - min) / (max - min),
                val -> setter.setValue(Math.max(min, Math.min(max, min + val * (max - min)))),
                val -> String.format(Locale.ROOT, "%.2f", option.getValue()));
        ConfigButton reset = getResetButton(option, setter);
        setter.setUpdateHandler(val -> {
            option.setValue(val);
            slider.setValueNoEvent((option.getValue() - min) / (max - min));
            reset.active = !option.isValueDefault();
        });
        return new ConfigEntry(option, slider, reset);
    }

    private static ConfigList.Entry getIntegerSlider(RangedConfigOption<Integer> option) {
        ConfigValueUpdater<Integer> setter = new ConfigValueUpdater<>();
        final int min = option.getMin();
        final double steps = option.getMax() - option.getMin();
        ConfigSlider slider = new ConfigSlider(WIDGET_WIDTH, WIDGET_HEIGHT,
                (option.getValue() - min) / steps,
                val -> setter.setValue((int) Math.round(val * steps) + min),
                val -> Integer.toString(option.getValue()));
        ConfigButton reset = getResetButton(option, setter);
        setter.setUpdateHandler(val -> {
            option.setValue(val);
            slider.setValueNoEvent((option.getValue() - min) / steps);
            reset.active = !option.isValueDefault();
        });
        return new ConfigEntry(option, slider, reset);
    }

    private static ConfigList.Entry getOnOffButton(ConfigOption<Boolean> option) {
        ConfigValueUpdater<Boolean> setter = new ConfigValueUpdater<>();
        ConfigButton button = new ConfigButton(WIDGET_WIDTH, WIDGET_HEIGHT,
                I18n.format(option.getValue() ? ON_LANGKEY : OFF_LANGKEY),
                self -> setter.setValue(!option.getValue()));
        ConfigButton reset = getResetButton(option, setter);
        setter.setUpdateHandler(val -> {
            option.setValue(val);
            button.message = I18n.format(option.getValue() ? ON_LANGKEY : OFF_LANGKEY);
            reset.active = !option.isValueDefault();
        });
        return new ConfigEntry(option, button, reset);
    }

    /** Translation key of an enum constant, e.g. {@code config.<mod>.enum.RotationMode.LOCK}. */
    public static String enumKey(Enum<?> value) {
        return "config." + ModInfo.MOD_ID + ".enum." + value.getDeclaringClass().getSimpleName() + "." + value.name();
    }

    private static <T extends Enum<T>> ConfigList.Entry getEnumCycleButton(ConfigOption<T> option) {
        ConfigValueUpdater<T> setter = new ConfigValueUpdater<>();
        T[] values = option.getType().getEnumConstants();
        ConfigButton button = new ConfigButton(WIDGET_WIDTH, WIDGET_HEIGHT,
                I18n.format(enumKey(option.getValue())),
                self -> setter.setValue(values[(option.getValue().ordinal() + 1) % values.length]));
        ConfigButton reset = getResetButton(option, setter);
        setter.setUpdateHandler(val -> {
            option.setValue(val);
            button.message = I18n.format(enumKey(option.getValue()));
            reset.active = !option.isValueDefault();
        });
        return new ConfigEntry(option, button, reset);
    }

    /**
     * Mediates between widgets and options, so a widget updated from an option's change does not fire back.
     */
    static class ConfigValueUpdater<T> {
        private Consumer<T> updateHandler = null;
        private boolean preventUpdates = false;

        public void setUpdateHandler(Consumer<T> updateHandler) {
            this.updateHandler = updateHandler;
        }

        public void setValue(T newValue) {
            if (this.preventUpdates || this.updateHandler == null) return;
            this.preventUpdates = true;
            try {
                this.updateHandler.accept(newValue);
            } finally {
                this.preventUpdates = false;
            }
        }
    }

    /** Label on the left; the editing widget and the reset button on the right. */
    public static class ConfigEntry extends ConfigList.Entry {
        private static final int LABEL_Y_OFFSET = 7;
        private static final int GAP_WIDTH = 10;

        public final ConfigOption<?> option;
        public final Label label;
        public final Widget widget;
        public final ConfigButton reset;
        private final List<Widget> children;

        ConfigEntry(ConfigOption<?> option, Widget widget, ConfigButton reset) {
            this.option = option;
            this.label = new Label(I18n.format(option.getNameKey()), Minecraft.getMinecraft().fontRenderer);
            this.label.tooltipKey = option.getDescriptionKey();
            this.widget = widget;
            this.reset = reset;
            this.children = Arrays.asList(widget, reset);
        }

        @Override
        public List<Widget> children() {
            return children;
        }

        @Override
        public List<Widget> tooltipWidgets() {
            return Collections.<Widget>singletonList(label);
        }

        @Override
        public void render(Minecraft mc, int index, int y, int x, int entryWidth, int entryHeight,
                           int mouseX, int mouseY, boolean hovered, float partialTicks) {
            label.setPosition(x, y + LABEL_Y_OFFSET);
            reset.setPosition(x + entryWidth - reset.width, y);
            widget.setPosition(x + entryWidth - reset.width - widget.width - GAP_WIDTH, y);
            widget.draw(mc, mouseX, mouseY, partialTicks);
            reset.draw(mc, mouseX, mouseY, partialTicks);
            label.draw(mc, mouseX, mouseY, partialTicks);
        }
    }
}
