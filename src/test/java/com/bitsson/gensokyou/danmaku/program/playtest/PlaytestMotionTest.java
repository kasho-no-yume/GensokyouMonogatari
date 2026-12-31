package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import org.junit.jupiter.api.Test;

import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;
import static org.junit.jupiter.api.Assertions.*;

class PlaytestMotionTest {
    private static final Body ORIGIN = new Body(new Vec3(0, 80, 0), Vec3.ZERO, 0, 0);

    @Test void forwardAccelerationAndDragUseSourceFloatConstants() {
        var profile = MotionProfile.airborne(true);
        var next = PlaytestMotion.advance(ORIGIN, new Input(1, 0, 0, false, 0, 0), profile);
        double displacement = (double).98F * (double).05F;
        assertEquals(displacement, next.feet().z(), 1e-12);
        assertEquals(displacement * .91F, next.velocity().z(), 1e-12);
    }

    @Test void horizontalDiagonalNormalizesButVerticalHasIndependentImpulse() {
        var profile = MotionProfile.airborne(true);
        var next = PlaytestMotion.advance(ORIGIN, new Input(1, 1, 1, false, 0, 0), profile);
        assertEquals(.05F, Math.hypot(next.feet().x(), next.feet().z()), 1e-9);
        assertEquals((double)(.05F * 3F), next.feet().y() - 80, 1e-12);
        assertEquals((double)(.05F * 3F) * .6, next.velocity().y(), 1e-12);
    }

    @Test void sprintDoublesHorizontalAccelerationButNotVertical() {
        var p = MotionProfile.airborne(true);
        var normal = PlaytestMotion.advance(ORIGIN, new Input(1, 0, 1, false, 0, 0), p);
        var sprint = PlaytestMotion.advance(ORIGIN, new Input(1, 0, 1, true, 0, 0), p);
        assertEquals(2 * normal.feet().z(), sprint.feet().z(), 1e-12);
        assertEquals(normal.feet().y(), sprint.feet().y());
    }

    @Test void sprintNeedsForwardImpulseAndPersistsUntilForwardIsReleased() {
        var p = MotionProfile.airborne(true);
        var sideways = PlaytestMotion.advance(ORIGIN, new Input(0, 1, 0, true, 0, 0), p);
        assertFalse(sideways.sprinting());
        var start = PlaytestMotion.advance(ORIGIN, new Input(1, 0, 0, true, 0, 0), p);
        assertTrue(start.sprinting());
        var held = PlaytestMotion.advance(start, new Input(1, 0, 0, false, 0, 0), p);
        assertTrue(held.sprinting());
        assertFalse(PlaytestMotion.advance(held, Input.NEUTRAL, p).sprinting());
    }

    @Test void inertiaOffResetsVelocityAfterDisplacementAndPreservesVertical() {
        var moving = new Body(ORIGIN.feet(), new Vec3(.4, .2, .1), 0, 0);
        var off = PlaytestMotion.advance(moving, Input.NEUTRAL, MotionProfile.airborne(false));
        var on = PlaytestMotion.advance(moving, Input.NEUTRAL, MotionProfile.airborne(true));
        assertEquals(on.feet(), off.feet());
        assertEquals(0, off.velocity().x());
        assertEquals(0, off.velocity().z());
        assertEquals(on.velocity().y(), off.velocity().y());
        var next = PlaytestMotion.advance(off, Input.NEUTRAL, MotionProfile.airborne(false));
        assertEquals(off.feet().x(), next.feet().x());
    }

    @Test void fullAabbAndEyeHeightFollowFeetNotCamera() {
        var profile = MotionProfile.airborne(true);
        var box = ORIGIN.box(profile);
        assertEquals(.6, box.getXsize(), 1e-12);
        assertEquals(1.8, box.getYsize(), 1e-12);
        assertEquals(81.62, ORIGIN.eyes(profile).y(), 1e-12);
    }

    @Test void turnRatesAreBoundedAndPitchDoesNotMakeForwardFlyUp() {
        var p = MotionProfile.airborne(true);
        var next = PlaytestMotion.advance(new Body(ORIGIN.feet(), Vec3.ZERO, 0, 89),
                new Input(1, 0, 0, false, 18, 18), p);
        assertEquals(90, next.pitch());
        assertEquals(80, next.feet().y());
        assertThrows(Failure.class, () -> new Input(0, 0, 0, false, 19, 0));
        assertThrows(Failure.class, () -> new Input(Double.NaN, 0, 0, false, 0, 0));
    }
}
