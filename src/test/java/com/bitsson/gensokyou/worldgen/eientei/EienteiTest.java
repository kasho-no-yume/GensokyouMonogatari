package com.bitsson.gensokyou.worldgen.eientei;

import com.bitsson.gensokyou.landmark.LandmarkColors;
import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashSet;

import static com.bitsson.gensokyou.worldgen.eientei.PalacePuzzle.*;
import static org.junit.jupiter.api.Assertions.*;

class EienteiTest {
    @Test void flatDryTilesAndCompleteOutdoorCaps() throws IOException {
        for (long seed : new long[]{0, -1, 112358, 987654321}) {
            var layout = new GensokyoLayout(seed);
            for (int x = 1456; x <= 1839; x += 16) {
                for (int z = 2064; z <= 2543; z += 16) {
                    assertEquals(GensokyoLayout.Region.BAMBOO, layout.regionAt(x, z));
                    assertEquals(80, layout.surfaceHeight(x, z, -1));
                    assertEquals(80, layout.surfaceHeight(x+15, z+15, 1));
                }
            }
        }
        for (String id : new String[]{"courtyard", "grove"}) {
            var b = Eientei.arena(id);
            var panels = Eientei.barrierPanels(id);
            int area = 0;
            for (int i = 0; i < panels.size(); i++) {
                var p = panels.get(i);
                assertFalse(b.intersects(p));
                for (int j = 0; j < i; j++) assertFalse(p.intersects(panels.get(j)));
                area += p.getXSpan()*p.getYSpan()*p.getZSpan();
            }
            assertEquals((b.getXSpan()+2)*(b.getYSpan()+1)*(b.getZSpan()+2)
                    - b.getXSpan()*b.getYSpan()*b.getZSpan(), area);
        }
        var lamp = ResourceLocation.fromNamespaceAndPath("gensokyou", "landmark_lamp");
        try (var stream = getClass().getResourceAsStream("/assets/gensokyou/landmark/eientei.bin")) {
            assertNotNull(stream);
            var colors = LandmarkColors.read(stream);
            for (var k : Eientei.PLAN.keys()) {
                var pos = Eientei.ORIGIN.offset(k.x(), k.y(), k.z());
                var control = ResourceLocation.parse("gensokyou:eientei_" + k.puzzle());
                assertNotEquals(LandmarkColors.NO_TINT, colors.colorAt(pos.getX(), pos.getY(), pos.getZ(), control));
                assertEquals(LandmarkColors.NO_TINT, colors.colorAt(pos.getX(), pos.getY(), pos.getZ(), lamp));
            }
            for (var gate : Eientei.PLAN.gates()) {
                for (var side : new int[][]{gate.front(), gate.back()}) {
                    var pos = Eientei.world(side).above(2);
                    assertNotEquals(LandmarkColors.NO_TINT, colors.colorAt(pos.getX(), pos.getY(), pos.getZ(),
                            ResourceLocation.parse("gensokyou:eientei_seal")));
                }
            }
        }
    }

    @Test void allDialsAreRecoverableAndThreeMoonsCanAlign() {
        int mixture = 0;
        for (int i : new int[]{1, 2, 3, 4, 2, 4, 2, 0, 2, 0, 2, 2, 2}) mixture = MEDICINE.activate(mixture, i);
        assertTrue(MEDICINE.solved(mixture));
        assertEquals(mixture, MEDICINE.activate(mixture, 4));
        var solved = new HashSet<Integer>();
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                for (int k = 0; k < 3; k++) {
                    int state = i | j << 2 | k << 4;
                    if (STARS.solved(state)) solved.add(state);
                }
            }
        }
        assertEquals(1, solved.size());
        for (int n = 0; n < 6; n++) {
            for (int s = 0; s < 64; s++) {
                if ((s & 3) == 3 || (s & 12) == 12 || (s & 48) == 48) continue;
                for (int d = 0; d < 3; d++) if (solved.contains(STARS.activate(s, d))) solved.add(s);
            }
        }
        assertEquals(27, solved.size());
        assertEquals(0, DRAGON.activate(DRAGON.activate(0, 3), 1));
        assertEquals(1, BRANCH.count(BRANCH.activate(BRANCH.activate(0, 2), 2)));
    }

    @Test void trapsCatchFlightAndSkippedRowsAndAcceptTimedCrossings() {
        var ears = new PalacePassage.Run(PalacePassage.EARS);
        assertEquals(-1, ears.step(.5, 130, .3, 0));
        ears = new PalacePassage.Run(PalacePassage.EARS);
        assertEquals(0, ears.step(10.5, 155, .3, 0));
        assertEquals(-1, ears.step(10.5, 130, .3, 1));
        var fire = new PalacePassage.Run(PalacePassage.ROBE);
        assertEquals(0, fire.step(.5, 87, .3, 0));
        assertEquals(-1, fire.step(.5, 69, .3, 60));
        fire = new PalacePassage.Run(PalacePassage.ROBE);
        assertEquals(0, fire.step(.5, 87, .3, 0));
        assertEquals(1, fire.step(.5, 70, .3, 15));
        assertEquals(2, fire.step(.5, 56, .3, 55));
        assertEquals(3, fire.step(.5, 42, .3, 95));
    }
}
