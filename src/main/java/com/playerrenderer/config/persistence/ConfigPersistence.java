package com.playerrenderer.config.persistence;

import com.playerrenderer.config.model.ConfigOption;

import java.nio.file.Path;
import java.util.List;

@SuppressWarnings({"UnusedReturnValue", "unused"})
public interface ConfigPersistence {
    Path getPath();

    /**
     * Save config.
     * <br/>
     * To prevent crashing, it should log an error instead of throwing when it fails.
     *
     * @return save is successful
     */
    boolean save(List<? extends ConfigOption<?>> options);

    /**
     * Load config.
     * <br/>
     * To prevent crashing, it should log an error instead of throwing when it fails.
     *
     * @return load is successful
     */
    boolean load(List<? extends ConfigOption<?>> options);
}
