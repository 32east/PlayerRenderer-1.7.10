package com.playerrenderer;

import com.playerrenderer.config.Configs;
import com.playerrenderer.config.persistence.ConfigPersistence;
import com.playerrenderer.config.persistence.GsonConfigPersistence;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;

import java.io.File;

/**
 * A paper doll: the player's model drawn into a corner of the HUD, like the one Bedrock Edition shows.
 *
 * <p>Client only. A server without the mod accepts clients that have it, and a dedicated server with it does
 * nothing.</p>
 */
@Mod(modid = ModInfo.MOD_ID, name = ModInfo.MOD_NAME, version = Tags.VERSION,
        acceptableRemoteVersions = "*", guiFactory = "com.playerrenderer.config.gui.GuiFactory")
public final class PlayerRenderer {
    public static final Configs CONFIGS = new Configs();
    private static ConfigPersistence configPersistence;

    public static ConfigPersistence getConfigPersistence() {
        return configPersistence;
    }

    /** Points loading and saving at another file; the in-game test uses it to keep the real settings untouched. */
    public static void setConfigPersistence(ConfigPersistence persistence) {
        configPersistence = persistence;
    }

    /** Writes the current settings to disk. */
    public static void saveConfig() {
        if (configPersistence != null) {
            configPersistence.save(CONFIGS.getOptions());
        }
    }

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        if (!event.getSide().isClient()) {
            return;
        }
        File file = new File(event.getModConfigurationDirectory(), ModInfo.MOD_ID + ".json");
        configPersistence = new GsonConfigPersistence(file.toPath());
        configPersistence.load(CONFIGS.getOptions());
        ClientSetup.init();
    }
}
