package com.bitsson.gensokyou.ritual.doll;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;

/** One straight flight driven entirely by elapsed server ticks. */
public record DollJourney(Vec3 origin, Vec3 destination, Parameters parameters, int totalTicks, int elapsedTicks) {
    public record Parameters(int version, double speed, double transition, double visibleEnd) {
        public Parameters {
            if (version != 1 || !Double.isFinite(speed) || speed <= 0
                    || !Double.isFinite(transition) || transition <= 0
                    || !Double.isFinite(visibleEnd) || visibleEnd < 0 || visibleEnd > transition / 2) {
                throw new IllegalArgumentException("Unsupported journey parameters");
            }
        }

        public double seconds(double distance) {
            if (!Double.isFinite(distance) || distance < 0) throw new IllegalArgumentException("Invalid distance");
            return distance <= transition ? distance / speed
                    : (transition / speed) * (2 * Math.sqrt(distance / transition) - 1);
        }

        public int ticks(double distance) {
            return distance == 0 ? 0 : Math.max(1, (int) Math.ceil(seconds(distance) * 20));
        }
    }

    public enum Phase { NEAR, DEPARTING, SIMULATED, ARRIVING, ARRIVED }

    public static final Parameters INITIAL = new Parameters(1, 6.4, 64, 4);

    public DollJourney {
        if (!finite(origin) || !finite(destination) || elapsedTicks < 0 || elapsedTicks > totalTicks
                || totalTicks != parameters.ticks(origin.distanceTo(destination))) {
            throw new IllegalArgumentException("Invalid journey progress");
        }
    }

    public static DollJourney start(Vec3 origin, Vec3 destination, Parameters parameters) {
        return new DollJourney(origin, destination, parameters, parameters.ticks(origin.distanceTo(destination)), 0);
    }

    public DollJourney advance() {
        return elapsedTicks == totalTicks ? this
                : new DollJourney(origin, destination, parameters, totalTicks, elapsedTicks + 1);
    }

    public int remainingTicks() {
        return totalTicks - elapsedTicks;
    }

    boolean approaching() { return remainingTicks() <= endTicks(); }

    public Phase phase() {
        if (elapsedTicks == totalTicks) return Phase.ARRIVED;
        if (origin.distanceTo(destination) <= parameters.transition()) return Phase.NEAR;
        if (elapsedTicks < endTicks()) return Phase.DEPARTING;
        return remainingTicks() <= endTicks() ? Phase.ARRIVING : Phase.SIMULATED;
    }

    public Vec3 position() {
        double distance = origin.distanceTo(destination);
        double end = parameters.visibleEnd();
        double travelled = switch (phase()) {
            case ARRIVED -> distance;
            case NEAR, DEPARTING -> elapsedTicks * parameters.speed() / 20;
            case ARRIVING -> distance - remainingTicks() * parameters.speed() / 20;
            case SIMULATED -> end + (distance - 2 * end)
                    * ((elapsedTicks - endTicks()) / (totalTicks - 2 * endTicks()));
        };
        return remainingTicks() == 0 ? destination : origin.lerp(destination, travelled / distance);
    }

    private double endTicks() {
        return parameters.visibleEnd() * 20 / parameters.speed();
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        putPosition(tag, "origin", origin);
        putPosition(tag, "destination", destination);
        tag.putInt("version", parameters.version());
        tag.putDouble("speed", parameters.speed());
        tag.putDouble("transition", parameters.transition());
        tag.putDouble("visibleEnd", parameters.visibleEnd());
        tag.putInt("totalTicks", totalTicks);
        tag.putInt("elapsedTicks", elapsedTicks);
        return tag;
    }

    public static DollJourney load(CompoundTag tag) {
        if (!tag.contains("totalTicks", Tag.TAG_INT) || !tag.contains("elapsedTicks", Tag.TAG_INT)
                || !tag.contains("visibleEnd", Tag.TAG_DOUBLE)) throw new IllegalArgumentException("Missing journey progress");
        return new DollJourney(readPosition(tag, "origin"), readPosition(tag, "destination"),
                new Parameters(tag.getInt("version"), tag.getDouble("speed"), tag.getDouble("transition"), tag.getDouble("visibleEnd")),
                tag.getInt("totalTicks"), tag.getInt("elapsedTicks"));
    }

    static void putPosition(CompoundTag tag, String key, Vec3 point) {
        CompoundTag vector = new CompoundTag();
        vector.putDouble("x", point.x);
        vector.putDouble("y", point.y);
        vector.putDouble("z", point.z);
        tag.put(key, vector);
    }

    static Vec3 readPosition(CompoundTag tag, String key) {
        CompoundTag vector = tag.getCompound(key);
        if (!vector.contains("x", Tag.TAG_DOUBLE) || !vector.contains("y", Tag.TAG_DOUBLE)
                || !vector.contains("z", Tag.TAG_DOUBLE)) throw new IllegalArgumentException("Missing position: " + key);
        Vec3 point = new Vec3(vector.getDouble("x"), vector.getDouble("y"), vector.getDouble("z"));
        if (!finite(point)) throw new IllegalArgumentException("Invalid position: " + key);
        return point;
    }

    private static boolean finite(Vec3 point) {
        return Double.isFinite(point.x) && Double.isFinite(point.y) && Double.isFinite(point.z);
    }
}
