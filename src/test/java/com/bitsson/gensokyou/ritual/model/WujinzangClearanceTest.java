package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.ritual.behavior.WujinzangRecovery;
import com.google.gson.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class WujinzangClearanceTest {
    private static JsonObject publishedLayout(int tier) throws Exception {
        String name = "wujinzang_vault" + (tier == 0 ? "" : "_t" + tier);
        try (var input = Objects.requireNonNull(WujinzangClearanceTest.class.getResourceAsStream(
                "/data/gensokyou/model_rituals/" + name + ".json"));
             var reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static BlockPos position(JsonElement element) {
        var p = element.getAsJsonArray();
        return new BlockPos(p.get(0).getAsInt(), p.get(1).getAsInt(), p.get(2).getAsInt());
    }

    @ParameterizedTest @ValueSource(ints = {0, 1, 2, 3, 4, 5})
    void decorationEnvelopesAllowTerrainAndRetainPhysicalTargetsAndPublishedIdentity(int tier) throws Exception {
        var original = publishedLayout(tier);
        String unchanged = original.toString();
        var layout = ModelRitualLayout.byId(original.get("id").getAsString());
        Set<BlockPos> crystalSpace = new HashSet<>(), originalCells = new HashSet<>();
        for (var slot : layout.slots()) {
            crystalSpace.add(slot.cell().above());
            crystalSpace.add(slot.cell().above(2));
        }
        original.getAsJsonArray("cells").forEach(c -> originalCells.add(position(c.getAsJsonObject().get("offset"))));
        assertEquals(originalCells, layout.cells().keySet(), "real floors, stairs, railings and pedestals keep all their cells");
        assertEquals(crystalSpace, layout.clearance(), "only real crystal hosts and headroom require additional air");
        Set<BlockPos> requiredSpace = new HashSet<>(layout.cells().keySet()); requiredSpace.addAll(layout.clearance());
        assertTrue(requiredSpace.stream().allMatch(p -> p.getY() >= 0),
                "a flat foundation never enters the preview or expansion targets");

        Set<BlockPos> decorativeSpace = new HashSet<>();
        original.getAsJsonArray("clearance").forEach(c -> decorativeSpace.add(position(c)));
        decorativeSpace.removeAll(originalCells); decorativeSpace.removeAll(crystalSpace);
        assertTrue(decorativeSpace.stream().anyMatch(p -> p.getY() < 0), "published underground decorations exercise the regression");
        assertTrue(decorativeSpace.stream().anyMatch(p -> p.getY() >= 0), "above-ground visual envelopes are decorative too");
        assertTrue(Collections.disjoint(decorativeSpace, requiredSpace));
        var bounds = original.getAsJsonArray("bounds");
        assertEquals(new AABB(bounds.get(0).getAsDouble(), bounds.get(1).getAsDouble(), bounds.get(2).getAsDouble(),
                bounds.get(3).getAsDouble(), bounds.get(4).getAsDouble(), bounds.get(5).getAsDouble()), layout.bounds(),
                "render bounds still cover all decoration animations");

        var canonical = new CompoundTag(); canonical.putString("Layout", unchanged);
        String fingerprint = WujinzangRecovery.fingerprint(canonical);
        assertEquals(fingerprint, layout.fingerprint(), "saved ownership and migration vouchers keep the published fingerprint");
        var oldStructure = layout.structure(); oldStructure.putString("Fingerprint", fingerprint);
        assertSame(layout, ModelRitualLayout.fromStructure(oldStructure));
        assertEquals(unchanged, original.toString(), "compatibility never rewrites the published document");
    }

    static Stream<Arguments> changedLayouts() {
        return IntStream.rangeClosed(0, 5).boxed().flatMap(tier -> Stream.of(
                "id", "pattern", "version", "level", "period", "clearance").map(field -> Arguments.of(tier, field)));
    }

    @ParameterizedTest @MethodSource("changedLayouts")
    void unknownOrChangedLayoutsRetainTheirAuthoredClearance(int tier, String field) throws Exception {
        var changed = publishedLayout(tier);
        switch (field) {
            case "id" -> changed.addProperty("id", "gensokyou:other_vault");
            case "pattern" -> changed.addProperty("pattern", "gensokyou:other_circle");
            case "version" -> changed.addProperty("version", 2);
            case "level" -> changed.addProperty("level", tier + 1);
            case "period" -> changed.addProperty("period", 17);
            case "clearance" -> changed.getAsJsonArray("clearance").add(JsonParser.parseString("[0,-3,0]"));
            default -> throw new AssertionError(field);
        }
        Set<BlockPos> expected = new HashSet<>();
        changed.getAsJsonArray("clearance").forEach(c -> expected.add(position(c)));
        changed.getAsJsonArray("cells").forEach(c -> expected.remove(position(c.getAsJsonObject().get("offset"))));
        var decoded = ModelRitualLayoutLoader.parse(ResourceLocation.parse(changed.get("id").getAsString()), changed);
        assertEquals(expected, decoded.clearance(), "the correction applies only to the exact six published v1 documents");
        assertThrows(IllegalArgumentException.class, () -> ModelRitualLayout.fromStructure(decoded.structure()),
                "changed layouts remain incompatible with the published ownership and vouchers");
    }
}
