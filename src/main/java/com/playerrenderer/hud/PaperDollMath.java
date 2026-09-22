package com.playerrenderer.hud;

import com.playerrenderer.config.Configs.PoseOffsetMethod;
import com.playerrenderer.config.Configs.RotationMode;

/**
 * The numbers behind the doll's pose, kept free of Minecraft types so they can be unit tested against the 1.21 version.
 */
public final class PaperDollMath {
    /** Eye height of a standing player. 1.7.10 and 1.21 agree on it. */
    public static final double DEFAULT_EYE_HEIGHT = 1.62;
    /** The 1.21 eye height while gliding (1.21 {@code Pose.FALL_FLYING}); Et Futurum's elytra copies the pose. */
    public static final double FALL_FLYING_EYE_HEIGHT = 0.4;
    /**
     * How far a sneaking 1.7.10 player's head drops: {@code ModelBiped} moves the head pivot down one model pixel,
     * and {@code RenderPlayer} scales the model by 0.9375.
     */
    public static final double SNEAK_HEAD_DROP = 1.0 / 16.0 * 0.9375;
    /** {@code RenderPlayer} lowers every sneaking player other than the local one by this much. */
    public static final double SNEAK_RENDER_DROP = 0.125;
    /** Share of the head's turn that a LOOK_AROUND doll's body follows, so looking aside turns the shoulders a little. */
    public static final double BODY_FOLLOW = 0.3;
    /** Time constant of a LOOK_AROUND doll's resting direction catching up with the body, in seconds. */
    public static final double ANCHOR_SECONDS = 0.3;

    private PaperDollMath() {
    }

    /** {@code MathHelper.wrapAngleTo180_float}, identical to 1.21's {@code Mth.wrapDegrees}. */
    public static float wrapDegrees(float degrees) {
        float f = degrees % 360.0F;
        if (f >= 180.0F) f -= 360.0F;
        if (f < -180.0F) f += 360.0F;
        return f;
    }

    public static double clamp(double value, double min, double max) {
        return value < min ? min : (value > max ? max : value);
    }

    public static float lerp(float delta, float start, float end) {
        return start + delta * (end - start);
    }

    /**
     * Moves the doll's resting direction towards the body's yaw; after about {@link #ANCHOR_SECONDS} most of a turn
     * has been caught up with. Works on unwrapped yaws: the step is the wrapped difference.
     */
    public static float followAnchor(float anchor, float target, float dtSeconds) {
        double k = 1 - Math.exp(-Math.max(0, dtSeconds) / ANCHOR_SECONDS);
        return (float) (anchor + wrapDegrees(target - anchor) * k);
    }

    /** How far the elytra pose has tipped the body over, from 0 at take-off to 1 once gliding. */
    public static float fallFlyingLeaning(float fallFlyingTicks) {
        return (float) clamp(fallFlyingTicks * fallFlyingTicks / 100f, 0f, 1f);
    }

    /** The head, body and pitch the doll is posed with. */
    public static final class Rotations {
        /**
         * Whether head and body yaw are pinned; when false (UNLOCK) the entity keeps its own yaw and both fields
         * below must be left alone, previous values included, or the interpolation between ticks is lost.
         */
        public final boolean locked;
        /** Value written to both the current and the previous head yaw. */
        public final float headYaw;
        /** Value written to both the current and the previous body yaw. */
        public final float bodyYaw;
        /** Value written to both the current and the previous pitch. */
        public final float pitch;

        Rotations(boolean locked, float headYaw, float bodyYaw, float pitch) {
            this.locked = locked;
            this.headYaw = headYaw;
            this.bodyYaw = bodyYaw;
            this.pitch = pitch;
        }
    }

    /**
     * Poses the doll for the rotation mode.
     *
     * <p>Pitch, UNLOCK and LOCK are the 1.21 version's, LOCK as it comes with its default yaw ranges of 0: head and
     * body stay at their configured yaws whatever the player does, and only the pitch follows. The 1.21 LOCK also
     * read the yaw ranges and clamped the absolute world yaw with them, so a head given a range followed the player
     * only while they faced roughly south; here the ranges belong to LOOK_AROUND and LOCK ignores them.</p>
     *
     * <p>LOOK_AROUND is new. The doll rests facing the viewer and shows how the player turns relative to that rest:
     * the head turns by the real head-to-body angle plus any turn of the body the rest has not caught up with yet,
     * the body by that turn plus {@link #BODY_FOLLOW} of the head's. The ranges cap both, and the turn is applied
     * so the doll looks towards the side of the screen the player turns to, mirrored or not.</p>
     *
     * @param mode      UNLOCK leaves head and body yaw where the entity has them
     * @param anchorYaw the body yaw a LOOK_AROUND doll rests at, following the body with a delay ({@link #followAnchor})
     * @param mirrored  whether the doll is drawn mirrored
     */
    public static Rotations rotations(float partialTicks,
                                      float prevHeadYaw, float headYaw,
                                      float prevBodyYaw, float bodyYaw,
                                      float prevPitch, float pitch,
                                      double cfgHeadYaw, double cfgHeadYawRange,
                                      double cfgBodyYaw, double cfgBodyYawRange,
                                      double cfgPitch, double cfgPitchRange,
                                      RotationMode mode, float anchorYaw, boolean mirrored) {
        final float pitchClamp = (float) (clamp(lerp(partialTicks, prevPitch, pitch), -cfgPitchRange, cfgPitchRange) + cfgPitch);
        if (mode != RotationMode.LOOK_AROUND) {
            return new Rotations(mode == RotationMode.LOCK, (float) (180 - cfgHeadYaw), (float) (180 - cfgBodyYaw), pitchClamp);
        }

        final float headLerp = lerp(partialTicks, prevHeadYaw, headYaw);
        final float bodyLerp = lerp(partialTicks, prevBodyYaw, bodyYaw);
        final float twist = wrapDegrees(headLerp - bodyLerp);
        final float bodyTurn = wrapDegrees(bodyLerp - anchorYaw);
        final double side = mirrored ? -1 : 1;
        final double dollBody = cfgBodyYaw + side * clamp(bodyTurn + BODY_FOLLOW * twist, -cfgBodyYawRange, cfgBodyYawRange);
        final double dollHead = cfgHeadYaw + side * clamp(bodyTurn + twist, -cfgHeadYawRange, cfgHeadYawRange);
        return new Rotations(true, (float) (180 - dollHead), (float) (180 - dollBody), pitchClamp);
    }

    /** What the renderer needs to know about the entity to place it; mirrors the 1.21 pose queries. */
    public static final class PoseState {
        public boolean fallFlying;
        public float fallFlyingTicks;
        public boolean sneaking;
        /** Whether this is the local player, which {@code RenderPlayer} does not lower when sneaking. */
        public boolean localPlayer;
        /** Whether the entity is a player at all; other entities are aligned by their own eye height. */
        public boolean player;
        /** {@code Entity.getEyeHeight()} of a non-player entity. */
        public double eyeHeight = DEFAULT_EYE_HEIGHT;
    }

    /**
     * Vertical offset of the doll, in blocks, for the chosen method.
     *
     * <p>AUTO keeps the eyes where a standing player's eyes would be. The 1.21 version reads that off the eye height;
     * a 1.7.10 player does not change eye height when sneaking, so the head drop of the sneaking model stands in
     * for it. Swimming, crawling and the riptide spin do not exist in 1.7.10 and have no branch here.</p>
     */
    public static double poseOffsetY(PoseOffsetMethod method, PoseState s, double sneakOffsetY, double elytraOffsetY) {
        if (method == PoseOffsetMethod.AUTO) {
            if (s.fallFlying) {
                return (DEFAULT_EYE_HEIGHT - FALL_FLYING_EYE_HEIGHT) * fallFlyingLeaning(s.fallFlyingTicks);
            }
            if (!s.player) {
                return DEFAULT_EYE_HEIGHT - s.eyeHeight;
            }
            if (s.sneaking) {
                return SNEAK_HEAD_DROP + (s.localPlayer ? 0 : SNEAK_RENDER_DROP);
            }
            return 0;
        } else if (method == PoseOffsetMethod.MANUAL) {
            if (s.fallFlying) {
                return elytraOffsetY * fallFlyingLeaning(s.fallFlyingTicks);
            } else if (s.sneaking) {
                return sneakOffsetY;
            }
        }
        return 0;
    }
}
