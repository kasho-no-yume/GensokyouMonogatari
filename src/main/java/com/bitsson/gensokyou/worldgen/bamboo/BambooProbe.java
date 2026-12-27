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
import java.util.ArrayList;
import java.util.Map;

/** The worldgen probe checks every directed seam against the actual router without generating the grove. */
public final class BambooProbe {
    private BambooProbe() {}

    private static void verifyFloor(ServerLevel level, GensokyoLayout layout, BambooPlan plan) {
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
    }

    public static void verify(ServerLevel level, GensokyoLayout layout) throws IOException {
        var plan = BambooGrove.plan(level);
        if (plan == null) throw new AssertionError("No saved bamboo plan");
        var routes = BambooGrove.routes(level);
        if (!routes.accepted()) throw new AssertionError("Too many straight flights");
        var dir = level.getServer().getWorldPath(LevelResource.ROOT).resolve("gensokyo-layout-exports");
        Files.createDirectories(dir);
        var file = dir.resolve("bamboo-routes-" + level.getSeed() + ".json");
        var planner = new BambooPlanner(layout);
        var coverage = new ArrayList<BambooCoverage>();
        for (int size = 1; size <= BambooPlan.MAX_NODE_SIZE_CHUNKS; size++) {
            var result = size == plan.nodeSizeChunks() ? planner.verify(plan, 0) : planner.generate(level.getSeed(), size);
            verifyFloor(level, layout, result.plan());
            var census = BambooCoverage.measure(planner, result);
            coverage.add(census);
            System.out.println("GENSOKYO_BAMBOO_COVERAGE seed=" + level.getSeed() + " pairedColumns="
                    + 16 * result.plan().edges().size() + " " + census);
        }
        try (var writer = Files.newBufferedWriter(file)) {
            new com.google.gson.GsonBuilder().serializeNulls().create().toJson(Map.of("seed", level.getSeed(),
                    "nodeSizeChunks", plan.nodeSizeChunks(), "faces", plan.faces(), "groups", plan.groups(), "routes", routes,
                    "coverage", coverage), writer);
        }
        System.out.println("GENSOKYO_BAMBOO_PROBE PASS seed=" + level.getSeed() + " nodeSizeChunks=" + plan.nodeSizeChunks()
                + " swaps=" + plan.swaps().size()
                + " edges=" + plan.edges().size() + " pairedColumns=" + 16 * plan.edges().size()
                + " missedIn=" + routes.missedIn() + " missedOut=" + routes.missedOut() + " routes=" + file);
    }

    private static DensityFunction.SinglePointContext column(Cell cell, Axis axis, int normal, int along) {
        return new DensityFunction.SinglePointContext(cell.x() * 16 + (axis == Axis.X ? normal : along), 0,
                cell.z() * 16 + (axis == Axis.X ? along : normal));
    }
}
