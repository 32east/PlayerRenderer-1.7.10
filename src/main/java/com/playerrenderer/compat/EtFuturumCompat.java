package com.playerrenderer.compat;

import com.playerrenderer.ModInfo;
import cpw.mods.fml.common.Loader;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.WorldSettings;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

/**
 * Et Futurum Requiem (in GT New Horizons) backports three things the doll cares about: the elytra, spectator mode
 * and 1.9-style boats.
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
    private static Field spectatorGameType;

    private static Class<?> newBoat;
    private static Class<?> newBoatSeat;
    private static Method seatGetBoat;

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
            spectatorGameType = spectator.getField("SPECTATOR_GAMETYPE");
        } catch (Throwable t) {
            isSpectator = null;
            spectatingEntities = null;
            ModInfo.LOGGER.info("Et Futurum spectator mode not found: {}", t.toString());
        }
        try {
            newBoat = Class.forName("ganymedes01.etfuturum.entities.EntityNewBoat");
            newBoatSeat = Class.forName("ganymedes01.etfuturum.entities.EntityNewBoatSeat");
            seatGetBoat = newBoatSeat.getMethod("getBoat");
        } catch (Throwable t) {
            newBoat = null;
            newBoatSeat = null;
        }
    }

    /**
     * Whether this is one of Et Futurum's 1.9-style boats. Unlike the 1.7.10 boat, it points where its yaw says, the
     * way any entity does, and seats a lone rider in the middle.
     */
    public static boolean isNewBoat(Entity entity) {
        init();
        return newBoat != null && newBoat.isInstance(entity);
    }

    /**
     * The boat behind one of Et Futurum's boat seats. A second passenger rides an invisible seat entity that follows
     * the boat; drawing the seat would draw nothing, so the doll draws the boat.
     */
    public static Entity boatOfSeat(Entity entity) {
        init();
        if (newBoatSeat == null || !newBoatSeat.isInstance(entity)) return null;
        try {
            return (Entity) seatGetBoat.invoke(entity);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Et Futurum's spectator game type, or null when it is not installed or spectator mode is off. */
    public static WorldSettings.GameType spectatorGameType() {
        init();
        if (spectatorGameType == null) return null;
        try {
            return (WorldSettings.GameType) spectatorGameType.get(null);
        } catch (Throwable t) {
            return null;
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
