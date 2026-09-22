package com.playerrenderer.handler;

import com.playerrenderer.ClientSetup;
import com.playerrenderer.PlayerRenderer;
import com.playerrenderer.compat.EtFuturumCompat;
import com.playerrenderer.config.gui.ConfigScreen;
import com.playerrenderer.config.gui.VisualConfigEditorScreen;
import com.playerrenderer.hud.ActivityTracker;
import com.playerrenderer.hud.PaperDollRenderer;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraftforge.client.event.GuiScreenEvent;

import static com.playerrenderer.PlayerRenderer.CONFIGS;

/**
 * Decides when the doll is drawn, and handles the two key bindings.
 *
 * <p>The doll is not drawn from {@code RenderGameOverlayEvent}. GT New Horizons runs Angelica with HUD caching on,
 * which re-renders the whole HUD into a texture a few dozen times a second and shows the stale texture in between:
 * a doll drawn there would stutter along with it. Instead it is drawn every frame at the same point in the frame:
 * at the end of the render tick when no screen is open, and just before a screen draws itself otherwise, so the
 * screen's dimmed background still goes over it the way it goes over the HUD.</p>
 */
public class EventHandler {
    private static final ActivityTracker ACTIVITY = new ActivityTracker();
    private final Minecraft minecraft = Minecraft.getMinecraft();

    /** Whether the in-game doll should be drawn this frame. Our own config screens draw a preview themselves. */
    public static boolean shouldRenderHud(Minecraft mc) {
        if (mc.theWorld == null || mc.thePlayer == null) return false;
        GuiScreen screen = mc.currentScreen;
        return !mc.gameSettings.hideGUI
                && !(CONFIGS.hideUnderDebug.getValue() && mc.gameSettings.showDebugInfo)
                && (screen == null || !CONFIGS.hideOnScreenOpen.getValue())
                && !(screen instanceof ConfigScreen)
                && !(screen instanceof VisualConfigEditorScreen)
                && (!CONFIGS.visibleDuringActivity.getValue() || hasActivity(mc.thePlayer));
    }

    /** Sprinting, sneaking, flying, riding or gliding on an elytra, plus half a second after it stops. */
    public static boolean hasActivity(EntityPlayer player) {
        boolean active = player.isSneaking()
                || player.capabilities.isFlying
                || player.isSprinting()
                || EtFuturumCompat.isElytraFlying(player)
                || player.isRiding();
        return ACTIVITY.update(active, System.currentTimeMillis());
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END || minecraft.skipRenderWorld || minecraft.currentScreen != null) {
            return;
        }
        if (shouldRenderHud(minecraft)) {
            PaperDollRenderer.getInstance().render(event.renderTickTime);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onDrawScreen(GuiScreenEvent.DrawScreenEvent.Pre event) {
        if (event.gui != minecraft.currentScreen) {
            return;
        }
        if (shouldRenderHud(minecraft)) {
            PaperDollRenderer.getInstance().render(event.renderPartialTicks);
        }
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        boolean toggled = false;
        while (ClientSetup.SHOW_PAPERDOLL_KEY.isPressed()) {
            CONFIGS.displayPaperDoll.setValue(!CONFIGS.displayPaperDoll.getValue());
            toggled = true;
        }
        if (toggled) {
            // Unlike the 1.21 version, the toggle survives a restart
            PlayerRenderer.saveConfig();
        }
        while (ClientSetup.OPEN_CONFIG_GUI.isPressed()) {
            minecraft.displayGuiScreen(new ConfigScreen(null, CONFIGS.getOptions()));
        }
    }
}
