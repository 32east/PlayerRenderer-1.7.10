package com.playerrenderer.config.model;

import com.playerrenderer.ModInfo;

/**
 * Rejects values outside the range {@code [min, max]}.
 */
public class SimpleNumericOption<T extends Number & Comparable<T>> extends SimpleOption<T> implements RangedConfigOption<T> {
    private final T min;
    private final T max;

    public SimpleNumericOption(String category, String id, T defaultValue, T min, T max) {
        super(category, id, defaultValue);
        this.min = min;
        this.max = max;
        if (max.compareTo(min) < 0) {
            throw new IllegalArgumentException("The maximum value must be greater than the minimum value");
        }
        if (!withinRangeInclusive(defaultValue, min, max)) {
            throw new IllegalArgumentException("The default value must be in range [minValue] to [maxValue]");
        }
    }

    private static <T extends Number & Comparable<T>> boolean withinRangeInclusive(T value, T minValue, T maxValue) {
        return minValue.compareTo(value) <= 0 && maxValue.compareTo(value) >= 0;
    }

    @Override
    public T validate(T oldValue, T newValue) {
        T validated = super.validate(oldValue, newValue);
        if (validated instanceof Double && ((Double) validated).isNaN()) {
            ModInfo.LOGGER.warn("The new value for option {} is NaN, reset to the old value", this.getId());
            return oldValue;
        }
        if (!withinRangeInclusive(validated, min, max)) {
            ModInfo.LOGGER.warn("The new value {} for option {} is outside the range [{}, {}], reset to the old value",
                    validated, this.getId(), min, max);
            return oldValue;
        }
        return validated;
    }

    @Override
    public T getMax() {
        return max;
    }

    @Override
    public T getMin() {
        return min;
    }
}
