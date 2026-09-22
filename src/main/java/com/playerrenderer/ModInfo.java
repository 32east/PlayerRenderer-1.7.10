package com.playerrenderer;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Constants that do not pull in any Minecraft or FML class, so the config model can use them in unit tests.
 */
public final class ModInfo {
    public static final String MOD_ID = "playerrenderer";
    public static final String MOD_NAME = "PlayerRenderer";
    public static final Logger LOGGER = LogManager.getLogger(MOD_NAME);

    private ModInfo() {
    }

    /** A {@code namespace:path} id in this mod's namespace. */
    public static String path(String path) {
        return MOD_ID + ":" + path;
    }

    /** The part of a {@code namespace:path} id after the colon. */
    public static String pathOf(String id) {
        int colon = id.indexOf(':');
        return colon < 0 ? id : id.substring(colon + 1);
    }

    /** The part of a {@code namespace:path} id before the colon. */
    public static String namespaceOf(String id) {
        int colon = id.indexOf(':');
        return colon < 0 ? "minecraft" : id.substring(0, colon);
    }
}
