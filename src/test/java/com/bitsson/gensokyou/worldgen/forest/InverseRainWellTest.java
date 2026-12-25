package com.bitsson.gensokyou.worldgen.forest;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;

import static com.bitsson.gensokyou.worldgen.forest.InverseRainWell.*;
import static com.bitsson.gensokyou.worldgen.forest.InverseRainWell.Result.*;
import static org.junit.jupiter.api.Assertions.*;

class InverseRainWellTest {
    private static AABB body(double x, double y, double z) {
        return new AABB(x - .3, y, z - .3, x + .3, y + 1.8, z + .3);
    }

    private static AABB at(BlockPos p) { return body(p.getX() + .5, p.getY(), p.getZ() + .5); }

    @Test void shelvesAndHazardsFitTheActualPieces() throws Exception {
        String base = "/data/gensokyou/forest_landmarks/inverse_rain_v2/";
        try (var source = new InputStreamReader(getClass().getResourceAsStream(base + "anchors.json"), StandardCharsets.UTF_8);
             var layout = new InputStreamReader(getClass().getResourceAsStream(base + "layout.json"), StandardCharsets.UTF_8)) {
            var anchors = InverseRainAnchors.read(source);
            verify(anchors);
            var solid = new HashSet<BlockPos>();
            for (var part : ForestSiteManifest.readInverseRain(layout).pieces()) {
                if (part.y() > 64 || part.y() + 32 < 35) continue;
                try (var in = getClass().getResourceAsStream("/data/gensokyou/structure/" + part.template().getPath() + ".nbt")) {
                    var nbt = NbtIo.readCompressed(in, NbtAccounter.create(32L << 20));
                    var states = nbt.getList("palette", Tag.TAG_COMPOUND);
                    var blocks = nbt.getList("blocks", Tag.TAG_COMPOUND);
                    for (int i = 0; i < blocks.size(); i++) {
                        var cell = blocks.getCompound(i);
                        if (states.getCompound(cell.getInt("state")).getString("Name").equals("minecraft:air")) continue;
                        var p = cell.getList("pos", Tag.TAG_INT);
                        solid.add(part.pivot(BlockPos.ZERO).offset(p.getInt(0), p.getInt(1), p.getInt(2)));
                    }
                }
            }
            for (var p : InverseRainSteps.CELLS.keySet()) {
                assertFalse(anchors.volumes().get("flight").intersects(new AABB(p)), p.toString());
                assertTrue(solid.add(p), "Shelf replaces " + p);
            }
            for (var veil : VEILS) {
                for (var p : BlockPos.betweenClosed(BlockPos.containing(veil.minX, veil.minY, veil.minZ),
                        BlockPos.containing(veil.maxX, veil.maxY, veil.maxZ))) if (veil.intersects(new AABB(p)))
                    assertFalse(solid.contains(p), "Veil embedded in " + p);
                for (var p : LANDINGS) assertFalse(veil.intersects(at(p)), "Unsafe rest " + p);
            }
        }
    }

    @Test void rapidAscentSweepsThroughTheAirStartAndBothGatesButMustStillTurnIntoTheCourt() {
        var run = new Run();
        assertEquals(NONE, run.step(body(.5, 24, .5), 20, 1));
        assertEquals(START, run.step(body(.5, 33, .5), 21, 1));
        assertEquals(GATE, run.step(body(.5, 42, .5), 22, 1));
        assertEquals(GATE, run.step(body(.5, 52, .5), 23, 1));
        assertEquals(NONE, run.step(body(.5, 62, .5), 24, 1));
        assertEquals(NONE, run.step(body(.5, 66, .5), 25, 1));
        assertEquals(COMPLETE, run.step(body(10, 66, .5), 26, 1));
        assertEquals(Trial.OFF, run.trial());
    }

    @Test void flightCanWeaveThroughAllThreeLiveOpeningsWithOrWithoutDrift() {
        for (double drift : List.of(0., .46, -.46)) {
            var run = new Run();
            for (int i = 0; i < WARNING; i++) run.step(body(-1, 30, .5), i, 0);
            assertEquals(GATE, run.step(body(-1 + drift, 39, .5), 60, 0));
            run.step(body(2, 45, .5), 61, 0);
            assertEquals(GATE, run.step(body(2 + drift, 53, .5), 62, 0));
            run.step(body(-1, 55, .5), 63, 0);
            run.step(body(-1 + drift, 64, .5), 64, 0);
            assertEquals(COMPLETE, run.step(body(6.5, 64, .5), 65, 0));
        }
    }

    @Test void aWholeBodyHitOutranksCreditAndARetryResumesAtTheLastSafeGate() {
        var run = new Run();
        assertEquals(START, run.step(at(ENTRY), 0, 12));
        run.step(body(7, 33, -10), 1, 12);
        run.step(body(1.5, 36, -11), 2, 12);
        assertEquals(GATE, run.step(at(FIRST), 3, 12));
        for (int i = 4; i < WARNING; i++) run.step(at(FIRST), i, 12);
        run.step(body(-4, 42, -3), 60, 12);
        run.step(body(1.25, 46, .5), 61, 12);
        // Only the left shoulder, mid-tick. Both endpoints and the centre line miss the curtain.
        assertEquals(HIT, run.step(body(1.25, 54, .5), 62, 12));
        assertEquals(Trial.OFF, run.trial());
        run.retry(at(FIRST), 62, 13, 1);
        assertEquals(1, run.trial().passed());
        run.step(body(-4, 42, -3), 63, 13);
        run.step(body(1.25, 46, .5), 64, 13);
        assertEquals(GATE, run.step(body(1.25, 54, .5), 65, 13));
        assertEquals(2, run.trial().passed());
        assertEquals(NONE, run.step(body(.5, 63, .5), 66, 13));
        assertEquals(COMPLETE, run.step(at(RETURN), 67, 13));
    }

    @Test void theHeadCountsEvenWhenTheFeetStopBelowTheCurtain() {
        for (int t : new int[]{59, 60, 139, 140, 180}) {
            var run = new Run();
            for (int i = 0; i < t; i++) run.step(body(.5, 30, .5), i, 7);
            assertEquals(t == 60 || t == 139 ? HIT : NONE, run.step(body(.5, 34.7, .5), t, 7));
        }
    }

    @Test void aShortTeleportMissingTickFallOrOutsideDetourEndsTheRunEvenAfterBothGates() {
        for (int mode = 0; mode < 5; mode++) {
            var run = new Run();
            run.step(body(.5, 30, .5), 0, 5);
            run.step(body(.5, 40, .5), 1, 5);
            run.step(body(.5, 48, .5), 2, 5);
            run.step(body(.5, 56, .5), 3, 5);
            assertEquals(2, run.trial().passed());
            switch (mode) {
                case 0 -> assertEquals(LOST, run.step(body(.5, 57, .5), 4, 6));
                case 1 -> assertEquals(LOST, run.step(body(.5, 57, .5), 5, 5));
                case 2 -> {
                    run.step(body(10, 56, .5), 4, 5);
                    assertEquals(LOST, run.step(body(16, 57, .5), 5, 5));
                }
                case 3 -> {
                    int t = 4;
                    for (int y = 54; y >= 26; y -= 2) run.step(body(.5, y, .5), t++, 5);
                    assertEquals(LOST, run.step(body(.5, 24, .5), t, 5));
                }
                case 4 -> assertEquals(LOST, run.step(at(EXIT), 4, 5));
            }
            assertEquals(Trial.OFF, run.trial());
            assertEquals(NONE, run.step(at(EXIT), 25, 6));
        }
    }

    @Test void arrivingAtTheTopOrRejoiningMidFlightCannotInheritAnotherRun() {
        var visitor = new Run();
        assertEquals(NONE, visitor.step(at(EXIT), 1, 0));
        assertEquals(NONE, visitor.step(at(RETURN), 2, 0));
        var rejoined = new Run();
        for (int i = 0; i <= 12; i++) assertEquals(NONE, rejoined.step(body(.5, 40 + i * 2, .5), i, 0));
        assertEquals(NONE, rejoined.step(at(RETURN), 13, 0));
        assertEquals(START, rejoined.step(at(ENTRY), 14, 1));
        assertEquals(Trial.OFF, visitor.trial());
    }

    @Test void missingOnlyTheLowBandAlongTheEastEdgeCannotBeRepairedByEnteringTheUpperOne() {
        var run = new Run();
        assertEquals(START, run.step(at(ENTRY), 0, 1));
        run.step(body(15, 33, -3), 1, 1);
        run.step(body(15, 41, -3), 2, 1);
        run.step(body(12, 48, -3), 3, 1);
        run.step(body(10, 55, -2), 4, 1);
        assertEquals(NONE, run.step(at(RETURN), 5, 1));
        assertEquals(new Trial(0, 0), run.trial());
    }
}
