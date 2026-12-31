package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import net.minecraft.util.Mth;

import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;

/** Open-air branch of LocalPlayer.aiStep -> LivingEntity.travel -> Player.travel -> GraceFlightClient. */
public final class PlaytestMotion {
    private PlaytestMotion() {}

    public static Body advance(Body body, Input input, MotionProfile profile) {
        double yaw = Mth.wrapDegrees(body.yaw() + input.yawRate());
        double pitch = Math.clamp(body.pitch() + input.pitchRate(), -90, 90);
        boolean sprinting = input.forward() > 1.0E-5
                && (body.sprinting() || input.sprint() && (double)(float)input.forward() >= .8);
        // Vertical keyboard impulse is added before LivingEntity's small-velocity cutoff.
        double vertical = body.velocity().y() + (double)((float)input.up() * profile.flyingSpeed() * 3F);
        Vec3 velocity = new Vec3(snap(body.velocity().x()), snap(vertical), snap(body.velocity().z()));
        double left = (float)-input.right() * profile.inputScale();
        double forward = (float)input.forward() * profile.inputScale();
        double lengthSquared = left * left + forward * forward;
        if (lengthSquared >= 1.0E-7) {
            if (lengthSquared > 1) {
                double length = Math.sqrt(lengthSquared);
                left /= length; forward /= length;
            }
            float acceleration = sprinting ? profile.flyingSpeed() * 2F : profile.flyingSpeed();
            left *= acceleration; forward *= acceleration;
            float sin = Mth.sin((float)yaw * ((float)Math.PI / 180F));
            float cos = Mth.cos((float)yaw * ((float)Math.PI / 180F));
            velocity = velocity.add(new Vec3(left * cos - forward * sin, 0, forward * cos + left * sin));
        }
        Vec3 feet = body.feet().add(velocity);
        Vec3 next = new Vec3(velocity.x() * profile.horizontalDrag(),
                velocity.y() * profile.verticalDrag(), velocity.z() * profile.horizontalDrag());
        // This is a post-tick velocity reset, not a cancellation of this tick's displacement.
        if (!profile.inertia() && input.forward() == 0 && input.right() == 0)
            next = new Vec3(0, next.y(), 0);
        return new Body(feet, next, yaw, pitch, sprinting);
    }

    private static double snap(double value) { return Math.abs(value) < .003 ? 0 : value; }
}
