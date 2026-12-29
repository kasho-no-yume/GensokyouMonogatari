package com.bitsson.gensokyou.bamboo;

import com.bitsson.gensokyou.bamboo.RabbitTrail.Hop;
import com.bitsson.gensokyou.worldgen.bamboo.BambooExitRoute;
import com.bitsson.gensokyou.worldgen.bamboo.BambooExitRoute.Step;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan;
import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Cell;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/** Per-observer cast. The camera chooses an entrance, never the outgoing edge. */
final class RabbitRelay {
    private static final int BLOCKED_RETRY_TICKS = 8;
    private final BambooExitRoute route;
    private final BambooPlan plan;
    private final RabbitTrail.Ground ground;
    private final SplittableRandom random;
    final List<Runner> runners = new ArrayList<>(4);
    private int unseen = 80, cooldown;

    RabbitRelay(BambooExitRoute route, BambooPlan plan, RabbitTrail.Ground ground, SplittableRandom random) {
        this.route = route;
        this.plan = plan;
        this.ground = ground;
        this.random = random;
    }

    final class Runner {
        final int coat = random.nextInt(4);
        final int runTicks = random.nextInt(54, 96);
        private final ArrayDeque<Hop> trail;
        private BlockPos feet;
        private Hop hop;
        private int time, rest, age, jumps, outside;
        private boolean spotted;
        private float previousYaw, yaw;

        Runner(BlockPos start, ArrayDeque<Hop> trail) {
            feet = start;
            this.trail = trail;
            previousYaw = yaw = bearing(trail.getFirst());
        }

        float phase(float partial) { return hop == null ? 0 : (time + partial) / hop.ticks(); }
        float yaw(float partial) { return previousYaw + (yaw - previousYaw) * Math.min(1, phase(partial) * 2); }
        Vec3 position(float partial) { return hop == null ? RabbitTrail.feet(feet) : hop.sample(phase(partial)); }

        private void tick() {
            age++;
            if (hop != null) {
                if (++time < hop.ticks()) return;
                feet = hop.to();
                hop = null;
                previousYaw = yaw;
                if (!ground.inGrove(feet)) outside++;
                if (++jumps % 6 == 0) rest = random.nextInt(2, 6);
            }
            if (rest > 0) { rest--; return; }
            if (outside >= 4 || !feet.equals(ground.landing(feet))) return;
            if (trail.isEmpty()) {
                var step = route.step(feet.getX(), feet.getZ());
                if (step != null) trail.addAll(RabbitTrail.leg(plan, ground, feet, step, random.nextInt(4, 12)));
            }
            if (trail.isEmpty() || !trail.getFirst().clear(ground)) {
                trail.clear();
                rest = BLOCKED_RETRY_TICKS;
                return;
            }
            hop = trail.removeFirst();
            time = 0;
            yaw = bearing(hop);
            if (yaw - previousYaw > 180) previousYaw += 360;
            if (yaw - previousYaw < -180) previousYaw -= 360;
        }
    }

    private static float bearing(Hop hop) {
        return (float) Math.toDegrees(Math.atan2(-hop.dx(), hop.dz()));
    }

    void tick() {
        cooldown--;
        unseen++;
        for (var runner : runners) runner.tick();
    }

    /** Once on the first rendered frame of a tick, so a turn between tick and draw cannot reveal a spawn. */
    void observe(BlockPos viewer, RabbitView view, float partial) {
        var direction = route.step(viewer.getX(), viewer.getZ());
        boolean inside = direction != null && ground.inGrove(viewer);
        for (var it = runners.iterator(); it.hasNext();) {
            var r = it.next();
            var pos = r.position(partial);
            if ((!inside || r.age >= r.runTicks || !r.spotted && r.age > 42) && view.blind(pos)) {
                it.remove();
            } else if (r.hop != null && view.seen(pos)) {
                r.spotted = true;
                unseen = 0;
            } else if (r.hop == null && r.trail.isEmpty() && r.rest == BLOCKED_RETRY_TICKS && r.age >= r.runTicks) {
                // A distant cold seam or a new wall can hold a rabbit in frame. Let it run
                // along that edge to nearby cover rather than accumulating at the same point.
                var step = route.step(r.feet.getX(), r.feet.getZ());
                if (step != null) seekCover(r, step, view);
            }
        }
        if (!inside || cooldown > 0 || runners.size() >= 4 || unseen < 14) return;
        var runner = entrance(viewer, direction, view);
        if (runner != null) runners.add(runner);
        cooldown = runner == null ? 2 : random.nextInt(22, 31);
    }

    private void seekCover(Runner runner, Step step, RabbitView view) {
        var along = step.dx() == 0 ? BambooPlan.Axis.X : BambooPlan.Axis.Z;
        var feet = runner.feet;
        int lane = (step.dx() == 0 ? feet.getZ() : feet.getX()) & 15;
        for (int sign = -1; sign <= 1; sign += 2) {
            var side = new Step(along, sign, 0);
            for (var hop : RabbitTrail.leg(plan, ground, feet, side, lane)) {
                var p = hop.to();
                if (!sameCell(feet, p)) break;
                runner.trail.add(hop);
                if (view.blind(RabbitTrail.feet(p))) return;
            }
            runner.trail.clear();
        }
    }

    private static boolean sameCell(BlockPos a, BlockPos b) {
        return a.getX() >> 4 == b.getX() >> 4 && a.getZ() >> 4 == b.getZ() >> 4;
    }

    private Cell next(Cell cell, Step step) {
        return plan == null ? cell.offset(step.dx(), step.dz()) : plan.neighbor(cell, step.axis(), step.sign());
    }

    private Runner entrance(BlockPos viewer, Step direction, RabbitView view) {
        var here = Cell.at(viewer.getX(), viewer.getZ());
        var origin = new BambooPlan.Point(viewer.getX() + .5, viewer.getZ() + .5);
        double angle = random.nextDouble(Math.PI * 2);
        int wing = random.nextBoolean() ? 1 : -1;
        int searches = 0;
        for (int i = 0; i < 20 && searches < 3; i++, angle += 2.4) {
            // Prefer the two wings of the picture, already a few blocks ahead of a walking
            // player. Fall back to a ring for narrow paths, camera changes and occluded runs.
            double ahead = i < 12 ? random.nextDouble(2, 6) : Math.cos(angle) * 9;
            double across = i < 12 ? wing * (ahead * 1.35 + random.nextDouble(1, 3)) : Math.sin(angle) * 9;
            wing = -wing;
            double dx = view.forwardX * ahead + view.forwardZ * across;
            double dz = view.forwardZ * ahead - view.forwardX * across;
            var point = origin.add(dx, dz);
            if (plan != null) {
                var path = plan.trace(origin, dx, dz);
                if (path.crossings().stream().anyMatch(c -> !ground.ready(c.index()))) continue;
                point = path.end();
            }
            var p = BlockPos.containing(point.x(), viewer.getY(), point.z());
            var cell = Cell.at(p.getX(), p.getZ());
            var step = route.step(p.getX(), p.getZ());
            // A nearby side branch might lead to an entirely different exit. Admit only this
            // leg, a feeder into it, or its straight continuation beyond the next boundary.
            if (step == null) continue;
            if (!cell.equals(here) && !next(cell, step).equals(here)
                    && !(cell.equals(next(here, direction)) && direction.dx() == step.dx() && direction.dz() == step.dz())) continue;
            var start = ground.start(p);
            if (start == null || !ground.inGrove(start) || !view.blind(RabbitTrail.feet(start))) continue;
            if (runners.stream().anyMatch(r -> r.feet.distSqr(start) < 9)) continue;
            int side = (step.dx() == 0 ? viewer.getX() : viewer.getZ()) & 15;
            int lane = Math.clamp(side + random.nextInt(-2, 3), 2, 13);
            searches++;
            var trail = new ArrayDeque<Hop>();
            // Looking back into the forest: a straight run towards the camera from outside
            // the frustum stays outside. Let it bound in from a flank before turning out.
            boolean incoming = step.dx() * view.forwardX + step.dz() * view.forwardZ < -.45;
            var entry = incoming ? flank(view, start, step, side, trail) : start;
            var leg = RabbitTrail.leg(plan, ground, entry, step, lane);
            if (leg.isEmpty()) continue;
            trail.addAll(leg);
            if (trail.size() < 10) {
                var end = trail.getLast().to();
                var onward = route.step(end.getX(), end.getZ());
                if (onward != null && onward.remaining() < step.remaining())
                    trail.addAll(RabbitTrail.leg(plan, ground, end, onward, random.nextInt(4, 12)));
            }
            if (trail.size() >= 3 && entersView(view, trail)) return new Runner(start, trail);
        }
        return null;
    }

    private BlockPos flank(RabbitView view, BlockPos start, Step step, int side, ArrayDeque<Hop> prefix) {
        int x = start.getX() & 15, z = start.getZ() & 15;
        int dx = step.dx() == 0 ? Integer.compare(side, x) : 0;
        int dz = step.dz() == 0 ? Integer.compare(side, z) : 0;
        if (dx == 0 && dz == 0) return start;
        var across = new Step(dx == 0 ? BambooPlan.Axis.Z : BambooPlan.Axis.X, dx + dz, 0);
        int lane = Math.clamp((step.dx() == 0 ? z : x) - 2 * step.sign(), 0, 15);
        int visible = 0;
        for (var hop : RabbitTrail.leg(plan, ground, start, across, lane)) {
            var p = hop.to();
            if (prefix.size() >= 10 || !sameCell(start, p)) break;
            prefix.add(hop);
            if (view.seen(RabbitTrail.feet(p)) && ++visible >= 3) break;
        }
        if (visible > 0) return prefix.getLast().to();
        prefix.clear();
        return start;
    }

    private static boolean entersView(RabbitView view, ArrayDeque<Hop> trail) {
        int count = 0;
        for (var hop : trail) {
            if (view.seen(hop.sample(.65))) return true;
            if (++count == 10) break;
        }
        return false;
    }
}
