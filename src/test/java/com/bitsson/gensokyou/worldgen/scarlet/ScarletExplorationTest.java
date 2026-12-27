package com.bitsson.gensokyou.worldgen.scarlet;

import com.bitsson.gensokyou.landmark.LandmarkColors;
import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.forest.dungeon.TreeBeamTrial.Point;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static com.bitsson.gensokyou.worldgen.scarlet.ScarletPuzzle.*;
import static com.bitsson.gensokyou.worldgen.scarlet.ScarletRays.Result.*;
import static org.junit.jupiter.api.Assertions.*;

class ScarletExplorationTest {
    @Test void sealsAndPuzzleLightsBindOnlyTheirOwnTint() throws IOException {
        try (var stream = getClass().getResourceAsStream("/assets/gensokyou/landmark/scarlet_mansion.bin")) {
            assertNotNull(stream);
            var colors = LandmarkColors.read(stream);
            for (var k : ScarletMansion.PLAN.keys()) {
                var pos = ScarletMansion.ORIGIN.offset(k.x(), k.y(), k.z());
                var control = ResourceLocation.parse("gensokyou:scarlet_" + k.puzzle());
                assertNotEquals(LandmarkColors.NO_TINT, colors.colorAt(pos.getX(), pos.getY(), pos.getZ(), control));
                assertEquals(LandmarkColors.NO_TINT, colors.colorAt(pos.getX(), pos.getY(), pos.getZ(),
                        ResourceLocation.parse("gensokyou:landmark_lamp")));
            }
            for (var gate : ScarletMansion.PLAN.gates()) {
                for (var side : new int[][]{gate.front(), gate.back()}) {
                    var pos = ScarletMansion.world(side).above(2);
                    assertNotEquals(LandmarkColors.NO_TINT, colors.colorAt(pos.getX(), pos.getY(), pos.getZ(),
                            ResourceLocation.parse("gensokyou:scarlet_seal")));
                }
            }
        }
    }

    @Test void courtKeepsEveryTileFlatAndInsideTheDecoratingBiome() {
        for (long seed : new long[]{0, -1, 112358, 987654321}) {
            var layout = new GensokyoLayout(seed);
            for (int x = 2032; x <= 2367; x += 16) {
                for (int z = -1248; z <= -961; z += 16) {
                    assertEquals(GensokyoLayout.Region.SCARLET_MANSION, layout.regionAt(x, z));
                    assertFalse(layout.isMistyLake(x, z));
                    assertEquals(96, layout.surfaceHeight(x, z, -1));
                    assertEquals(96, layout.surfaceHeight(x+15, z+15, 1));
                }
            }
        }
    }

    @Test void sequenceRetriesAndIndependentMirrorSealsLatch() {
        int stage = PENDULUM.activate(0, 0);
        assertEquals(stage, PENDULUM.activate(stage, 0));
        assertEquals(0, PENDULUM.activate(stage, 2));
        assertTrue(PENDULUM.solved(PENDULUM.activate(PENDULUM.activate(stage, 1), 2)));
        int mirrors = 0;
        for (int lamp : new int[]{3, 0, 2, 2}) mirrors = MIRROR.activate(mirrors, lamp);
        assertEquals(3, MIRROR.count(mirrors));
        assertTrue(MIRROR.solved(MIRROR.activate(mirrors, 1)));
        int mist = MIST.activate(0, 0);
        assertEquals(0, MIST.activate(mist, 1)); // a second lamp in the same row
        mist = MIST.activate(MIST.activate(mist, 4), 8);
        assertTrue(MIST.solved(MIST.activate(mist, 5)));
    }

    @Test void fastCrossingsUseWholeBodyAndCannotStartBehindTheScreens() {
        var run = new ScarletRays.Run();
        assertEquals(RETRY, run.step(new Point(0, -79, -12), .3, 1.8));
        assertEquals(MOVING, run.step(new Point(-4.2, -79, 16), .3, 1.8));
        assertEquals(RETRY, run.step(new Point(-4.2, -79, 13), .3, 1.8));
        run = new ScarletRays.Run();
        assertEquals(MOVING, run.step(new Point(-5.5, -79, 16), .3, 1.8));
        assertEquals(MOVING, run.step(new Point(-5.5, -79, 13), .3, 1.8));
        assertEquals(RETRY, run.step(new Point(.5, -79, -12), .3, 1.8));
    }
}
