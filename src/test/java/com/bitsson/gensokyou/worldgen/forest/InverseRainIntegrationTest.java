package com.bitsson.gensokyou.worldgen.forest;

import com.bitsson.gensokyou.landmark.ForestTelescope;
import com.bitsson.gensokyou.landmark.LandmarkColors;
import com.bitsson.gensokyou.landmark.LocalLandmarkColors;
import com.bitsson.gensokyou.landmark.VillageColorIndex;
import com.bitsson.gensokyou.network.ForestSitesSyncPayload;
import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.forest.dungeon.TreeDungeonLayout;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class InverseRainIntegrationTest {
    private static final BlockPos ORIGIN = new BlockPos(-2832, 81, -1008);

    private static String resource(String name) throws IOException {
        try (var in = InverseRainIntegrationTest.class.getResourceAsStream("/data/gensokyou/forest_landmarks/inverse_rain_v2/" + name)) {
            return new String(Objects.requireNonNull(in, name).readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static ForestSiteManifest.Site tree() throws IOException {
        return ForestSiteManifest.readInverseRain(new StringReader(resource("layout.json")));
    }

    private static LocalLandmarkColors colors(String name) throws IOException {
        try (var in = InverseRainIntegrationTest.class.getResourceAsStream("/assets/gensokyou/landmark/forest/" + name + ".local.bin")) {
            return LocalLandmarkColors.read(Objects.requireNonNull(in, name));
        }
    }

    @Test void bothPlansKeepTheirOwnTreeAndReceiptsAcrossSwitches() throws Exception {
        var base = ForestSitesTest.manifest();
        var tree = tree();
        var preview = base.stream().map(s -> s.id().equals("tree") ? tree : s).toList();
        for (long seed : new long[]{112358, 271828}) {
            var layout = new GensokyoLayout(seed);
            ForestSitePlan.GroundHeight height = (x, z) -> (int) Math.ceil(layout.surfaceHeight(x, z, 0)) - 1;
            var old = ForestSitePlan.resolve(seed, layout, base, height, -64, 320);
            var next = ForestSitePlan.resolve(seed, layout, preview, height, -64, 320);
            // The zero-noise sampler can reject Alice's site on 271828. Compare the actual house plans,
            // including any rejected candidates, rather than assuming three placements at every seed.
            assertEquals(old.stream().filter(p -> !p.site().id().equals("tree")).toList(),
                    next.stream().filter(p -> !p.site().id().equals("tree")).toList());
            for (var plan : List.of(old, next)) {
                var site = plan.getLast();
                assertEquals("tree", site.site().id());
                var data = new ForestSiteData();
                data.plan(plan, "validated");
                var center = new ChunkPos(site.origin());
                data.mark(center.toLong());
                var saved = data.save(new CompoundTag(), null);
                if (plan == old) {
                    assertFalse(saved.getList("sites", Tag.TAG_COMPOUND).getCompound(plan.size() - 1).contains("layout"));
                    saved.remove("version");
                } else assertEquals(2, saved.getInt("version"));
                var restored = ForestSiteData.load(saved, null);
                assertEquals(plan, restored.sites());
                assertTrue(restored.placed(center.toLong()));
                assertFalse(restored.placed(ChunkPos.asLong(center.x + 1, center.z)));
                assertThrows(IllegalStateException.class, () -> restored.plan(plan == old ? next : old));
                assertEquals(plan == old ? "forest/tree" : "forest/inverse_rain_v2", restored.sites().getLast().site().colorKey().getPath());
                assertEquals(plan == old ? "" : "validated", restored.inverseRainRevision());
            }
        }
    }

    @Test void colorSnapshotMatchesV2AndNeverSubstitutesV1() throws Exception {
        var p = new ForestSitePlan.Placement(tree(), ORIGIN);
        var other = new ForestSitePlan.Placement(ForestSitesTest.manifest().getLast(), ORIGIN);
        assertThrows(IllegalArgumentException.class, () -> ForestSitesSyncPayload.of(List.of(other, p)));
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        ForestSitesSyncPayload snapshot;
        try {
            ForestSitesSyncPayload.STREAM_CODEC.encode(buf, ForestSitesSyncPayload.of(List.of(p)));
            snapshot = ForestSitesSyncPayload.STREAM_CODEC.decode(buf);
            assertEquals(0, buf.readableBytes());
        } finally { buf.release(); }
        var entries = snapshot.instances();
        var v2 = colors("inverse_rain_v2");
        var v1 = colors("tree");
        var index = new VillageColorIndex(entries, id -> id.equals(ForestSiteManifest.INVERSE_RAIN_COLORS) ? v2 : null);
        assertTrue(new VillageColorIndex(entries, id -> v1).sections().isEmpty());
        assertTrue(new VillageColorIndex(entries, id -> null).sections().isEmpty());
        var pos = ORIGIN.offset(16, 64, 0);
        assertNotEquals(LandmarkColors.NO_TINT, index.colorAt(pos.getX(), pos.getY(), pos.getZ(), ResourceLocation.parse("gensokyou:inverse_rain_flower")));
        assertEquals(LandmarkColors.NO_TINT, index.colorAt(pos.getX(), pos.getY(), pos.getZ(), ResourceLocation.parse("gensokyou:landmark_lamp")));
    }

    @Test void allPublicKeysResolveOnceAndBoxUpperFacesAreExclusive() throws Exception {
        var a = InverseRainAnchors.read(new StringReader(resource("anchors.json")));
        var keys = a.questAnchors(ORIGIN);
        assertEquals(TreeDungeonLayout.anchors(ORIGIN).keySet(), keys.keySet());
        assertEquals(ORIGIN.offset(-27, -8, -1), keys.get("root_watermarks"));
        assertEquals(ORIGIN.offset(15, 26, 10), keys.get("broken_bridge"));
        assertEquals(ORIGIN.offset(11, 30, -4), keys.get("trial_entry"));
        assertEquals(ORIGIN.offset(16, 64, 0), keys.get("trial_reward"));
        assertEquals(ORIGIN.offset(40, 27, 6), keys.get("observation_record"));
        assertTrue(a.volumes().get("flight").contains(2.99, 69.99, 2.99));
        assertFalse(a.volumes().get("flight").contains(3, 69, 2));
        var scope = ORIGIN.offset(200, 7, 0);
        var sight = new ForestTelescope.Sight(ORIGIN.offset(a.fx().get("bearing")), true);
        assertEquals(-Math.toDegrees(Math.atan2(67.5, 200)), ForestTelescope.bearing(scope, sight).pitch(), 1e-8);
    }

    @Test void movingFloatsUseTheAuthoredSwatchesAndLeaveTheWatermarksInPlace() throws Exception {
        var anchors = InverseRainAnchors.read(new StringReader(resource("anchors.json")));
        var gates = anchors.gates();
        var p = new ForestSitePlan.Placement(tree(), ORIGIN);
        var colors = colors("inverse_rain_v2");
        var index = new VillageColorIndex(ForestSitesSyncPayload.of(List.of(p)).instances(), key -> colors);
        for (int i = 0; i < 3; i++) {
            assertEquals(i, gates.index(ORIGIN, ORIGIN.offset(anchors.interact().get("gate_" + i))));
            var indicator = ORIGIN.offset(gates.indicator(i, InverseRainProgress.Water.INITIAL));
            var mark = ORIGIN.offset(anchors.gauges().get(i).target());
            assertEquals(0xFFE6AA50, index.colorAt(indicator.getX(), indicator.getY(), indicator.getZ(),
                    ResourceLocation.parse("gensokyou:inverse_rain_float")));
            assertEquals(0xFF57FFF2, index.colorAt(mark.getX(), mark.getY(), mark.getZ(),
                    ResourceLocation.parse("gensokyou:inverse_rain_mark")));
            assertEquals(mark.south(2), ORIGIN.offset(gates.indicator(i, InverseRainProgress.Water.TARGET)));
        }
        assertEquals(-1, gates.index(ORIGIN, ORIGIN.offset(anchors.interact().get("telescope"))));
        var swapped = new java.util.ArrayList<>(anchors.gauges());
        java.util.Collections.swap(swapped, 0, 2);
        assertThrows(IllegalArgumentException.class, () -> InverseRainGates.from(anchors.interact(), swapped));
        assertThrows(IllegalArgumentException.class, () -> new InverseRainGates(-26, -7, 7, 7, -7));
    }

    @Test void brokenBundleAndCrossVersionTemplatesAreRejectedBeforePlacement() throws Exception {
        var site = tree();
        for (var piece : site.pieces()) {
            assertNotNull(getClass().getResource("/data/gensokyou/structure/" + piece.template().getPath() + ".nbt"));
        }
        assertThrows(IOException.class, () -> InverseRainStructure.load(id -> Optional.empty(), null, site));
        var missingPiece = new ResourceProvider() {
            @Override public Optional<net.minecraft.server.packs.resources.Resource> getResource(ResourceLocation id) { return Optional.empty(); }
            @Override public InputStream open(ResourceLocation id) throws IOException {
                if (id.equals(InverseRainStructure.ANCHORS)) return getClass().getResourceAsStream("/data/gensokyou/" + id.getPath());
                throw new java.io.FileNotFoundException(id.toString());
            }
        };
        var missing = assertThrows(java.io.FileNotFoundException.class, () -> InverseRainStructure.load(missingPiece, null, site));
        assertTrue(missing.getMessage().contains("structure/forest/inverse_rain/"));
        assertThrows(IllegalArgumentException.class, () -> new ForestSiteManifest.Site("tree", site.bounds(), site.pieces(), ForestSiteManifest.Version.V1));
        assertThrows(IllegalArgumentException.class, () -> ForestSiteManifest.readInverseRain(new StringReader(
                resource("layout.json").replace("inverse_rain/b_0_1_1", "tree_00"))));
        var json = resource("anchors.json");
        assertThrows(IllegalArgumentException.class, () -> InverseRainAnchors.read(new StringReader(json.replace("inverse_rain_v2", "v1"))));
        assertThrows(IllegalArgumentException.class, () -> InverseRainAnchors.read(new StringReader(json.replaceFirst("-12,", "-1200,"))));
    }
}
