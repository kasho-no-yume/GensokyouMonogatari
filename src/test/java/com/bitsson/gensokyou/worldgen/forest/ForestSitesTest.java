package com.bitsson.gensokyou.worldgen.forest;

import com.bitsson.gensokyou.landmark.LandmarkColors;
import com.bitsson.gensokyou.landmark.LocalLandmarkColors;
import com.bitsson.gensokyou.landmark.VillageColorIndex;
import com.bitsson.gensokyou.network.ForestSitesSyncPayload;
import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ForestSitesTest {
    static List<ForestSiteManifest.Site> manifest() throws Exception {
        try (var stream = ForestSitesTest.class.getResourceAsStream("/data/gensokyou/forest_landmarks/layout.json")) {
            assertNotNull(stream);
            return ForestSiteManifest.read(new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
    }

    @Test void placementIsStableAcrossSeedsAndManifestOrderAndFitsForest() throws Exception {
        var sites = manifest();
        var reversed = new ArrayList<>(sites); Collections.reverse(reversed);
        for (long seed : new long[]{0, 1, 42, 112358, -728182, Long.MAX_VALUE}) {
            var layout = new GensokyoLayout(seed);
            ForestSitePlan.GroundHeight height = (x, z) -> (int) Math.floor(layout.surfaceHeight(x, z, 0));
            var plan = ForestSitePlan.resolve(seed, layout, sites, height, -64, 320);
            assertEquals(3, plan.size(), "missing site for seed " + seed + ": " + plan.stream().map(p -> p.site().id() + "=" + p.origin()).toList());
            assertEquals(plan, ForestSitePlan.resolve(seed, layout, reversed, height, -64, 320));
            for (var p : plan) {
                assertTrue(p.minY() >= -64 && p.maxY() < 320);
                for (int x = p.minX() - 24; x <= p.maxX() + 24; x += 4)
                    for (int z = p.minZ() - 24; z <= p.maxZ() + 24; z += 4)
                        assertEquals(GensokyoLayout.Region.MAGIC_FOREST, layout.regionAt(x, z));
                assertTrue(p.contains(p.origin()));
                assertTrue(p.contains(new BlockPos(p.minX(), p.minY(), p.minZ())));
                assertFalse(p.contains(new BlockPos(p.minX() - 1, p.origin().getY(), p.minZ())));
                assertFalse(p.contains(new BlockPos(p.origin().getX(), p.maxY() + 1, p.origin().getZ())));
            }
        }
    }

    @Test void wetSteepOrOutOfHeightSitesNeverPublishATarget() throws Exception {
        var sites = manifest(); var layout = new GensokyoLayout(42);
        assertTrue(ForestSitePlan.resolve(42, layout, sites, (x, z) -> 62, -64, 320).isEmpty());
        assertTrue(ForestSitePlan.resolve(42, layout, sites, (x, z) -> x, -64, 320).isEmpty());
        assertTrue(ForestSitePlan.resolve(42, layout, sites, (x, z) -> 100, -64, 110).isEmpty());
    }

    @Test void actualTerrainRejectionTriesTheNextRankedCandidate() throws Exception {
        var sites = manifest(); var layout = new GensokyoLayout(112358);
        ForestSitePlan.GroundHeight terrain = (x, z) -> (int) Math.ceil(layout.surfaceHeight(x, z, 0)) - 1;
        var baseline = ForestSitePlan.resolve(112358, layout, sites, terrain, -64, 320);
        var rejected = baseline.stream().filter(p -> p.site().id().equals("tree")).findFirst().orElseThrow();
        var retried = ForestSitePlan.resolve(112358, layout, sites, terrain, -64, 320, p -> !p.equals(rejected));
        assertEquals(3, retried.size());
        assertNotEquals(rejected.origin(), retried.stream().filter(p -> p.site().id().equals("tree")).findFirst().orElseThrow().origin());
    }

    @Test void savedPlanFreezesDefinitionsAndChunkReceiptsAcrossReload() throws Exception {
        var site = manifest().getFirst();
        var placement = new ForestSitePlan.Placement(site, new BlockPos(-2157, 91, -807));
        var data = new ForestSiteData(); assertFalse(data.planned());
        data.plan(List.of(placement));
        long key = ChunkPos.asLong(-137, -52); data.mark(key); data.mark(key);
        var copy = ForestSiteData.load(data.save(new CompoundTag(), null), null);
        assertTrue(copy.planned()); assertTrue(copy.placed(key)); assertFalse(copy.placed(key + 1));
        assertEquals(data.sites(), copy.sites());
        assertThrows(IllegalStateException.class, () -> copy.plan(List.of()));
        var absent = new ForestSiteData(); absent.plan(List.of());
        assertTrue(ForestSiteData.load(absent.save(new CompoundTag(), null), null).planned());
        assertTrue(ForestSiteData.load(absent.save(new CompoundTag(), null), null).sites().isEmpty());
    }

    @Test void colorsAndDescriptorsUseWholeSiteBoundsMinimumNotFloorOrigin() throws Exception {
        var placements = manifest().stream().map(s -> new ForestSitePlan.Placement(s, new BlockPos(-2507, 88, -913))).toList();
        var payload = ForestSitesSyncPayload.of(placements);
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            ForestSitesSyncPayload.STREAM_CODEC.encode(buffer, payload);
            assertEquals(payload, ForestSitesSyncPayload.STREAM_CODEC.decode(buffer));
        } finally { buffer.release(); }
        for (var p : placements) {
            String path = "/assets/gensokyou/landmark/forest/" + p.site().id() + ".local.bin";
            try (var in = getClass().getResourceAsStream(path)) {
                assertNotNull(in, path);
                var colors = LocalLandmarkColors.read(in);
                assertEquals(p.site().bounds().sizeX(), colors.sizeX());
                assertEquals(p.site().bounds().sizeY(), colors.sizeY());
                assertEquals(p.site().bounds().sizeZ(), colors.sizeZ());
                var entry = ForestSitesSyncPayload.of(List.of(p));
                var index = new VillageColorIndex(entry.instances(), id -> colors);
                int found = 0;
                var materialColors = new java.util.HashMap<String, java.util.Set<Integer>>();
                for (int x = 0; x < colors.sizeX(); x += 2) for (int y = 0; y < colors.sizeY(); y += 2) for (int z = 0; z < colors.sizeZ(); z += 2) {
                    for (String material : new String[]{"wood", "brick", "tile", "lamp", "wall"}) {
                        var block = ResourceLocation.parse("gensokyou:landmark_" + material);
                        int wx = p.minX() + x, wy = p.minY() + y, wz = p.minZ() + z;
                        int expected = colors.colorAtWorld(wx, wy, wz, p.minX(), p.minY(), p.minZ(), Rotation.NONE, -1, block);
                        assertEquals(expected, index.colorAt(wx, wy, wz, block));
                        if (expected != LandmarkColors.NO_TINT) {
                            assertEquals(0xFF, expected >>> 24); found++;
                            materialColors.computeIfAbsent(material, k -> new java.util.HashSet<>()).add(expected);
                        }
                    }
                }
                assertTrue(found > 20, "no colors for " + p.site().id());
                assertTrue(materialColors.values().stream().anyMatch(c -> c.size() > 1), "multiple colors per block must survive");
            }
        }
    }

    @Test void malformedManifestIsRejectedBeforeTerrainCanBeChanged() {
        assertThrows(RuntimeException.class, () -> ForestSiteManifest.read(new StringReader("{\"sites\":[]}")));
        assertThrows(IllegalArgumentException.class, () -> new ForestSiteManifest.Bounds(-100, -3, -10, 10, 20, 10));
        assertThrows(IllegalArgumentException.class, () -> new ForestSiteManifest.Piece(ResourceLocation.parse("minecraft:village/house"), 0, 0, 0));
    }
}
