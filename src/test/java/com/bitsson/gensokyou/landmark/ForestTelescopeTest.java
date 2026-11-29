package com.bitsson.gensokyou.landmark;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class ForestTelescopeTest {
    @Test
    void originalAtticUsesOnlyConfirmedSiteMetadataEvenForAnUnloadedRemoteTree() {
        BlockPos marisa = new BlockPos(127, 80, -145);
        BlockPos tree = new BlockPos(12_000, 76, -14_000);
        var origins = Map.of("marisa", marisa, "tree", tree);
        var queried = new ArrayList<String>();
        // No Level or chunk loader is supplied: target resolution must work entirely from metadata.
        var target = ForestTelescope.target(new BlockPos(130, 87, -145), site -> {
            queried.add(site);
            return Optional.ofNullable(origins.get(site));
        });
        assertEquals(Optional.of(tree), target);
        assertEquals(java.util.List.of("marisa", "tree"), queried);
    }

    @Test
    void oldSaveWithoutConfirmedSitesProducesAnEmptyLens() {
        assertTrue(ForestTelescope.target(BlockPos.ZERO, site -> Optional.empty()).isEmpty());
        var marisa = new BlockPos(10, 75, 20);
        assertTrue(ForestTelescope.target(ForestTelescope.position(marisa),
                site -> site.equals("marisa") ? Optional.of(marisa) : Optional.empty()).isEmpty());
    }

    @Test
    void copiedOrMisplacedTelescopeDoesNotRevealTheTarget() {
        var marisa = new BlockPos(10, 75, 20);
        var target = ForestTelescope.target(ForestTelescope.position(marisa).above(), site -> {
            assertEquals("marisa", site, "Invalid markers must not even ask for a tree");
            return Optional.of(marisa);
        });
        assertTrue(target.isEmpty());
    }

    @Test
    void bearingsUseMinecraftYawAndAimAboveTheRealTreeOrigin() {
        BlockPos scope = new BlockPos(0, 80, 0);
        assertEquals(-90, ForestTelescope.bearing(scope, new BlockPos(1000, 80, 0)).yaw(), 1e-8);
        assertEquals(90, ForestTelescope.bearing(scope, new BlockPos(-1000, 80, 0)).yaw(), 1e-8);
        assertEquals(-180, ForestTelescope.bearing(scope, new BlockPos(0, 80, -1000)).yaw(), 1e-8);
        var south = ForestTelescope.bearing(scope, new BlockPos(0, 80, 1000));
        assertEquals(0, south.yaw(), 1e-8);
        assertEquals(-Math.toDegrees(Math.atan2(74.5, 1000)), south.pitch(), 1e-8);
    }

    @Test
    void silhouetteRequiresHorizontalAndVerticalAlignmentAndWrapsAcrossNorth() {
        var bearing = new ForestTelescope.Bearing(179, -8);
        assertTrue(bearing.visible(-179, -8));
        assertEquals(-2, bearing.yawOffset(-179));
        assertFalse(bearing.visible(160, -8));
        assertFalse(bearing.visible(179, 10));
        assertFalse(bearing.visible(Double.NaN, -8));
        assertFalse(bearing.visible(179, Double.POSITIVE_INFINITY));
        assertEquals(-179, ForestTelescope.wrap(181));
    }
}
