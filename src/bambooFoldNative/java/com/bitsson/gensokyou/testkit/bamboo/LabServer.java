package com.bitsson.gensokyou.testkit.bamboo;

import com.bitsson.gensokyou.bamboo.FoldSpace;
import com.bitsson.gensokyou.bamboo.FoldWatch;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Point;
import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Cell;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.List;

final class LabServer {
    static boolean watched(ServerPlayer p) { return FoldWatch.watches(p, 65, 32); }
    static int chunks(ServerPlayer p) { return FoldWatch.chunks(p); }
    static int tracked(ServerLevel level) { return FoldWatch.tickets(level); }
    static int faces(ServerPlayer p) { return FoldWatch.faces(p); }
    static boolean ready(ServerPlayer p, Vec3 a, Vec3 b) { return FoldWatch.ready(p, FoldSpace.first(p.level(), a, b)); }

    static String connect(ServerLevel level, Vec3 a, Vec3 b) {
        var cuts = new BambooPlan.Swap(BambooPlan.Axis.X, Cell.at((int) a.x, (int) a.z), Cell.at((int) b.x, (int) b.z), 1);
        var plan = new BambooPlan(1, List.of(), List.of(cuts), true);
        FoldSpace.attach(level, plan);
        return "PASS " + roundTrip(plan, new Point(15.75, 5.5), new Point(1040.75, 517.5))
                + "\n" + roundTrip(plan, new Point(1039.75, 517.5), new Point(16.75, 5.5));
    }

    private static String roundTrip(BambooPlan plan, Point start, Point expected) {
        var out = plan.trace(start, 1, 0);
        var back = plan.trace(out.end(), -1, 0);
        if (!out.end().equals(expected) || !back.end().equals(start) || out.crossings().size() != 1 || back.crossings().size() != 1
                || out.crossings().getFirst().hit().x() != start.x() + .25
                || (out.crossings().getFirst().index() ^ 3) != back.crossings().getFirst().index()) throw new AssertionError(out);
        return start + " -> " + out + " -> " + back;
    }
}
