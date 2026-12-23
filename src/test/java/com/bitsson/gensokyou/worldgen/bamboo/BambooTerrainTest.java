package com.bitsson.gensokyou.worldgen.bamboo;

import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.GensokyoLayout.BambooZone;
import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Cell;
import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Footprint;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BambooTerrainTest {
    @Test void existingDimensionChoosesLegacyBeforeGeneratingUnvisitedBamboo(@TempDir Path level) throws IOException {
        Files.createDirectories(level.resolve("region"));
        Files.createDirectories(level.resolve("data"));
        assertEquals(BambooStore.Mode.NEW, BambooStore.mode(level));
        Files.createFile(level.resolve("region/r.-3.1.mca"));
        assertEquals(BambooStore.Mode.LEGACY, BambooStore.mode(level));
        Files.createFile(level.resolve(BambooStore.FILE));
        assertEquals(BambooStore.Mode.SAVED, BambooStore.mode(level));
    }

    @Test void flatInteriorGradedShoreAndUnchangedNeighboursUseTheSameBiomeGrid() {
        for (long seed : new long[]{424242, 987654321}) {
            var old = new GensokyoLayout(seed);
            var grove = new GensokyoLayout(seed);
            grove.enableBambooFolds();
            var zones = EnumSet.noneOf(BambooZone.class);
            int changed = 0;
            for (int dx : new int[]{-1, 1, 0}) for (int dz : new int[]{-1, 1, 0}) {
                if (dx == 0 && dz == 0) continue;
                double last = 80;
                for (int step = 0; step <= 2600; step++) {
                    int x = 1650 + step * dx, z = 2300 + step * dz;
                    var zone = grove.bambooZone(x >> 4, z >> 4);
                    zones.add(zone);
                    double height = grove.surfaceHeight(x, z, 0);
                    if (grove.regionAt(x, z) != GensokyoLayout.Region.BAMBOO) {
                        assertEquals(old.surfaceHeight(x, z, 0), height);
                    } else {
                        if (zone == BambooZone.INTERIOR) {
                            assertEquals(80, height);
                            assertEquals(80, grove.surfaceHeight(x, z, -1));
                            assertEquals(80, grove.surfaceHeight(x, z, 1));
                            if (Math.abs(old.surfaceHeight(x, z, 0) - height) > 1) changed++;
                        }
                        if (grove.coastDistance(x, z) < 1) assertEquals(63, height, 0.3);
                        assertTrue(Math.abs(height - last) < 2, "slope at " + x + "," + z);
                    }
                    last = height;
                }
            }
            assertEquals(EnumSet.allOf(BambooZone.class), zones);
            assertTrue(changed > 1000);
            assertFalse(old.foldedBamboo());
        }
    }

    @Test void overlappingBuildingsPathAndWideGateMergeWithoutClearingNaturalBuffer() {
        var groups = BambooSites.group(List.of(new Footprint(0, 0, 30, 40), new Footprint(144, 0, 176, 40),
                new Footprint(30, 14, 144, 18), new Footprint(150, 40, 170, 70), new Footprint(300, 10, 320, 12)));
        assertEquals(2, groups.size());
        var connected = groups.getFirst();
        for (int x = 0; x < 176; x++) assertTrue(connected.contains(Cell.at(x, 16)));
        for (int x = 150; x <= 170; x++) assertTrue(connected.contains(Cell.at(x, 86)));
        assertTrue(connected.contains(Cell.at(-16, -16)));
        assertFalse(connected.contains(Cell.at(-17, -16)));
        assertFalse(connected.contains(Cell.at(70, 80)));
        assertTrue(BambooSites.registered().getFirst().contains(Cell.at(1650 + 96, 2300)));
    }
}
