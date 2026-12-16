package com.playerrenderer.compat;

import com.playerrenderer.ModInfo;
import cpw.mods.fml.common.Loader;
import net.minecraft.entity.player.EntityPlayer;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Bridges Angelica's shader-pack damage tint to the fixed-function HUD draw. */
public final class AngelicaHurtFlash {
    private static final float RED_MIX = 1.0F - 0xB2 / 255.0F;
    private static final Hooks HOOKS = findHooks();
    private static boolean failed;

    private final EntityPlayer player;
    private final float[] previousColor;
    private boolean restored;

    private AngelicaHurtFlash(EntityPlayer player, float[] previousColor) {
        this.player = player;
        this.previousColor = previousColor;
    }

    public static AngelicaHurtFlash begin(EntityPlayer player) {
        if (HOOKS == null || failed || (player.hurtTime <= 0 && player.deathTime <= 0)) return null;
        try {
            if (!HOOKS.usesShaderDamageTint()) return null;
            AngelicaHurtFlash flash = new AngelicaHurtFlash(player, HOOKS.readOverlayColor());
            HOOKS.setOverlayColor.invoke(null, 1F, 0F, 0F, RED_MIX);
            return flash;
        } catch (ReflectiveOperationException | LinkageError e) {
            disable(e);
            return null;
        }
    }

    public void beforeEquipment(EntityPlayer player) {
        if (this.player == player) restore();
    }

    public void restore() {
        if (restored) return;
        restored = true;
        try {
            HOOKS.setOverlayColor.invoke(null, previousColor[0], previousColor[1], previousColor[2], previousColor[3]);
        } catch (ReflectiveOperationException | LinkageError e) {
            disable(e);
        }
    }

    private static Hooks findHooks() {
        if (!Loader.isModLoaded("angelica") || Loader.isModLoaded("customplayermodels")) return null;
        try {
            return new Hooks();
        } catch (ReflectiveOperationException | LinkageError e) {
            ModInfo.LOGGER.debug("Angelica HUD damage tint is unavailable", e);
            return null;
        }
    }

    private static void disable(Throwable cause) {
        failed = true;
        ModInfo.LOGGER.warn("Could not set Angelica's HUD damage tint", cause);
    }

    private static final class Hooks {
        private final Field modernDamageOverlay;
        private final Field enableIris;
        private final Method getIrisApi;
        private final Method isShaderPackInUse;
        private final Method setOverlayColor;
        private final Method[] overlayChannels;

        private Hooks() throws ReflectiveOperationException {
            Class<?> config = Class.forName("com.gtnewhorizons.angelica.config.AngelicaConfig");
            modernDamageOverlay = config.getField("entityModernDamageOverlay");
            enableIris = config.getField("enableIris");
            Class<?> irisApi = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            getIrisApi = irisApi.getMethod("getInstance");
            isShaderPackInUse = irisApi.getMethod("isShaderPackInUse");
            Class<?> attribs = Class.forName("com.gtnewhorizons.angelica.glsm.GLSMCurrentAttribs");
            setOverlayColor = attribs.getMethod("setOverlayColor", float.class, float.class, float.class, float.class);
            overlayChannels = new Method[] {attribs.getMethod("getOverlayR"), attribs.getMethod("getOverlayG"),
                    attribs.getMethod("getOverlayB"), attribs.getMethod("getOverlayA")};
        }

        private boolean usesShaderDamageTint() throws ReflectiveOperationException {
            return modernDamageOverlay.getBoolean(null) && enableIris.getBoolean(null)
                    && (Boolean) isShaderPackInUse.invoke(getIrisApi.invoke(null));
        }

        private float[] readOverlayColor() throws ReflectiveOperationException {
            float[] color = new float[overlayChannels.length];
            for (int i = 0; i < color.length; i++) {
                color[i] = (Float) overlayChannels[i].invoke(null);
            }
            return color;
        }
    }
}
