package com.playerrenderer.compat;

import com.playerrenderer.ModInfo;
import cpw.mods.fml.common.Loader;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

/**
 * Et Futurum Requiem (in GT New Horizons) backports two things the doll cares about: the elytra and spectator mode.
 * Both are reached by reflection, so the mod neither needs nor ships against it.
 *
 * <p>Elytra: EFR mixes {@code IElytraPlayer} into {@code EntityPlayer}. Spectator: EFR's spectator does not move the
 * camera to the watched entity, it teleports the player into it every tick and remembers the pair in a map that
 * both the client and the server fill when the spectator left-clicks something.</p>
 */
public final class EtFuturumCompat {
    private static boolean initialized;

    private static Class<?> elytraApi;
    private static Method isElytraFlying;
    private static Class<?> elytraInternal;
    private static Method getTicksElytraFlying;
    private static Method setElytraFlying;

    private static Method isSpectator;
    private static Field spectatingEntities;

    private EtFuturumCompat() {
    }

    private static void init() {
        if (initialized) return;
        initialized = true;
        if (!Loader.isModLoaded("etfuturum")) return;
        try {
            elytraApi = Class.forName("ganymedes01.etfuturum.api.elytra.IElytraPlayer");
            isElytraFlying = elytraApi.getMethod("etfu$isElytraFlying");
        } catch (Throwable t) {
            elytraApi = null;
            ModInfo.LOGGER.info("Et Futurum elytra API not found, elytra poses are not recognised: {}", t.toString());
        }
        try {
            elytraInternal = Class.forName("ganymedes01.etfuturum.elytra.IElytraPlayer");
            getTicksElytraFlying = elytraInternal.getMethod("etfu$getTicksElytraFlying");
            setElytraFlying = elytraInternal.getMethod("etfu$setElytraFlying", boolean.class);
        } catch (Throwable t) {
            elytraInternal = null;
        }
        try {
            Class<?> spectator = Class.forName("ganymedes01.etfuturum.spectator.SpectatorMode");
            isSpectator = spectator.getMethod("isSpectator", EntityPlayer.class);
            spectatingEntities = spectator.getDeclaredField("SPECTATING_ENTITIES");
            spectatingEntities.setAccessible(true);
        } catch (Throwable t) {
            isSpectator = null;
            spectatingEntities = null;
            ModInfo.LOGGER.info("Et Futurum spectator mode not found: {}", t.toString());
        }
    }

    public static boolean isElytraFlying(EntityLivingBase entity) {
        init();
        if (elytraApi == null || !elytraApi.isInstance(entity)) return false;
        try {
            return (Boolean) isElytraFlying.invoke(entity);
        } catch (Throwable t) {
            return false;
        }
    }

    public static float getElytraFlyingTicks(EntityLivingBase entity) {
        init();
        if (elytraInternal == null || !elytraInternal.isInstance(entity)) return 0;
        try {
            return ((Number) getTicksElytraFlying.invoke(entity)).floatValue();
        } catch (Throwable t) {
            return 0;
        }
    }

    public static void setElytraFlying(EntityLivingBase entity, boolean flying) {
        init();
        if (elytraInternal == null || !elytraInternal.isInstance(entity)) return;
        try {
            setElytraFlying.invoke(entity, flying);
        } catch (Throwable ignored) {
        }
    }

    public static boolean isSpectator(EntityPlayer player) {
        init();
        if (isSpectator == null || player == null) return false;
        try {
            return (Boolean) isSpectator.invoke(null, player);
        } catch (Throwable t) {
            return false;
        }
    }

    /** The entity a spectator is watching, or null when they fly freely. */
    public static Entity getSpectatedEntity(EntityPlayer player) {
        init();
        if (spectatingEntities == null || player == null) return null;
        try {
            Object value = ((Map<?, ?>) spectatingEntities.get(null)).get(player);
            return value instanceof Entity ? (Entity) value : null;
        } catch (Throwable t) {
            return null;
        }
    }
}
