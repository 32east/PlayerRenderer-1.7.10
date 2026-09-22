package com.playerrenderer.hud;

import com.playerrenderer.config.Configs.PoseOffsetMethod;
import com.playerrenderer.config.Configs.RotationMode;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Expected numbers are worked out by hand: pitch, Lock and posture offsets from the 1.21 version's
 * {@code transformEntity} and {@code getPoseOffsetY}, Look Around from the rule documented on
 * {@link PaperDollMath#rotations}.
 */
class PaperDollMathTest {
    private static final double EPS = 1e-4;

    @Test
    void wrapDegreesMatchesMinecraft() {
        assertEquals(0f, PaperDollMath.wrapDegrees(0f));
        assertEquals(-180f, PaperDollMath.wrapDegrees(180f));
        assertEquals(-180f, PaperDollMath.wrapDegrees(-180f));
        assertEquals(-170f, PaperDollMath.wrapDegrees(190f));
        assertEquals(170f, PaperDollMath.wrapDegrees(-190f));
        assertEquals(-180f, PaperDollMath.wrapDegrees(540f));
        assertEquals(-1f, PaperDollMath.wrapDegrees(359f));
    }

    /** Default ranges (head 60, body 25), head offset -7.5, pitch ±20, not mirrored unless asked. */
    private static PaperDollMath.Rotations pose(RotationMode mode, float head, float body, float anchor, boolean mirrored) {
        return PaperDollMath.rotations(1f, head, head, body, body, 0f, 0f,
                -7.5, 60, 0, 25, 0, 20, mode, anchor, mirrored);
    }

    private static PaperDollMath.Rotations looking(float head, float body, float anchor, boolean mirrored) {
        return pose(RotationMode.LOOK_AROUND, head, body, anchor, mirrored);
    }

    /** Head and body yaw of the 1.21 version's LOCK, copied from its {@code transformEntity}. */
    private static float[] lock121(float head, float body, double cfgHeadYaw, double headRange, double cfgBodyYaw, double bodyRange) {
        float headClamp = (float) PaperDollMath.clamp(head, cfgHeadYaw - headRange, cfgHeadYaw + headRange);
        float bodyClamp = (float) PaperDollMath.clamp(PaperDollMath.wrapDegrees(headClamp - (head - body)),
                cfgBodyYaw - bodyRange, cfgBodyYaw + bodyRange);
        return new float[]{180 - headClamp, 180 - bodyClamp};
    }

    /** Facing anywhere, looking aside, a body the rest has not caught up with, far round the circle: {head, body, anchor}. */
    private static final float[][] PLAYER_STATES = {{0, 0, 0}, {90, 90, 90}, {-135, -135, -135}, {725, 725, 725},
            {40, 0, 0}, {-75, 0, 0}, {50, 50, 0}, {-170, 170, 10}};

    @Test
    void lockPinsHeadAndBodyWhateverThePlayerDoes() {
        for (float[] s : PLAYER_STATES) {
            for (boolean mirrored : new boolean[]{false, true}) {
                PaperDollMath.Rotations r = pose(RotationMode.LOCK, s[0], s[1], s[2], mirrored);
                assertTrue(r.locked);
                assertEquals(187.5f, r.headYaw, EPS, Arrays.toString(s));
                assertEquals(180f, r.bodyYaw, EPS, Arrays.toString(s));
            }
        }
    }

    @Test
    void lockIsThe121LockWithItsDefaultRangesOfZero() {
        // The yaw ranges we pass (60, 25) are Look Around's; Lock stays the 1.21 doll with ranges of 0
        for (float[] s : PLAYER_STATES) {
            float[] expected = lock121(s[0], s[1], -7.5, 0, 12, 0);
            PaperDollMath.Rotations r = PaperDollMath.rotations(1f, s[0], s[0], s[1], s[1], 0f, 0f,
                    -7.5, 60, 12, 25, 0, 20, RotationMode.LOCK, s[2], true);
            assertEquals(expected[0], r.headYaw, EPS, Arrays.toString(s));
            assertEquals(expected[1], r.bodyYaw, EPS, Arrays.toString(s));
        }
    }

    @Test
    void atRestALookAroundDollFacesTheViewerWhateverTheWorldYaw() {
        for (float yaw : new float[]{0f, 90f, -135f, 725f}) {
            PaperDollMath.Rotations r = looking(yaw, yaw, yaw, false);
            assertTrue(r.locked);
            assertEquals(187.5f, r.headYaw, EPS, "yaw " + yaw);
            assertEquals(180f, r.bodyYaw, EPS, "yaw " + yaw);
        }
    }

    @Test
    void lookingAsideTurnsTheHeadAndTheShouldersALittle() {
        // head 40 right of the body: the head turns 40, the body 0.3 of that
        PaperDollMath.Rotations r = looking(40f, 0f, 0f, false);
        assertEquals(180f - (-7.5f + 40f), r.headYaw, EPS);
        assertEquals(180f - 12f, r.bodyYaw, EPS);
    }

    @Test
    void aMirroredDollTurnsTheOtherWaySoItStillLooksTheSameSide() {
        PaperDollMath.Rotations r = looking(40f, 0f, 0f, true);
        assertEquals(180f - (-7.5f - 40f), r.headYaw, EPS);
        assertEquals(180f + 12f, r.bodyYaw, EPS);
    }

    @Test
    void rangesCapTheTurn() {
        PaperDollMath.Rotations r = looking(100f, 0f, 0f, false);
        assertEquals(180f - (-7.5f + 60f), r.headYaw, EPS, "head capped at 60");
        assertEquals(180f - 25f, r.bodyYaw, EPS, "body capped at 25");
    }

    @Test
    void zeroRangesMakeLookAroundAsStillAsLock() {
        PaperDollMath.Rotations r = PaperDollMath.rotations(1f, 70f, 70f, 10f, 10f, 0f, 0f,
                -7.5, 0, 0, 0, 0, 20, RotationMode.LOOK_AROUND, -40f, false);
        assertEquals(187.5f, r.headYaw, EPS);
        assertEquals(180f, r.bodyYaw, EPS);
    }

    @Test
    void aTurnNotYetCaughtUpWithShowsOnBoth() {
        // The body has swung 50 past where the doll rests, the head with it
        PaperDollMath.Rotations r = looking(50f, 50f, 0f, false);
        assertEquals(180f - (-7.5f + 50f), r.headYaw, EPS);
        assertEquals(180f - 25f, r.bodyYaw, EPS);
    }

    @Test
    void turnsAreMeasuredTheShortWayRound() {
        // rest at 170, body at -170: 20 degrees past the rest, not 340 back
        PaperDollMath.Rotations r = looking(-170f, -170f, 170f, false);
        assertEquals(180f - (-7.5f + 20f), r.headYaw, EPS);
        assertEquals(180f - 20f, r.bodyYaw, EPS);
    }

    @Test
    void pitchIsClampedThenOffset() {
        // pitch lerp 35 clamped to ±20; -50 clamped to ±90 then +5
        for (RotationMode mode : RotationMode.values()) {
            PaperDollMath.Rotations a = PaperDollMath.rotations(0.5f, 0f, 0f, 0f, 0f, 30f, 40f,
                    -7.5, 60, 0, 25, 0, 20, mode, 0f, false);
            assertEquals(20f, a.pitch, EPS, mode.name());
            PaperDollMath.Rotations b = PaperDollMath.rotations(1f, 0f, 0f, 0f, 0f, 0f, -50f,
                    -7.5, 60, 0, 25, 5, 90, mode, 0f, false);
            assertEquals(-45f, b.pitch, EPS, mode.name());
        }
    }

    @Test
    void unlockLeavesYawAloneButStillClampsPitch() {
        PaperDollMath.Rotations r = PaperDollMath.rotations(0.25f,
                10f, 50f, 10f, 50f, 80f, 80f,
                -7.5, 60, 0, 25, 0, 20, RotationMode.UNLOCK, 0f, false);
        assertFalse(r.locked);
        assertEquals(20f, r.pitch, EPS);
    }

    @Test
    void theRestCatchesUpWithTheBody() {
        assertEquals(0f, PaperDollMath.followAnchor(0f, 90f, 0f), EPS, "no time, no move");
        float after = PaperDollMath.followAnchor(0f, 90f, (float) PaperDollMath.ANCHOR_SECONDS);
        assertEquals(90 * (1 - Math.exp(-1)), after, 1e-3, "a time constant covers 63%");
        assertEquals(90f, PaperDollMath.followAnchor(0f, 90f, 10f), 1e-3, "and it gets there");
        assertEquals(190f, PaperDollMath.followAnchor(170f, -170f, 10f), 1e-3, "the short way round");
    }

    @Test
    void fallFlyingLeaning() {
        assertEquals(0f, PaperDollMath.fallFlyingLeaning(0f), EPS);
        assertEquals(0.25f, PaperDollMath.fallFlyingLeaning(5f), EPS);
        assertEquals(1f, PaperDollMath.fallFlyingLeaning(10f), EPS);
        assertEquals(1f, PaperDollMath.fallFlyingLeaning(40f), EPS);
    }

    private static PaperDollMath.PoseState player(boolean local, boolean sneaking) {
        PaperDollMath.PoseState s = new PaperDollMath.PoseState();
        s.player = true;
        s.localPlayer = local;
        s.sneaking = sneaking;
        return s;
    }

    @Test
    void autoOffsets() {
        assertEquals(0, PaperDollMath.poseOffsetY(PoseOffsetMethod.AUTO, player(true, false), -0.35, -1.22), EPS);
        // The sneaking head drops one model pixel; other players are also lowered 0.125 by RenderPlayer
        assertEquals(0.05859375, PaperDollMath.poseOffsetY(PoseOffsetMethod.AUTO, player(true, true), -0.35, -1.22), EPS);
        assertEquals(0.18359375, PaperDollMath.poseOffsetY(PoseOffsetMethod.AUTO, player(false, true), -0.35, -1.22), EPS);

        PaperDollMath.PoseState gliding = player(true, false);
        gliding.fallFlying = true;
        gliding.fallFlyingTicks = 10;
        assertEquals(1.22, PaperDollMath.poseOffsetY(PoseOffsetMethod.AUTO, gliding, -0.35, -1.22), EPS);
        gliding.fallFlyingTicks = 5;
        assertEquals(0.305, PaperDollMath.poseOffsetY(PoseOffsetMethod.AUTO, gliding, -0.35, -1.22), EPS);

        PaperDollMath.PoseState pig = new PaperDollMath.PoseState();
        pig.eyeHeight = 0.765;
        assertEquals(0.855, PaperDollMath.poseOffsetY(PoseOffsetMethod.AUTO, pig, -0.35, -1.22), EPS);
    }

    @Test
    void manualOffsets() {
        assertEquals(0, PaperDollMath.poseOffsetY(PoseOffsetMethod.MANUAL, player(true, false), -0.35, -1.22), EPS);
        assertEquals(-0.35, PaperDollMath.poseOffsetY(PoseOffsetMethod.MANUAL, player(true, true), -0.35, -1.22), EPS);
        PaperDollMath.PoseState gliding = player(true, true);
        gliding.fallFlying = true;
        gliding.fallFlyingTicks = 10;
        assertEquals(-1.22, PaperDollMath.poseOffsetY(PoseOffsetMethod.MANUAL, gliding, -0.35, -1.22), EPS,
                "gliding wins over sneaking");
    }

    @Test
    void forceStandingAndDisabledNeverOffset() {
        PaperDollMath.PoseState s = player(false, true);
        s.fallFlying = true;
        s.fallFlyingTicks = 10;
        assertEquals(0, PaperDollMath.poseOffsetY(PoseOffsetMethod.FORCE_STANDING, s, -0.35, -1.22), EPS);
        assertEquals(0, PaperDollMath.poseOffsetY(PoseOffsetMethod.DISABLED, s, -0.35, -1.22), EPS);
    }
}
