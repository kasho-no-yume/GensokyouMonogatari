package com.bitsson.gensokyou.worldgen.bamboo;

import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Axis;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Point;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Swap;
import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Cell;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.*;

class BambooPlanTest {
    @Test void exactPlaneCornerAndMultipleObliqueCrossingsAreReversible() {
        var plan = new BambooPlan(1, List.of(), List.of(new Swap(Axis.X, new Cell(1, 0), new Cell(65, 32), 1),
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
        assertThrows(IllegalArgumentException.class, () -> new BambooPlan(1, List.of(), List.of(plan.swaps().getFirst(),
                new Swap(Axis.Z, new Cell(1, 1), new Cell(3, 3), 1))));
    }

    @Test void wideNodeAtNegativeCoordinatesKeepsItsInternalEdgesAndOffset() {
        assertEquals(new Cell(-3, -6), new Cell(-1, -4).nodeOrigin(3));
        var a = new Cell(0, -3);
        var b = new Cell(12, 6);
        var plan = new BambooPlan(3, List.of(), List.of(new Swap(Axis.X, a, b, 3)));
        for (int along : new int[]{0, 15, 16, 34, 47}) {
            var start = new Point(-40, -48 + along);
            assertEquals(start.add(39, 0), plan.trace(start, 39, 0).end());
            var end = plan.trace(start, 41, 0).end();
            assertEquals(new Point(193, 96 + along), end);
            assertEquals(start, plan.trace(end, -41, 0).end());
        }
        assertEquals(new Point(1, 0), plan.trace(new Point(-1, 0), 2, 0).end());
        assertThrows(IllegalArgumentException.class, () -> new BambooPlan(3, List.of(), List.of(new Swap(Axis.X, a, b, 2))));
        assertThrows(IllegalArgumentException.class, () -> new BambooPlan(3, List.of(), List.of(new Swap(Axis.X, a, b.offset(0, 1), 3))));
    }

    @Test void staggeredJunctionChoosesOneFaceEvenOnSplitAndReturn() {
        var cuts = List.of(new Swap(Axis.X, new Cell(0, 0), new Cell(16, 0), 8),
                new Swap(Axis.Z, new Cell(0, 4), new Cell(16, 4), 8));
        var plan = new BambooPlan(1, List.of(), cuts, true);
        for (int direction : new int[]{-1, 1}) {
            var start = new Point(-2, 64 - 2 * direction);
            var whole = plan.trace(start, 4, 4 * direction);
            assertEquals(1, whole.crossings().size());
            assertEquals(Axis.X, whole.crossings().getFirst().face().axis());
            var middle = plan.trace(start, 2, 2 * direction).end();
            assertEquals(whole.end(), plan.trace(middle, 2, 2 * direction).end());
            assertEquals(start, plan.trace(whole.end(), -4, -4 * direction).end());
        }
        assertEquals(new Point(256, 65), plan.trace(new Point(0, 63), 0, 2).end());
        assertThrows(IllegalArgumentException.class, () -> new BambooPlan(1, List.of(), List.of(cuts.getFirst(),
                new Swap(Axis.Z, new Cell(-1, 4), new Cell(16, 4), 8)), true));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4})
    void generateTravelReloadAndRejectCorruptData(int size, @TempDir Path dir) throws IOException {
        List<Swap> previous = null;
        for (long seed : new long[]{424242, 987654321}) {
            var layout = new GensokyoLayout(seed);
            layout.enableBambooFolds();
            var planner = new BambooPlanner(layout);
            var result = planner.generate(seed, size);
            var plan = result.plan();
            assertEquals(size, plan.nodeSizeChunks());
            assertNotEquals(previous, plan.swaps());
            previous = plan.swaps();
            assertTrue(result.routes().accepted());
            assertEquals(64, result.routes().flights().size());
            var coverage = BambooCoverage.measure(planner, result);
            assertEquals(result.eligibleNodes(), coverage.degreeCounts().stream().mapToInt(Integer::intValue).sum());
            assertTrue(Math.abs(result.directions() - 2 * result.eligibleNodes()) <= 2);
            assertTrue(coverage.mergedSwaps() < coverage.singleEdgeSwaps());
            for (var sample : coverage.straight()) {
                assertEquals(0, sample.misses());
                assertTrue(sample.firstHitBlocks().keySet().stream().allMatch(distance -> distance <= 24 * size));
            }
            checkShortRuns(planner, plan);
            var protectedArea = plan.groups().getFirst();
            assertTrue(protectedArea.contains(Cell.at(GensokyoLayout.EIENTEI_MIN_X - 16, GensokyoLayout.EIENTEI_MIN_Z - 16)));
            assertTrue(protectedArea.contains(Cell.at(GensokyoLayout.EIENTEI_MAX_X + 16, GensokyoLayout.EIENTEI_MAX_Z + 16)));
            for (var face : plan.faces()) {
                int width = size * 16;
                for (int value : new int[]{face.plane(), face.low(), face.high(), face.dx(), face.dz()})
                    assertEquals(0, value % width);
            }
            for (var entry : plan.edges().entrySet()) {
                var edge = entry.getKey();
                assertEquals(edge.from(), plan.neighbor(entry.getValue(), edge.axis(), -edge.sign()));
                var origin = edge.from().nodeOrigin(size);
                assertNotEquals(origin, edge.axis().advance(edge.from(), edge.sign()).nodeOrigin(size));
                for (int dx = 0; dx < size; dx++) for (int dz = 0; dz < size; dz++) {
                    var cell = origin.offset(dx, dz);
                    assertEquals(GensokyoLayout.BambooZone.INTERIOR, layout.bambooZone(cell.x(), cell.z()));
                    assertFalse(protectedArea.contains(cell));
                }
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
            assertEquals(size, reloaded.plan().nodeSizeChunks());
            assertEquals(plan.swaps(), reloaded.plan().swaps());
            assertEquals(plan.groups(), reloaded.plan().groups());
            assertEquals(result.routes(), reloaded.routes());
            var reversed = new GensokyoLayout(seed);
            reversed.enableBambooFolds();
            for (int x = 4100; x > 0; x -= 16) reversed.surfaceHeight(x, 2300, .7);
            assertEquals(plan.edges(), new BambooPlanner(reversed).generate(seed, size).plan().edges());
            var file = world.resolve(BambooStore.FILE);
            byte[] bytes = Files.readAllBytes(file);
            bytes[16] ^= 1;
            Files.write(file, bytes);
            assertThrows(IOException.class, () -> BambooStore.read(world, seed, planner));
            assertThrows(IOException.class, () -> BambooStore.save(world, seed, result));
            assertArrayEquals(bytes, Files.readAllBytes(file));
            ByteBuffer.wrap(bytes).putInt(999);
            writeWithChecksum(file, bytes);
            assertThrows(IOException.class, () -> BambooStore.read(world, seed, planner));
        }
    }

    private static void checkShortRuns(BambooPlanner planner, BambooPlan plan) {
        int size = plan.nodeSizeChunks();
        var nodes = planner.eligibleNodes(size, plan.groups());
        int runs = 0;
        for (Cell node : nodes) {
            var start = new Point(node.x() * 16 + size * 8, node.z() * 16 + size * 8);
            for (Axis axis : Axis.values()) for (int sign : new int[]{-1, 1}) {
                if (!nodes.contains(axis.advance(node, sign * size)) || !nodes.contains(axis.advance(node, 2 * sign * size))) continue;
                int dx = axis == Axis.X ? 32 * sign * size : 0, dz = axis == Axis.Z ? 32 * sign * size : 0;
                var path = plan.trace(start, dx, dz);
                assertFalse(path.crossings().isEmpty());
                assertEquals(start, plan.trace(path.end(), -dx, -dz).end());
                if (++runs % 97 == 0) {
                    var active = new HashSet<Integer>();
                    plan.forEachExit(start.x(), start.z(), 24 * size, active::add);
                    assertTrue(active.contains(path.crossings().getFirst().index()));
                    assertTrue(active.size() < 20, "Subsequent hidden patches should not be activated");
                    for (int direction : new int[]{-1, 1}) {
                        var diagonal = plan.trace(start, 96 * size, direction * 96 * size);
                        if (!diagonal.crossings().isEmpty()) {
                            var first = diagonal.crossings().getFirst();
                            if (start.distance(first.hit()) <= 24 * size) assertTrue(active.contains(first.index()));
                        }
                        var split = start;
                        for (int i = 0; i < 12; i++) split = plan.trace(split, 8 * size, direction * 8 * size).end();
                        assertEquals(diagonal.end(), split);
                        assertEquals(start, plan.trace(split, -96 * size, -direction * 96 * size).end());
                    }
                }
            }
        }
        assertTrue(runs > 1000);
    }

    @Test void oldTableIsReadInPlaceAndInvalidSavedSizesAreRejected(@TempDir Path dir) throws IOException {
        long seed = 424242;
        var planner = new BambooPlanner(new GensokyoLayout(seed));
        // Older versions allowed only disjoint cuts. Use separate non-touching runs, not a
        // relabelled v3 forest whose T junctions have no representation in the old format.
        var generated = planner.generate(seed, 1).plan();
        var occupied = new HashSet<Cell>();
        var disjoint = new ArrayList<Swap>();
        for (var swap : generated.swaps()) {
            var cells = new ArrayList<Cell>();
            for (var end : List.of(swap.a(), swap.b())) {
                for (int i = 0; i <= Math.min(6, swap.length()); i++) cells.add(swap.axis().slide(end, i));
            }
            if (cells.stream().noneMatch(occupied::contains)) {
                disjoint.add(new Swap(swap.axis(), swap.a(), swap.b(), Math.min(6, swap.length())));
                occupied.addAll(cells);
            }
        }
        var original = planner.verify(new BambooPlan(1, generated.groups(), disjoint), 0);
        BambooStore.save(dir, seed, original);
        var file = dir.resolve(BambooStore.FILE);
        byte[] current = Files.readAllBytes(file);
        // v1 has the same chunk-based payload immediately after the version and seed.
        byte[] legacy = ByteBuffer.allocate(current.length - 1).putInt(1).putLong(seed)
                .put(current, 13, current.length - 13).array();
        writeWithChecksum(file, legacy);
        var old = BambooStore.read(dir, seed, planner);
        assertEquals(1, old.plan().nodeSizeChunks());
        assertEquals(original.plan().faces(), old.plan().faces());
        assertArrayEquals(legacy, Files.readAllBytes(file));
        ByteBuffer.wrap(current).putInt(2);
        writeWithChecksum(file, current);
        assertEquals(original.plan().faces(), BambooStore.read(dir, seed, planner).plan().faces());
        assertArrayEquals(current, Files.readAllBytes(file));
        for (int size : new int[]{0, 5, 3}) {
            current[12] = (byte) size;
            writeWithChecksum(file, current);
            assertThrows(IOException.class, () -> BambooStore.read(dir, seed, planner));
        }
    }

    private static void writeWithChecksum(Path file, byte[] bytes) throws IOException {
        var crc = new CRC32();
        crc.update(bytes, 0, bytes.length - 4);
        ByteBuffer.wrap(bytes).putInt(bytes.length - 4, (int) crc.getValue());
        Files.write(file, bytes);
    }
}
