package com.playerrenderer;

import com.playerrenderer.debug.AutoTest;
import com.playerrenderer.handler.EventHandler;
import com.playerrenderer.hud.PaperDollRenderer;
import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.FMLCommonHandler;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.common.MinecraftForge;
import org.lwjgl.input.Keyboard;

/**
 * Client-side wiring, kept out of the {@code @Mod} class so a dedicated server never loads a client class.
 */
public final class ClientSetup {
    public static final String KEY_CATEGORY = "key." + ModInfo.MOD_ID + ".category";
    public static final KeyBinding SHOW_PAPERDOLL_KEY =
            new KeyBinding("key." + ModInfo.MOD_ID + ".showPaperDoll", Keyboard.KEY_F8, KEY_CATEGORY);
    public static final KeyBinding OPEN_CONFIG_GUI =
            new KeyBinding("key." + ModInfo.MOD_ID + ".openConfigGui", Keyboard.KEY_NONE, KEY_CATEGORY);

    private ClientSetup() {
    }

    static void init() {
        ClientRegistry.registerKeyBinding(SHOW_PAPERDOLL_KEY);
        ClientRegistry.registerKeyBinding(OPEN_CONFIG_GUI);

        EventHandler handler = new EventHandler();
        MinecraftForge.EVENT_BUS.register(handler);
        FMLCommonHandler.instance().bus().register(handler);
        MinecraftForge.EVENT_BUS.register(PaperDollRenderer.getInstance());

        if (AutoTest.ENABLED) {
            AutoTest test = new AutoTest();
            MinecraftForge.EVENT_BUS.register(test);
            FMLCommonHandler.instance().bus().register(test);
            ModInfo.LOGGER.info("[autotest] enabled");
        }
    }
}
