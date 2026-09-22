package com.playerrenderer.hud;

import com.playerrenderer.config.Configs.PoseOffsetMethod;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Expected numbers are worked out by hand from the 1.21 version's {@code transformEntity} and
 * {@code getPoseOffsetY}, not from this code.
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

    @Test
    void lockedDefaultsPinHeadAndBody() {
        // head lerp 105, body lerp 95, pitch lerp 35; head clamped to [-7.5, -7.5], body to [0, 0], pitch to ±20
        PaperDollMath.Rotations r = PaperDollMath.rotations(0.5f,
                100f, 110f, 90f, 100f, 30f, 40f,
                -7.5, 0, 0, 0, 0, 20, true);
        assertTrue(r.locked);
        assertEquals(187.5f, r.headYaw, EPS);
        assertEquals(180f, r.bodyYaw, EPS);
        assertEquals(20f, r.pitch, EPS);
    }

    @Test
    void openRangesFollowTheEntity() {
        // head 40, body 20, so the head is 20 to the side; pitch -50 clamped to ±90 then +5
        PaperDollMath.Rotations r = PaperDollMath.rotations(1f,
                0f, 40f, 10f, 20f, 0f, -50f,
                0, 180, 0, 180, 5, 90, true);
        assertEquals(140f, r.headYaw, EPS);
        assertEquals(160f, r.bodyYaw, EPS);
        assertEquals(-45f, r.pitch, EPS);
    }

    @Test
    void bodyAngleWrapsAround() {
        // head clamps to 170, head - body = -300, 170 + 300 = 470 wraps to 110
        PaperDollMath.Rotations r = PaperDollMath.rotations(1f,
                0f, 0f, 300f, 300f, 0f, 0f,
                170, 0, 0, 180, 0, 20, true);
        assertEquals(10f, r.headYaw, EPS);
        assertEquals(70f, r.bodyYaw, EPS);
    }

    @Test
    void headIsClampedInAbsoluteWorldYaw() {
        // 1.21 behaviour, kept: a head at 725 degrees is not 5 degrees off-centre, it is past the +22.5 limit
        PaperDollMath.Rotations r = PaperDollMath.rotations(1f,
                725f, 725f, 725f, 725f, 0f, 0f,
                -7.5, 30, 0, 0, 0, 20, true);
        assertEquals(180f - 22.5f, r.headYaw, EPS);
    }

    @Test
    void unlockLeavesYawAloneButStillClampsPitch() {
        PaperDollMath.Rotations r = PaperDollMath.rotations(0.25f,
                10f, 50f, 10f, 50f, 80f, 80f,
                -7.5, 0, 0, 0, 0, 20, false);
        assertFalse(r.locked);
        assertEquals(20f, r.pitch, EPS);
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
