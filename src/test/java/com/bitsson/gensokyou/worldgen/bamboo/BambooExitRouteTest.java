package com.bitsson.gensokyou.worldgen.bamboo;

import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Point;
import com.bitsson.gensokyou.worldgen.eientei.Eientei;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BambooExitRouteTest {
    @ParameterizedTest
    @CsvSource({"424242,0", "424242,1", "987654321,2", "424242,3", "987654321,4"})
    void everyDirectionWalksOneStepCloserToAnotherLandBiome(long seed, int size) {
        var layout = new GensokyoLayout(seed);
        var plan = size == 0 ? new BambooPlan(1, List.of(), List.of()) : new BambooPlanner(layout).generate(seed, size).plan();
        var route = new BambooExitRoute(layout, plan);
        int coast = 0, folded = 0, exits = 0;
        int limit = GensokyoLayout.ISLAND_RADIUS / 16;
        for (int cx = -limit; cx < limit; cx++) for (int cz = -limit; cz < limit; cz++) {
            var zone = layout.bambooZone(cx, cz);
            int x = cx * 16 + 8, z = cz * 16 + 8;
            if (zone == GensokyoLayout.BambooZone.OUTSIDE || GensokyoLayout.inEientei(x, z, 0)) continue;
            var step = route.step(x, z);
            assertNotNull(step, () -> "No way out at " + x + "," + z);
            if (zone == GensokyoLayout.BambooZone.COAST) coast++;
            var walk = plan.trace(new Point(x, z), step.dx() * 16, step.dz() * 16);
            folded += walk.crossings().size();
            int nx = (int) walk.end().x(), nz = (int) walk.end().z();
            assertFalse(GensokyoLayout.inEientei(nx, nz, 0));
            if (step.remaining() == 1) {
                assertNotNull(layout.regionAt(nx, nz), "river exit");
                assertNotEquals(GensokyoLayout.Region.BAMBOO, layout.regionAt(nx, nz));
                assertTrue(layout.surfaceHeight(nx, nz, 0) > GensokyoLayout.SEA_LEVEL);
                exits++;
            } else {
                assertEquals(step.remaining() - 1, route.step(nx, nz).remaining());
            }
        }
        assertTrue(coast > 0 && exits > 0);
        assertEquals(size != 0, folded > 0);

        var gate = Eientei.SOUTH_GATE;
        assertNull(route.step(gate.getX(), gate.getZ() - 1));
        assertNull(route.step(gate.getX() + 24, gate.getZ() + 2));
        for (int z = gate.getZ() + 1; z <= GensokyoLayout.EIENTEI_MAX_Z; z++) {
            assertEquals(1, route.step(gate.getX(), z).dz());
        }
        assertNotNull(route.step(gate.getX(), GensokyoLayout.EIENTEI_MAX_Z + 1));
    }
}
