package com.playerrenderer.config.persistence;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.playerrenderer.ModInfo;
import com.playerrenderer.config.model.ConfigOption;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The same JSON layout as the 1.21 version: {@code {"<category id>": {"<option id>": value, ...}, ...}}.
 *
 * <p>Two things differ on purpose. Loading skips what it does not understand (an unknown key, a value of the wrong
 * type) instead of giving up on the rest of the file, so a renamed or dropped option costs one setting, not all of
 * them. Saving goes through a temporary file and a rename, so a crash mid-write cannot leave half a file behind.</p>
 */
public class GsonConfigPersistence implements ConfigPersistence {
    private final Path path;
    private final Gson gson;

    public GsonConfigPersistence(Path path) {
        this.path = path;
        this.gson = new GsonBuilder().setPrettyPrinting().create();
    }

    private static Map<String, Map<String, ConfigOption<?>>> categorize(List<? extends ConfigOption<?>> options) {
        Map<String, Map<String, ConfigOption<?>>> categories = new LinkedHashMap<>();
        for (ConfigOption<?> option : options) {
            Map<String, ConfigOption<?>> category = categories.get(option.getCategory());
            if (category == null) {
                category = new LinkedHashMap<>();
                categories.put(option.getCategory(), category);
            }
            category.put(option.getId(), option);
        }
        return categories;
    }

    private static JsonElement toJson(ConfigOption<?> option) {
        Object value = option.getValue();
        if (value instanceof Boolean) return new JsonPrimitive((Boolean) value);
        if (value instanceof Number) return new JsonPrimitive((Number) value);
        if (value instanceof Enum) return new JsonPrimitive(((Enum<?>) value).name());
        return new JsonPrimitive(String.valueOf(value));
    }

    /**
     * Applies one JSON value to its option.
     *
     * @return whether the value had a usable type; an out-of-range value still counts as read, the option itself
     * refuses it and keeps the old one
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static boolean apply(ConfigOption<?> option, JsonElement element) {
        if (!element.isJsonPrimitive()) return false;
        JsonPrimitive primitive = element.getAsJsonPrimitive();
        Class<?> type = option.getType();
        if (type == Boolean.class) {
            if (!primitive.isBoolean()) return false;
            ((ConfigOption<Boolean>) option).setValue(primitive.getAsBoolean());
        } else if (type == Integer.class) {
            if (!primitive.isNumber()) return false;
            double d = primitive.getAsDouble();
            if (d != Math.rint(d)) return false;
            ((ConfigOption<Integer>) option).setValue((int) d);
        } else if (type == Long.class) {
            if (!primitive.isNumber()) return false;
            ((ConfigOption<Long>) option).setValue(primitive.getAsLong());
        } else if (type == Double.class) {
            if (!primitive.isNumber()) return false;
            ((ConfigOption<Double>) option).setValue(primitive.getAsDouble());
        } else if (type == String.class) {
            if (!primitive.isString()) return false;
            ((ConfigOption<String>) option).setValue(primitive.getAsString());
        } else if (type.isEnum()) {
            if (!primitive.isString()) return false;
            try {
                ((ConfigOption) option).setValue(Enum.valueOf((Class) type, primitive.getAsString()));
            } catch (IllegalArgumentException e) {
                return false;
            }
        } else {
            return false;
        }
        return true;
    }

    @Override
    public Path getPath() {
        return this.path;
    }

    @Override
    public boolean save(List<? extends ConfigOption<?>> options) {
        JsonObject root = new JsonObject();
        for (Map.Entry<String, Map<String, ConfigOption<?>>> category : categorize(options).entrySet()) {
            JsonObject values = new JsonObject();
            for (Map.Entry<String, ConfigOption<?>> option : category.getValue().entrySet()) {
                values.add(option.getKey(), toJson(option.getValue()));
            }
            root.add(category.getKey(), values);
        }

        Path tmp = this.path.resolveSibling(this.path.getFileName() + ".tmp");
        try {
            Path parent = this.path.toAbsolutePath().getParent();
            if (parent != null) Files.createDirectories(parent);
            try (Writer writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                this.gson.toJson(root, writer);
            }
            try {
                Files.move(tmp, this.path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, this.path, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            ModInfo.LOGGER.error("Failed to save config at " + this.path, e);
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
            }
            return false;
        }
        return true;
    }

    @Override
    public boolean load(List<? extends ConfigOption<?>> options) {
        if (!Files.isRegularFile(this.path)) {
            ModInfo.LOGGER.info("Configuration is not found at {}", this.path);
            return false;
        }

        JsonElement parsed;
        try (Reader reader = Files.newBufferedReader(this.path, StandardCharsets.UTF_8)) {
            parsed = new JsonParser().parse(reader);
        } catch (Exception e) {
            ModInfo.LOGGER.error("Failed to load config at " + this.path + ", keeping the defaults", e);
            return false;
        }
        if (parsed == null || !parsed.isJsonObject()) {
            ModInfo.LOGGER.error("Failed to load config at {}: the top level is not a JSON object, keeping the defaults", this.path);
            return false;
        }

        Map<String, Map<String, ConfigOption<?>>> categories = categorize(options);
        boolean clean = true;
        for (Map.Entry<String, JsonElement> categoryEntry : parsed.getAsJsonObject().entrySet()) {
            Map<String, ConfigOption<?>> category = categories.get(categoryEntry.getKey());
            if (category == null || !categoryEntry.getValue().isJsonObject()) {
                ModInfo.LOGGER.warn("Ignoring unknown config category {}", categoryEntry.getKey());
                clean = false;
                continue;
            }
            for (Map.Entry<String, JsonElement> optionEntry : categoryEntry.getValue().getAsJsonObject().entrySet()) {
                ConfigOption<?> option = category.get(optionEntry.getKey());
                if (option == null) {
                    ModInfo.LOGGER.warn("Ignoring unknown config option {} in category {}", optionEntry.getKey(), categoryEntry.getKey());
                    clean = false;
                    continue;
                }
                if (!apply(option, optionEntry.getValue())) {
                    ModInfo.LOGGER.warn("Ignoring config option {}: {} is not a valid {}", option.getId(), optionEntry.getValue(),
                            option.getType().getSimpleName());
                    clean = false;
                }
            }
        }
        return clean;
    }
}
