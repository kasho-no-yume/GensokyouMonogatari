package com.bitsson.gensokyou.ritual.doll;

import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** World-space silk. Both observer selection and drawing take constant time even at the world border. */
public record DollThread(Vec3 start, Vec3 end) {
    public static DollThread between(Vec3 home, Vec3 feet) {
        return new DollThread(home, feet.add(0, 1.05, 0));
    }

    public Vec3 closestTo(Vec3 eye) {
        Vec3 line = end.subtract(start);
        double squared = line.lengthSqr();
        if (squared < 1e-8) return start;
        return start.lerp(end, Math.clamp(eye.subtract(start).dot(line) / squared, 0, 1));
    }

    /** Project onto the infinite line before intersecting the finite segment with the camera sphere. */
    @Nullable public DollThread clip(Vec3 eye, double radius) {
        Vec3 line = end.subtract(start);
        double length = line.length();
        if (length < .01) return null;
        Vec3 direction = line.scale(1 / length);
        double center = eye.subtract(start).dot(direction);
        double squared = radius * radius - eye.distanceToSqr(start.add(direction.scale(center)));
        if (squared <= 0) return null;
        double half = Math.sqrt(squared);
        double near = Math.max(0, center - half), far = Math.min(length, center + half);
        if (far - near < .01) return null;
        return new DollThread(near == 0 ? start : start.add(direction.scale(near)),
                far == length ? end : start.add(direction.scale(far)));
    }
}
