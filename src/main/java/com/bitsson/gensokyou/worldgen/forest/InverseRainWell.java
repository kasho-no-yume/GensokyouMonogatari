package com.bitsson.gensokyou.worldgen.forest;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

import java.util.List;

/** Local v2 course. Both the renderer and the server use these exact volumes, in blocks and level ticks. */
public final class InverseRainWell {
    public static final int WARNING = 60, LIVE = 80, REST = 40, PERIOD = WARNING + LIVE + REST;
    public static final BlockPos SPRING = new BlockPos(0, 1, 0), TOP = new BlockPos(0, 68, 0);
    public static final BlockPos ENTRY = new BlockPos(11, 30, -4), FIRST = new BlockPos(-6, 38, -10),
            SECOND = new BlockPos(12, 51, 5), EXIT = new BlockPos(8, 63, 9), RETURN = new BlockPos(6, 63, 0);
    public static final List<BlockPos> LANDINGS = List.of(ENTRY, FIRST, SECOND);
    private static final AABB SHAFT = new AABB(-2, 1, -2, 3, 70, 3);
    private static final AABB LOW = new AABB(-13, 36, -14, 14, 38, 15), HIGH = new AABB(-14, 49, -14, 16, 51, 15);
    private static final AABB WALK_IN = new AABB(9, 29, -6, 14, 32, -1), FLY_IN = new AABB(-2, 28, -2, 3, 32, 3);
    // The south trail and the eastward turn off the shaft both land on the west lip of the court.
    private static final AABB LIP = new AABB(5, 63, -3, 11, 69, 12);
    private static final double MAX_STEP = 10; // A vanilla on-foot movement budget, including flight.

    /** Flat curtains over the treads and across the shaft. The open side alternates west, east, west. */
    public static final List<AABB> VEILS = List.of(
            veil(1, 36.55, -13, 3, -9), veil(0, 36.55, -2, 3, 3),
            veil(3, 50.45, 7, 5, 12), veil(-2, 49.55, -2, 1, 3),
            veil(3, 58.55, -12, 5, -9), veil(0, 58.55, -2, 5, -1), veil(0, 58.55, -1, 3, 3));

    private InverseRainWell() {}

    private static AABB veil(double x, double y, double z, double east, double south) {
        return new AABB(x, y - .10, z, east, y + .10, south);
    }

    /** The fixed course is tied to this drawing like the station lanes. Reject an incompatible pack at preflight. */
    static void verify(InverseRainAnchors anchors) {
        var feet = anchors.feet();
        var volumes = anchors.volumes();
        if (!ENTRY.equals(feet.get("trial_entry")) || !FIRST.equals(feet.get("rest_1")) || !SECOND.equals(feet.get("rest_2"))
                || !EXIT.equals(feet.get("trial_exit")) || !RETURN.equals(feet.get("return"))
                || !SHAFT.equals(volumes.get("flight")) || !LOW.equals(volumes.get("gate_low")) || !HIGH.equals(volumes.get("gate_high"))
                || !SPRING.equals(anchors.fx().get("spring")) || !TOP.equals(anchors.fx().get("rain_top")))
            throw new IllegalArgumentException("Rainwell course disagrees with v2 anchors");
    }

    /** The only transient state needed by the viewer. A retry gives a full new warning. */
    public record Trial(long epoch, int passed) {
        public static final Trial OFF = new Trial(-1, 0);

        public Trial {
            if (epoch < -1 || passed < 0 || passed > 2 || epoch == -1 && passed != 0)
                throw new IllegalArgumentException("Invalid rainwell trial");
        }

        public boolean active() { return epoch >= 0; }
        public int tick(long now) { return !active() || now < epoch ? -1 : (int) ((now - epoch) % PERIOD); }
    }

    enum Result { NONE, START, GATE, HIT, LOST, COMPLETE }

    /** Retain one approach sample below the air start so a fast ascent cannot skip registration. */
    static boolean nearby(AABB body) {
        return body.minX >= HIGH.minX && body.maxX <= HIGH.maxX && body.minZ >= HIGH.minZ && body.maxZ <= HIGH.maxZ
                && body.minY >= FLY_IN.minY - MAX_STEP - 2 && body.maxY <= SHAFT.maxY + 2;
    }

    private static boolean crosses(AABB before, AABB body, AABB zone) {
        return InverseRainSweep.touches(before, body, zone, zone);
    }

    /** A gate is earned as the feet clear its upper face, after sweeping the full body through the band. */
    private static boolean through(AABB before, AABB body, AABB gate) {
        return before.minY < gate.maxY && body.minY >= gate.maxY && crosses(before, body, gate);
    }

    /** One continuous attempt. The vanilla teleport sequence also changes for short, same-dimension teleports. */
    static final class Run {
        private Trial trial = Trial.OFF;
        private AABB previous;
        private long lastTick;
        private int teleport;

        Trial trial() { return trial; }

        void retry(AABB landing, long now, int sequence, int passed) {
            previous = landing;
            lastTick = now;
            teleport = sequence;
            trial = new Trial(now, passed);
        }

        Result step(AABB body, long now, int sequence) {
            var from = previous;
            boolean continuous = from != null && now == lastTick + 1 && sequence == teleport
                    && from.getBottomCenter().distanceToSqr(body.getBottomCenter()) <= MAX_STEP * MAX_STEP;
            previous = body;
            lastTick = now;
            teleport = sequence;
            boolean running = trial.active();
            if (!nearby(body)) {
                previous = null;
                trial = Trial.OFF;
                return running ? Result.LOST : Result.NONE;
            }
            if (!continuous || body.minY < 25) trial = Trial.OFF;
            if (!trial.active()) {
                boolean flyThrough = continuous && body.minY > from.minY && crosses(from, body, FLY_IN);
                if (!WALK_IN.intersects(body) && !FLY_IN.intersects(body) && !flyThrough)
                    return running ? Result.LOST : Result.NONE;
                trial = new Trial(now, 0);
                if (!continuous) return Result.START;
            }

            int tick = trial.tick(now);
            if (tick >= WARNING && tick < WARNING + LIVE) {
                for (var veil : VEILS) if (crosses(from, body, veil)) {
                    trial = Trial.OFF;
                    return Result.HIT;
                }
            }
            int passed = trial.passed;
            if (body.minY < LOW.minY) passed = 0;
            else if (body.minY < HIGH.minY) passed = Math.min(passed, 1);
            if (passed == 0 && through(from, body, LOW)) passed = 1;
            if (passed == 1 && through(from, body, HIGH)) passed = 2;
            if (passed == 2 && body.minY >= LIP.minY && crosses(from, body, LIP)) {
                trial = Trial.OFF;
                return Result.COMPLETE;
            }
            if (passed != trial.passed) {
                trial = new Trial(trial.epoch, passed);
                return Result.GATE;
            }
            return running ? Result.NONE : Result.START;
        }
    }
}
