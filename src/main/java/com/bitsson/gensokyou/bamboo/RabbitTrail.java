package com.bitsson.gensokyou.bamboo;

import com.bitsson.gensokyou.worldgen.bamboo.BambooExitRoute;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan;
import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Cell;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.PriorityQueue;

/** Plan one chunk at a time. Only the route's chosen edge can end a leg, even during a detour. */
final class RabbitTrail {
    // A centre-to-centre grid treats every stalk as an entire solid block. A rabbit can
    // take the lane along the edge of a column while keeping its feet inside that column.
    private static final double LANE = .2;
    private static final int[] TURNS = {0, -1, 1};

    static Vec3 feet(BlockPos pos) { return new Vec3(pos.getX() + LANE, pos.getY(), pos.getZ() + LANE); }

    interface Ground {
        /** Dry landing with headroom, at most one block up or down; null if unavailable. */
        BlockPos landing(BlockPos column);
        default BlockPos start(BlockPos column) { return landing(column); }
        default boolean passage(BlockPos from, BlockPos to, int dx, int dz) { return true; }
        boolean ready(int face);
        boolean inGrove(BlockPos pos);
    }

    record Hop(BlockPos from, BlockPos to, int dx, int dz, int face) {
        int ticks() { return dx != 0 && dz != 0 ? 4 : 3; }

        Vec3 sample(double t) {
            double x = from.getX() + LANE + dx * t, z = from.getZ() + LANE + dz * t;
            // Only cardinal hops cross a seam. The positive side owns the exact cut.
            if (face >= 0 && (Math.floor(x) != from.getX() || Math.floor(z) != from.getZ())) {
                x += to.getX() - from.getX() - dx;
                z += to.getZ() - from.getZ() - dz;
            }
            int rise = to.getY() - from.getY();
            double edge = dx + dz < 0 ? LANE : 1 - LANE;
            double step = rise > 0 ? Math.min(1, t / edge) : Math.max(0, (t - edge) / (1 - edge));
            return new Vec3(x, from.getY() + rise * step + .38 * Math.sin(Math.PI * t), z);
        }

        boolean clear(Ground ground) {
            return (face < 0 || ground.ready(face)) && to.equals(ground.landing(to.atY(from.getY())))
                    && corners(ground, from, dx, dz) && ground.passage(from, to, dx, dz);
        }
    }

    private record Node(BlockPos pos, Node parent, double cost, double score) {}

    private static boolean corners(Ground ground, BlockPos from, int dx, int dz) {
        if (dx == 0 || dz == 0) return true;
        var a = from.offset(dx, 0, 0);
        var b = from.offset(0, 0, dz);
        return a.equals(ground.landing(a)) && b.equals(ground.landing(b));
    }

    // Do not funnel the relay into an isolated pocket on the far side of a cut. Find
    // three steps of runway on that sheet, allowing a sideways dodge between stalks.
    private static boolean runway(Ground ground, BlockPos p, int fx, int fz, int depth, int side) {
        if (depth == 0 || !ground.inGrove(p)) return true;
        for (int turn : TURNS) {
            if (side * turn < 0) continue;
            int dx = turn == 0 ? fx : turn * fz, dz = turn == 0 ? fz : turn * fx;
            var column = p.offset(dx, 0, dz);
            if ((column.getX() >> 4) != (p.getX() >> 4) || (column.getZ() >> 4) != (p.getZ() >> 4)) continue;
            var to = ground.landing(column);
            if (to != null && ground.passage(p, to, dx, dz) && runway(ground, to, fx, fz, depth - 1, turn)) return true;
        }
        return false;
    }

    /** Bounded best-first search to an open lane of the indicated side. Keep the best partial
     * approach when a destination is still loading; recheck the next jump before take-off. */
    static ArrayDeque<Hop> leg(BambooPlan plan, Ground ground, BlockPos start, BambooExitRoute.Step step, int lane) {
        var open = new PriorityQueue<>(Comparator.comparingDouble(Node::score));
        var visited = new boolean[256];
        var closest = new Node(start, null, 0, 0);
        open.add(closest);
        var cell = Cell.at(start.getX(), start.getZ());
        int fx = step.dx(), fz = step.dz();
        int best = 16, budget = 96;
        var trail = new ArrayDeque<Hop>();
        while (!open.isEmpty() && budget-- > 0) {
            var node = open.remove();
            var p = node.pos;
            int x = p.getX() & 15, z = p.getZ() & 15;
            int distance = fx != 0 ? (fx > 0 ? 15 - x : x) : (fz > 0 ? 15 - z : z);
            if (distance < best) {
                best = distance;
                closest = node;
            }
            if (distance == 0) {
                var next = plan == null ? cell.offset(fx, fz) : plan.neighbor(cell, step.axis(), step.sign());
                int face = plan == null ? -1 : plan.faceIndex(step.sign() > 0 ? cell.offset(fx, fz) : cell, step.axis(), step.sign());
                if (face >= 0 && !ground.ready(face)) break;
                var across = p.offset((next.x() - cell.x() - fx) * 16 + fx, 0, (next.z() - cell.z() - fz) * 16 + fz);
                var landing = ground.landing(across);
                if (landing != null && ground.passage(p, landing, fx, fz) && runway(ground, landing, fx, fz, 3, 0)) {
                    closest = node;
                    trail.add(new Hop(p, landing, fx, fz, face));
                    break;
                }
            }
            visited[x + z * 16] = true;
            for (int forward = 1; forward >= -1; forward--) for (int side = -1; side <= 1; side++) {
                int dx = forward * fx + side * fz, dz = forward * fz + side * fx;
                int u = x + dx, v = z + dz;
                if (u < 0 || v < 0 || u > 15 || v > 15 || visited[u + v * 16]) continue;
                var to = ground.landing(p.offset(dx, 0, dz));
                if (to == null || !corners(ground, p, dx, dz) || !ground.passage(p, to, dx, dz)) continue;
                visited[u + v * 16] = true;
                double cost = node.cost + (dx * dz == 0 ? 1 : 1.35) + Math.abs(to.getY() - p.getY()) * .5;
                int lateral = Math.abs((fx != 0 ? v : u) - lane);
                open.add(new Node(to, node, cost, cost + 1.25 * (distance - forward) + .55 * lateral));
            }
        }
        for (var node = closest; node.parent != null; node = node.parent) {
            var p = node.parent.pos;
            trail.addFirst(new Hop(p, node.pos, node.pos.getX() - p.getX(), node.pos.getZ() - p.getZ(), -1));
        }
        return trail;
    }
}
