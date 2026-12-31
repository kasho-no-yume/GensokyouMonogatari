package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.gameplay.ProgramCollisionSweep;
import com.bitsson.gensokyou.danmaku.program.server.DanmakuWorldRuntime.MemberId;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;

/** Diagnostic distance on the exact clipped narrow-phase segments. Never consulted by gameplay or advice. */
final class PlaytestMargin {
    static final String MODEL = "NARROW_PHASE_RADIUS_SLACK_V1";
    record Witness(MemberId member, String player, String profile, double radius, double distance, double margin,
                   Box targetBox, List<PlaytestCollision.Segment> segments) {}
    record Sample(int version, String model, int evaluatedPairs, int evaluatedSegments, int unresolvedMembers, Witness minimum) {}
    private int pairs, segments, unresolved;
    private Witness minimum;
    void clear() { pairs = segments = unresolved = 0; minimum = null; }
    void unresolved() { unresolved++; }
    Sample sample() { return new Sample(1, MODEL, pairs, segments, unresolved, minimum); }

    void measure(MemberId member, String player, AABB target, double radius, boolean laser, List<ProgramCollisionSweep.Segment> sweep) {
        pairs++; segments += sweep.size();
        double distance = sweep.stream().mapToDouble(s -> distance(s.from(), s.until(), target, laser)).min().orElseThrow();
        double margin = distance - radius;
        if (minimum != null && (margin > minimum.margin() || margin == minimum.margin()
                && key(member, player).compareTo(key(minimum.member(), minimum.player())) >= 0)) return;
        minimum = new Witness(member, player, laser ? "LASER" : "PROJECTILE", radius, distance, margin, new Box(target),
                sweep.stream().map(s -> new PlaytestCollision.Segment(PlaytestCollision.vector(s.from()), PlaytestCollision.vector(s.until()))).toList());
    }
    private static String key(MemberId id, String player) { return String.format(Locale.ROOT, "%020d/%020d/%010d/%s", id.group(), id.batch(), id.index(), player); }

    /** Minimum Euclidean (sphere) or L-infinity (radius-inflated ray box) distance; inside the box is zero. */
    static double distance(Vec3 from, Vec3 until, AABB box, boolean laser) {
        double[] a = {from.x, from.y, from.z}, d = {until.x - from.x, until.y - from.y, until.z - from.z};
        double[] lo = {box.minX, box.minY, box.minZ}, hi = {box.maxX, box.maxY, box.maxZ};
        if (laser) {
            // The maximum of seven affine functions is convex. Its minimum is at an end or an intersection.
            double[] offsets = {0, lo[0]-a[0], a[0]-hi[0], lo[1]-a[1], a[1]-hi[1], lo[2]-a[2], a[2]-hi[2]};
            double[] slopes = {0, -d[0], d[0], -d[1], d[1], -d[2], d[2]};
            double best = Math.min(maximum(offsets, slopes, 0), maximum(offsets, slopes, 1));
            for (int i = 0; i < offsets.length; i++) for (int j = i + 1; j < offsets.length; j++) {
                double delta = slopes[i] - slopes[j];
                if (delta == 0) continue;
                double t = (offsets[j] - offsets[i]) / delta;
                if (t > 0 && t < 1) best = Math.min(best, maximum(offsets, slopes, t));
            }
            return best;
        }
        var cuts = new ArrayList<Double>(List.of(0D, 1D));
        for (int axis = 0; axis < 3; axis++) if (d[axis] != 0) for (double plane : new double[]{lo[axis], hi[axis]}) {
            double t = (plane - a[axis]) / d[axis]; if (t > 0 && t < 1) cuts.add(t);
        }
        cuts.sort(Double::compare);
        double best = Double.POSITIVE_INFINITY;
        for (int i = 1; i < cuts.size(); i++) {
            double low = cuts.get(i-1), high = cuts.get(i), middle = (low+high)/2, aa = 0, bb = 0;
            for (int axis = 0; axis < 3; axis++) {
                double p = a[axis]+d[axis]*middle;
                if (p >= lo[axis] && p <= hi[axis]) continue;
                double offset = a[axis] - (p < lo[axis] ? lo[axis] : hi[axis]);
                aa += d[axis]*d[axis]; bb += d[axis]*offset;
            }
            double t = aa == 0 ? low : Math.max(low, Math.min(high, -bb/aa));
            double squared = 0;
            for (int axis = 0; axis < 3; axis++) {
                double p = a[axis]+d[axis]*t, gap = Math.max(lo[axis]-p, Math.max(0, p-hi[axis])); squared += gap*gap;
            }
            best = Math.min(best, squared);
        }
        return Math.sqrt(best);
    }
    private static double maximum(double[] offsets, double[] slopes, double t) {
        double result = 0; for (int i = 0; i < offsets.length; i++) result = Math.max(result, offsets[i]+slopes[i]*t); return result;
    }
}
