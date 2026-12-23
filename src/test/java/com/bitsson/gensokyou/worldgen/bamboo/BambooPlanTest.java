package com.bitsson.gensokyou.worldgen.bamboo;

import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Axis;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Point;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Swap;
import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Cell;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.*;

class BambooPlanTest {
    @Test void exactPlaneCornerAndMultipleObliqueCrossingsAreReversible() {
        var plan = new BambooPlan(List.of(), List.of(new Swap(Axis.X, new Cell(1, 0), new Cell(65, 32), 1),
                new Swap(Axis.Z, new Cell(66, 34), new Cell(-4, -7), 2)));
        var start = new Point(15.75, 5.5);
        assertEquals(new Point(1040.75, 517.5), plan.trace(start, 1, 0).end());
        assertEquals(start, plan.trace(plan.trace(start, .25, 0).end(), -.25, 0).end());
        assertEquals(new Point(1041, 512), plan.trace(new Point(15, 0), 2, 0).end());
        assertEquals(new Point(17, 16), plan.trace(new Point(15, 16), 2, 0).end());
        assertEquals(new Point(16, 15), plan.trace(new Point(16, 2), 0, 13).end());
        var whole = plan.trace(start, 40, 40);
        assertEquals(2, whole.crossings().size());
        var sample = start;
        for (int i = 0; i < 160; i++) sample = plan.trace(sample, .25, .25).end();
        assertEquals(whole.end(), sample);
        assertEquals(start, plan.trace(sample, -40, -40).end());
        assertEquals(8, plan.faces().size());
        assertEquals(12, plan.edges().size());
        assertThrows(IllegalArgumentException.class, () -> new BambooPlan(List.of(), List.of(plan.swaps().getFirst(),
                new Swap(Axis.Z, new Cell(1, 1), new Cell(3, 3), 1))));
    }

    @Test void generateTravelReloadAndRejectCorruptData(@TempDir Path dir) throws IOException {
        List<Swap> previous = null;
        for (long seed : new long[]{424242, 987654321}) {
            var layout = new GensokyoLayout(seed);
            layout.enableBambooFolds();
            var planner = new BambooPlanner(layout);
            var result = planner.generate(seed);
            var plan = result.plan();
            assertNotEquals(previous, plan.swaps());
            previous = plan.swaps();
            assertTrue(result.routes().accepted());
            assertEquals(64, result.routes().flights().size());
            assertTrue(plan.edges().size() < result.cells());
            for (var entry : plan.edges().entrySet()) {
                var edge = entry.getKey();
                assertEquals(edge.from(), plan.neighbor(entry.getValue(), edge.axis(), -edge.sign()));
                assertEquals(GensokyoLayout.BambooZone.INTERIOR, layout.bambooZone(edge.from().x(), edge.from().z()));
                assertFalse(plan.groups().getFirst().contains(edge.from()));
            }
            // Enter from the side, loop through the marker twice, leave by turning and take the shortcut.
            var loop = plan.swaps().getFirst();
            double length = (loop.b().x() - loop.a().x()) * 16;
            var marker = new Point(loop.a().x() * 16 + 8, loop.a().z() * 16 + 8);
            var north = marker.add(0, -20);
            assertEquals(marker, plan.trace(north, 0, 20).end());
            assertEquals(marker, plan.trace(marker, 2 * length, 0).end());
            assertEquals(north, plan.trace(marker, 0, -20).end());
            assertEquals(marker.add(length, 0), plan.trace(marker.add(-16, 0), 16, 0).end());

            Path world = dir.resolve(Long.toString(seed));
            BambooStore.save(world, seed, result);
            var reloaded = BambooStore.read(world, seed, planner);
            assertEquals(plan.swaps(), reloaded.plan().swaps());
            assertEquals(plan.groups(), reloaded.plan().groups());
            assertEquals(result.routes(), reloaded.routes());
            var reversed = new GensokyoLayout(seed);
            reversed.enableBambooFolds();
            for (int x = 4100; x > 0; x -= 16) reversed.surfaceHeight(x, 2300, .7);
            assertEquals(plan.edges(), new BambooPlanner(reversed).generate(seed).plan().edges());
            var file = world.resolve(BambooStore.FILE);
            byte[] bytes = Files.readAllBytes(file);
            bytes[16] ^= 1;
            Files.write(file, bytes);
            assertThrows(IOException.class, () -> BambooStore.read(world, seed, planner));
            assertThrows(IOException.class, () -> BambooStore.save(world, seed, result));
            assertArrayEquals(bytes, Files.readAllBytes(file));
            ByteBuffer.wrap(bytes).putInt(999);
            var crc = new CRC32();
            crc.update(bytes, 0, bytes.length - 4);
            ByteBuffer.wrap(bytes).putInt(bytes.length - 4, (int) crc.getValue());
            Files.write(file, bytes);
            assertThrows(IOException.class, () -> BambooStore.read(world, seed, planner));
        }
    }
}
