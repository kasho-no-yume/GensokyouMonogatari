package com.bitsson.gensokyou.worldgen.bamboo;

import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Axis;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Edge;
import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Cell;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;

/** The worldgen probe checks every directed seam against the actual router without generating the grove. */
public final class BambooProbe {
    private BambooProbe() {}

    public static void verify(ServerLevel level, GensokyoLayout layout) throws IOException {
        var plan = BambooGrove.plan(level);
        if (plan == null) throw new AssertionError("No saved bamboo plan");
        var router = level.getChunkSource().randomState().router();
        for (var e : plan.edges().entrySet()) {
            Edge edge = e.getKey();
            Cell from = edge.from(), to = e.getValue();
            if (layout.bambooZone(from.x(), from.z()) != GensokyoLayout.BambooZone.INTERIOR
                    || !from.equals(plan.neighbor(to, edge.axis(), -edge.sign()))
                    || plan.groups().stream().anyMatch(group -> group.contains(from)))
                throw new AssertionError("Invalid folded edge " + e);
            for (int i = 0; i < 16; i++) {
                int near = edge.sign() > 0 ? 15 : 0;
                var a = column(from, edge.axis(), near, i);
                var b = column(to, edge.axis(), 15 - near, i);
                if (router.finalDensity().compute(a) != 80 || router.finalDensity().compute(b) != 80
                        || router.initialDensityWithoutJaggedness().compute(a) != 80)
                    throw new AssertionError("Unequal seam floors at " + e + " column " + i);
            }
        }
        var routes = BambooGrove.routes(level);
        if (!routes.accepted()) throw new AssertionError("Too many straight flights");
        var dir = level.getServer().getWorldPath(LevelResource.ROOT).resolve("gensokyo-layout-exports");
        Files.createDirectories(dir);
        var file = dir.resolve("bamboo-routes-" + level.getSeed() + ".json");
        try (var writer = Files.newBufferedWriter(file)) {
            new com.google.gson.GsonBuilder().serializeNulls().create().toJson(Map.of("seed", level.getSeed(),
                    "faces", plan.faces(), "groups", plan.groups(), "routes", routes), writer);
        }
        System.out.println("GENSOKYO_BAMBOO_PROBE PASS seed=" + level.getSeed() + " swaps=" + plan.swaps().size()
                + " edges=" + plan.edges().size() + " pairedColumns=" + 16 * plan.edges().size()
                + " missedIn=" + routes.missedIn() + " missedOut=" + routes.missedOut() + " routes=" + file);
    }

    private static DensityFunction.SinglePointContext column(Cell cell, Axis axis, int normal, int along) {
        return new DensityFunction.SinglePointContext(cell.x() * 16 + (axis == Axis.X ? normal : along), 0,
                cell.z() * 16 + (axis == Axis.X ? along : normal));
    }
}
