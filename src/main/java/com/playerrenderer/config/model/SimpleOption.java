package com.playerrenderer.config.model;

import com.playerrenderer.ModInfo;

import java.util.Objects;

/**
 * Simplest implementation of {@link ConfigOption} with no callbacks, and only checks for non-null values.
 */
public class SimpleOption<T> implements ConfigOption<T> {
    private final T defaultValue;
    private final String category;
    private final String id;
    private final String nameKey;
    private final String descriptionKey;
    private final Class<T> type;
    private T value;

    @SuppressWarnings("unchecked")
    public SimpleOption(String category, String id, T defaultValue) {
        this.category = Objects.requireNonNull(category);
        this.id = Objects.requireNonNull(id);
        String key = "config." + ModInfo.namespaceOf(id) + ".option." + ModInfo.pathOf(id);
        this.nameKey = key;
        this.descriptionKey = key + ".desc";
        this.value = this.defaultValue = Objects.requireNonNull(defaultValue);
        // An enum constant with a body is an anonymous subclass; the option's type is still the enum
        Class<?> cls = defaultValue.getClass();
        if (cls.isAnonymousClass() && cls.getSuperclass() != null && cls.getSuperclass().isEnum()) {
            cls = cls.getSuperclass();
        }
        this.type = (Class<T>) cls;
    }

    @Override
    public T validate(T oldValue, T newValue) {
        if (newValue == null) {
            ModInfo.LOGGER.warn("The new value for option {} is null, reset to the old value", this.getId());
            return oldValue;
        }
        return newValue;
    }

    @Override
    public boolean setValue(T newValue) {
        T validated = this.validate(this.value, newValue);
        if (!Objects.equals(validated, this.value)) {
            this.value = validated;
            return true;
        }
        return false;
    }

    @Override
    public T getValue() {
        return value;
    }

    @Override
    public T getDefaultValue() {
        return defaultValue;
    }

    @Override
    public String getCategory() {
        return category;
    }

    @Override
    public String getId() {
        return id;
    }

    @Override
    public String getNameKey() {
        return nameKey;
    }

    @Override
    public String getDescriptionKey() {
        return descriptionKey;
    }

    @Override
    public Class<T> getType() {
        return type;
    }

    @Override
    public String toString() {
        return id + "=" + value;
    }
}
