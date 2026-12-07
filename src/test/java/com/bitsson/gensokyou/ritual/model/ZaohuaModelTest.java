package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.entity.ZaohuaFlightItem;
import com.bitsson.gensokyou.ritual.RitualMatch;
import com.bitsson.gensokyou.ritual.behavior.WujinzangRecovery;
import com.google.gson.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class ZaohuaModelTest {
    private static final String PUBLISHED_T5_FINGERPRINT = "516fe472a166fb992b1dc15a3655f36544e06debd1772fbf90561ebc71af32fc";

    private static ModelRitualLayout layout(int tier) {
        return ModelRituals.current("gensokyou:zaohua_orrery", tier);
    }

    private static JsonObject publishedLayout(int tier) throws Exception {
        var path = "/data/gensokyou/model_rituals/zaohua_orrery" + (tier == 0 ? "" : "_t" + tier) + ".json";
        try (var input = Objects.requireNonNull(ZaohuaModelTest.class.getResourceAsStream(path));
             var reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    /** Item allowance for one layout, read from the sole authored cost manifest. */
    private static int authoredItemCount(String layout) throws Exception {
        var manifest = JsonParser.parseString(java.nio.file.Files.readString(
                java.nio.file.Path.of("tools/data/ritual_workbench_costs.json"))).getAsJsonArray();
        for (var element : manifest) {
            var entry = element.getAsJsonObject();
            if (!entry.get("layout").getAsString().equals(layout)) continue;
            int total = 0;
            for (var cost : entry.getAsJsonArray("costs")) total += cost.getAsJsonObject().get("count").getAsInt();
            return total;
        }
        throw new AssertionError("no authored cost entry for " + layout);
    }

    private static BlockPos position(JsonElement value) {
        var v = value.getAsJsonArray();
        return new BlockPos(v.get(0).getAsInt(), v.get(1).getAsInt(), v.get(2).getAsInt());
    }

    @ParameterizedTest @ValueSource(ints = {0, 1, 2, 3, 4, 5})
    void groundClearanceCorrectionPreservesPublishedIdentityAndAllOtherTargets(int tier) throws Exception {
        var layout = layout(tier);
        var original = publishedLayout(tier);
        String unchanged = original.toString();
        var canonical = new CompoundTag(); canonical.putString("Layout", unchanged);
        String publishedFingerprint = WujinzangRecovery.fingerprint(canonical);
        assertEquals(publishedFingerprint, layout.fingerprint(), "published ownership and vouchers retain their original identity");
        if (tier == 5) assertEquals(PUBLISHED_T5_FINGERPRINT, publishedFingerprint);

        var oldStructure = new CompoundTag();
        oldStructure.putString("Pattern", "gensokyou:zaohua_circle"); oldStructure.putInt("Level", tier);
        oldStructure.putString("Representation", "model"); oldStructure.putString("Layout", layout.id().toString());
        oldStructure.putInt("LayoutVersion", 1); oldStructure.putString("Fingerprint", publishedFingerprint);
        assertSame(layout, ModelRitualLayout.fromStructure(oldStructure));

        Set<BlockPos> originalClearance = new HashSet<>();
        original.getAsJsonArray("clearance").forEach(p -> originalClearance.add(position(p)));
        Set<BlockPos> originalCells = new HashSet<>();
        original.getAsJsonArray("cells").forEach(c -> originalCells.add(position(c.getAsJsonObject().get("offset"))));
        originalClearance.removeAll(originalCells);
        Set<BlockPos> removed = new HashSet<>();
        if (tier == 5) for (int x = 4; x <= 8; x++) for (int z = 3; z <= 7; z++) removed.add(new BlockPos(x, -1, z));
        assertTrue(originalClearance.containsAll(removed));
        originalClearance.removeAll(removed);
        assertEquals(originalClearance, layout.clearance(),
                "only the known 25-cell T5 spill is removed; other tiers and all above-ground targets are unchanged");
        assertTrue(layout.clearance().stream().allMatch(p -> p.getY() >= 0), "a flat foundation is not an obstacle");
        assertEquals(originalCells, layout.cells().keySet(), "all real proxy and offering cells are unchanged");
        assertEquals(layout.clearance(), ModelRitualLayoutLoader.parse(layout.id(), original).clearance());
        assertEquals(unchanged, original.toString(), "decoding never rewrites the published JSON");
    }

    @ParameterizedTest @ValueSource(strings = {"id", "pattern", "version", "level", "period", "clearance"})
    void groundClearanceCompatibilityNeverAppliesToDifferentLayoutData(String changedField) throws Exception {
        var changed = publishedLayout(5);
        switch (changedField) {
            case "id" -> changed.addProperty("id", "gensokyou:other_orrery");
            case "pattern" -> changed.addProperty("pattern", "gensokyou:other_circle");
            case "version" -> changed.addProperty("version", 2);
            case "level" -> changed.addProperty("level", 4);
            case "period" -> changed.addProperty("period", 17);
            case "clearance" -> changed.getAsJsonArray("clearance").add(JsonParser.parseString("[0,-2,0]"));
            default -> throw new AssertionError(changedField);
        }
        var decoded = ModelRitualLayoutLoader.parse(ResourceLocation.parse(changed.get("id").getAsString()), changed);
        assertNotEquals(PUBLISHED_T5_FINGERPRINT, decoded.fingerprint());
        for (int x = 4; x <= 8; x++) for (int z = 3; z <= 7; z++)
            assertTrue(decoded.clearance().contains(new BlockPos(x, -1, z)), "unknown data must retain its authored underground checks");
        if (changedField.equals("clearance")) assertTrue(decoded.clearance().contains(new BlockPos(0, -2, 0)));
        assertThrows(IllegalArgumentException.class, () -> ModelRitualLayout.fromStructure(decoded.structure()),
                "the correction must not make changed fingerprints or identities acceptable to old vouchers");
    }

    @ParameterizedTest @ValueSource(ints = {0, 1, 2, 3, 4, 5})
    void everyTierHasIndependentRulesAndAllRealOfferingLocators(int tier) {
        var layout = layout(tier);
        int count = 8 * (tier + 1);
        assertEquals("gensokyou:zaohua_orrery" + (tier == 0 ? "" : "_t" + tier), layout.id().toString());
        assertEquals("gensokyou:zaohua_circle", layout.pattern().toString());
        assertEquals(1, layout.version());
        assertEquals(count, layout.slots().size());
        assertEquals(IntStream.range(0, count).boxed().toList(), layout.slotOrder());
        assertEquals(count, new HashSet<>(layout.pedestalPositions(BlockPos.ZERO)).size());
        assertEquals("gensokyou:model_ritual_core", ModelRituals.registry().item(layout.id()).toString());
        var match = new RitualMatch(layout.pattern(), tier, BlockPos.ZERO, Map.of(), tier, "model", 1);
        assertSame(layout, ModelRitualLayout.forMatch(match));
        var rules = ModelRituals.registry().rules(match);
        assertFalse(rules.toggleable());
        assertTrue(rules.requirements().isEmpty());
        assertEquals(List.of(0, 1, 2, 3, 4, 5), rules.tiers());
        assertEquals(Set.of("idle"), layout.clipNames());
        assertEquals(6 + 2 * tier, layout.period());
        assertEquals(-1, layout.cells().get(BlockPos.ZERO).slot());
        var animation = ModelRitualAnimation.sample(layout, "idle", 37);
        for (int i = 0; i < count; i++) {
            var slot = layout.logicalSlotAt(i);
            var locator = animation.locator(slot.id());
            assertFalse(locator.mesh(), "preview offerings must never become permanent geometry");
            assertEquals(i, layout.cells().get(slot.cell()).slot());
            assertArrayEquals(new double[]{slot.x(), slot.y(), slot.z()}, new double[]{locator.x(), locator.y(), locator.z()});
            assertEquals(Math.round(layout.period() * 20) + 1, locator.tracks().get("position").size());
            assertArrayEquals(locator.sample("position", 0), locator.sample("position", layout.period()), 1e-6);
            assertEquals(0, (locator.sample("rotation", layout.period())[1] - locator.sample("rotation", 0)[1]) % 360, 1e-6);
        }
        assertTrue(layout.bones().stream().noneMatch(b -> b.name().startsWith("preview_item_")));
        assertTrue(layout.cells().keySet().stream().allMatch(p -> p.getY() < 3), "high ornaments reserve clearance, not ticking proxies");
    }

    @ParameterizedTest @ValueSource(ints = {0, 1, 2, 3, 4, 5})
    void frozenModelOriginsConvergeAndKeepTheOriginalCurveCompatible(int tier) {
        var layout = layout(tier);
        var anchor = new BlockPos(39, 80, -27);
        var animation = ModelRitualAnimation.sample(layout, "idle", 37);
        for (var slot : layout.slots()) {
            double[] delta = animation.position(animation.locator(slot.id()));
            var expected = new Vec3(anchor.getX() + .5 + (slot.x() + delta[0]) / 16,
                    anchor.getY() + (slot.y() + delta[1]) / 16, anchor.getZ() + .5 + (slot.z() + delta[2]) / 16);
            var origin = anchor.offset(slot.cell());
            var legacy = new Vec3(origin.getX() + .5, origin.getY() + 1.1, origin.getZ() + .5);
            var offset = expected.subtract(legacy);
            assertEquals(0, expected.distanceTo(ZaohuaFlightItem.pathPos(anchor.asLong(), origin.asLong(), offset, 0)), 1e-9);
            assertEquals(0, ZaohuaFlightItem.convergencePoint(anchor).distanceTo(
                    ZaohuaFlightItem.pathPos(anchor.asLong(), origin.asLong(), offset, 1)), 1e-9);
            for (int tick = 0; tick <= 100; tick++) {
                double progress = tick / 100D;
                var point = ZaohuaFlightItem.pathPos(anchor.asLong(), origin.asLong(), offset, progress).subtract(Vec3.atLowerCornerOf(anchor));
                assertTrue(layout.bounds().contains(point), "model render bounds contain the original spiral FX");
                assertEquals(ZaohuaFlightItem.pathPos(anchor.asLong(), origin.asLong(), progress),
                        ZaohuaFlightItem.pathPos(anchor.asLong(), origin.asLong(), Vec3.ZERO, progress));
            }
        }
    }

    @ParameterizedTest @ValueSource(ints = {0, 1, 2, 3, 4, 5})
    void craftingResourcesUseOneSharedItemAndExactPreviousLayout(int tier) throws Exception {
        var layout = layout(tier);
        try (var input = Objects.requireNonNull(getClass().getResourceAsStream("/data/gensokyou/recipe/" + layout.id().getPath() + ".json"));
             var reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            var json = JsonParser.parseReader(reader).getAsJsonObject();
            var result = json.getAsJsonObject("result");
            assertEquals("gensokyou:model_ritual_core", result.get("id").getAsString());
            assertEquals(layout.id().toString(), result.getAsJsonObject("components").get("gensokyou:model_ritual_layout").getAsString());
            assertEquals("gensokyou:ritual_workbench", json.get("type").getAsString());
            var ingredients = json.getAsJsonArray("materials");
            assertEquals(authoredItemCount(layout.id().getPath()), json.getAsJsonArray("cells").size(),
                    "one cell per authored item, following the per-tier workbench footprint");
            if (tier > 0) {
                var previous = ingredients.get(0).getAsJsonObject();
                assertEquals("gensokyou:ritual_core_upgrade", previous.get("type").getAsString());
                assertEquals(layout(tier - 1).id().toString(), previous.get("layout").getAsString());
            }
        }
    }
}
