package com.playerrenderer.config.model;

import java.util.Objects;

/**
 * One configurable value.
 *
 * <p>Categories and ids are plain {@code namespace:path} strings rather than Minecraft types, so the whole config
 * model can be exercised by unit tests without a game.</p>
 */
@SuppressWarnings({"BooleanMethodIsAlwaysInverted", "UnusedReturnValue"})
public interface ConfigOption<T> {
    T getDefaultValue();

    /**
     * An invalid {@code newValue} is logged as a warning.
     *
     * @return a valid new value
     */
    T validate(T oldValue, T newValue);

    /**
     * @return if the value is changed
     */
    boolean setValue(T newValue);

    default boolean isValueDefault() {
        return Objects.equals(this.getValue(), this.getDefaultValue());
    }

    T getValue();

    String getCategory();

    String getId();

    /** Translation key of the option's label. */
    String getNameKey();

    /** Translation key of the option's tooltip. */
    String getDescriptionKey();

    Class<T> getType();
}
