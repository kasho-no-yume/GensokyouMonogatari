package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.ritual.RitualMatch;
import com.google.gson.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;

class ModelRitualRegistryTest {
    private static ResourceLocation id(String name) { return ResourceLocation.parse("framework_test:" + name); }
    private static JsonArray array(Object... values) { return new Gson().toJsonTree(values).getAsJsonArray(); }

    static JsonObject fixture(String name, int... authoredIds) {
        var data = JsonParser.parseString("""
                {"version":7,"level":0,"period":2,"bounds":[-1,0,-1,12,4,2],
                 "cells":[{"offset":[0,0,0],"slot":-1,"boxes":[[0,0,0,64,64,64]]}],
                 "slots":[],"slotOrder":[],"bones":[]}
                """).getAsJsonObject();
        data.addProperty("id", id(name).toString()); data.addProperty("pattern", id("third_business").toString());
        data.addProperty("atlas", id("block/third_atlas").toString()); data.addProperty("anchor", id(name).toString()); data.addProperty("blockFamily", id(name).toString());
        data.getAsJsonArray("bones").add(bone("body", true));
        for (int i = 0; i < authoredIds.length; i++) {
            int authored = authoredIds[i];
            var cell = new JsonObject(); cell.add("offset", array(i + 1, 0, 0)); cell.addProperty("slot", authored); cell.add("boxes", array(new int[]{0,0,0,64,64,64}));
            data.getAsJsonArray("cells").add(cell);
            var slot = new JsonObject(); slot.addProperty("id", authored); slot.add("cell", array(i + 1, 0, 0)); slot.add("position", array(16 * (i + 1), 16, 0));
            data.getAsJsonArray("slots").add(slot); data.getAsJsonArray("slotOrder").add(authored);
            data.getAsJsonArray("bones").add(bone("slot_" + authored, false));
        }
        var pulse = new JsonObject(); pulse.addProperty("period", 2); pulse.add("bones", data.getAsJsonArray("bones").deepCopy());
        var animations = new JsonObject(); animations.add("pulse", pulse); data.add("animations", animations);
        return data;
    }
    private static JsonObject bone(String name, boolean mesh) {
        var bone = new JsonObject(); bone.addProperty("name", name); bone.addProperty("mesh", mesh); bone.add("pivot", array(0,0,0));
        var tracks = new JsonObject(); tracks.add("position", array(new double[]{0,0,0,0}, new double[]{2,0,2,0})); bone.add("tracks", tracks);
        return bone;
    }
    private static ModelRitualDefinition definition(String name, String source) {
        return new ModelRitualDefinition(id(name), id("third_business"),
                new ModelRitualDefinition.Roles(id(name), id(name + "_part"), id(name + "_tray"), id(name + "_pedestal")),
                List.of(new ModelRitualDefinition.LayoutRef(id(name), id(name + "_fresh_core"))), source);
    }
    private static ModelRitualRegistry registry(Map<ResourceLocation, JsonObject> data) {
        return new ModelRitualRegistry(resource -> {
            var json = data.get(resource); if (json == null) throw new IllegalArgumentException("missing resource " + resource);
            return ModelRitualLayoutLoader.parse(resource, json);
        });
    }

    @Test void thirdDefinitionUsesProductionIndicesNonContinuousSlotsAndNamedClipWithoutGlobalMutation() {
        var before = List.copyOf(ModelRituals.registry().all());
        var registry = registry(Map.of(id("third"), fixture("third", 21, 3, 9, 45, 12, 8)));
        var definition = definition("third", "isolated third definition"); registry.register(definition).freeze();
        var layout = registry.at(id("third"), 0);
        assertNotNull(layout); assertSame(layout, registry.byId(id("third")));
        assertEquals(id("third_fresh_core"), registry.item(layout.id()));
        assertEquals(definition, registry.role(id("third_part")).definition());
        assertEquals(ModelRitualDefinition.Role.TRAY, registry.role(id("third_tray")).role());
        assertSame(layout, registry.forMatch(new RitualMatch(id("third_business"), 0, BlockPos.ZERO, Map.of(), 0, "model", 7)));
        assertEquals(List.of(21,3,9,45,12,8), layout.slotOrder());
        for (int i = 0; i < layout.slotOrder().size(); i++) assertEquals(new BlockPos(i + 1, 0, 0), layout.slot(layout.slotOrder().get(i)).cell());
        assertEquals(Set.of("idle", "pulse"), layout.clipNames());
        assertArrayEquals(new double[]{0,1,0}, layout.clip("pulse").bones().get(1).sample("position", 1));
        assertSame(layout.clip("idle"), layout.clip("burning"), "only the published missing-burning fallback remains");
        assertThrows(IllegalArgumentException.class, () -> layout.clip("missing"));
        assertEquals(before, ModelRituals.registry().all(), "isolated extension never mutates the production frozen registry");
    }

    @Test void zeroSlotsAreValidEmptyMappingsNotFourInventedPedestals() {
        var layout = ModelRitualLayoutLoader.parse(id("zero"), fixture("zero"));
        assertTrue(layout.slots().isEmpty()); assertTrue(layout.slotOrder().isEmpty());
        assertEquals(List.of("body"), layout.bones().stream().map(ModelRitualLayout.Bone::name).toList());
    }

    @Test void registrationIsLazyFreezeIsStableAndPublishedCollectionsAreReadOnly() {
        var count = new AtomicInteger(); var raw = fixture("third", 10);
        var registry = new ModelRitualRegistry(resource -> { count.incrementAndGet(); return ModelRitualLayoutLoader.parse(resource, raw); });
        registry.register(definition("third", "lazy source")); assertEquals(0, count.get());
        assertThrows(IllegalStateException.class, registry::all);
        registry.freeze(); registry.freeze(); assertEquals(1, count.get());
        assertThrows(IllegalStateException.class, () -> registry.register(definition("fourth", "late source")));
        assertThrows(UnsupportedOperationException.class, () -> registry.all().clear());
        var layout = registry.all().getFirst();
        assertThrows(UnsupportedOperationException.class, () -> layout.cells().clear());
        assertThrows(UnsupportedOperationException.class, () -> layout.slotOrder().clear());
        assertThrows(UnsupportedOperationException.class, () -> layout.bones().getFirst().tracks().clear());
        String fingerprint = layout.fingerprint(); raw.getAsJsonArray("cells").get(0).getAsJsonObject().getAsJsonArray("boxes").remove(0);
        assertFalse(layout.cells().get(BlockPos.ZERO).shape().isEmpty(), "caller-owned JSON cannot mutate decoded geometry");
        assertEquals(fingerprint, layout.fingerprint());
    }

    @Test void duplicateDefinitionsAndLayoutsReportBothSources() {
        var registry = registry(Map.of(id("third"), fixture("third")));
        registry.register(definition("third", "first source"));
        var error = assertThrows(IllegalArgumentException.class, () -> registry.register(definition("third", "second source")));
        assertTrue(error.getMessage().contains("first source") && error.getMessage().contains("second source"));
        var fourth = definition("fourth", "fourth source");
        registry.register(new ModelRitualDefinition(fourth.id(), fourth.pattern(), fourth.roles(), List.of(new ModelRitualDefinition.LayoutRef(id("third"), id("fourth_core"))), fourth.source()));
        assertTrue(assertThrows(IllegalArgumentException.class, registry::freeze).getMessage().contains("layout framework_test:third"));
        assertThrows(IllegalStateException.class, registry::all, "failed freeze does not publish partial indices");
    }

    @Test void duplicateMatchKeyIsRejectedRatherThanFirstLayoutWins() {
        var registry = registry(Map.of(id("third"), fixture("third"), id("fourth"), fixture("fourth")));
        registry.register(definition("third", "third source")).register(definition("fourth", "fourth source"));
        var message = assertThrows(IllegalArgumentException.class, registry::freeze).getMessage();
        assertTrue(message.contains("match MatchKey") && message.contains("framework_test:third") && message.contains("framework_test:fourth"), message);
    }

    @Test void roleConflictsAndMissingResourcesAreDiagnosable() {
        var registry = registry(Map.of(id("third"), fixture("third")));
        var a = definition("third", "third source"); var b = definition("fourth", "fourth source");
        var conflicting = new ModelRitualDefinition(b.id(), b.pattern(), new ModelRitualDefinition.Roles(b.roles().anchor(), a.roles().body(), b.roles().tray(), b.roles().pedestal()), b.layouts(), b.source());
        registry.register(a).register(conflicting);
        var conflict = assertThrows(IllegalArgumentException.class, registry::freeze).getMessage();
        assertTrue(conflict.contains("block role") && conflict.contains("third source") && conflict.contains("fourth source"), conflict);
        var missing = registry(Map.of()).register(b);
        var error = assertThrows(IllegalArgumentException.class, missing::freeze);
        assertTrue(error.getMessage().contains("framework_test:fourth") && error.getMessage().contains("fourth source"));
    }

    @Test void businessSlotCountBelongsToTheDefinitionNotALegacyPattern() {
        var definition = definition("third", "independent business contract");
        var bad = new ModelRitualDefinition(definition.id(), definition.pattern(), definition.roles(),
                List.of(new ModelRitualDefinition.LayoutRef(id("third"), id("third_fresh_core"), 4)), definition.source());
        var registry = registry(Map.of(id("third"), fixture("third", 21,3,9,45,12,8))).register(bad);
        var failure = assertThrows(IllegalArgumentException.class, registry::freeze);
        assertTrue(failure.getMessage().contains("tier/slot contract") && failure.getMessage().contains("independent business contract"));
    }

    static Stream<Arguments> invalidLayouts() {
        Map<String, Consumer<JsonObject>> mutations = new LinkedHashMap<>();
        mutations.put("duplicate cell", d -> d.getAsJsonArray("cells").add(d.getAsJsonArray("cells").get(0).deepCopy()));
        mutations.put("unknown cells.slot", d -> d.getAsJsonArray("cells").get(0).getAsJsonObject().addProperty("slot", 999));
        mutations.put("anchor overlaps a declared tray", d -> d.getAsJsonArray("cells").get(0).getAsJsonObject().addProperty("slot", 3));
        mutations.put("duplicate slot ID", d -> d.getAsJsonArray("slots").add(d.getAsJsonArray("slots").get(0).deepCopy()));
        mutations.put("duplicate slotOrder", d -> d.getAsJsonArray("slotOrder").set(1, new JsonPrimitive(3)));
        mutations.put("missing slotOrder", d -> d.add("slotOrder", new JsonArray()));
        mutations.put("unknown slotOrder", d -> d.getAsJsonArray("slotOrder").set(0, new JsonPrimitive(999)));
        mutations.put("duplicate real pedestal", d -> d.getAsJsonArray("slots").get(1).getAsJsonObject().add("cell", array(1,0,0)));
        mutations.put("nonfinite period", d -> d.addProperty("period", Double.NaN));
        mutations.put("nonpositive period", d -> d.addProperty("period", 0));
        mutations.put("fractional cell offset", d -> d.getAsJsonArray("cells").get(0).getAsJsonObject().add("offset", array(.5,0,0)));
        mutations.put("bad box", d -> d.getAsJsonArray("cells").get(0).getAsJsonObject().add("boxes", array(new int[]{0,0,0,65,64,64})));
        mutations.put("missing role", d -> d.remove("anchor"));
        mutations.put("unknown definition cannot inherit Chinkon atlas", d -> d.remove("atlas"));
        mutations.put("unknown definition cannot inherit Chinkon bounds", d -> d.remove("bounds"));
        mutations.put("missing locator", d -> d.getAsJsonArray("bones").remove(1));
        return mutations.entrySet().stream().map(e -> Arguments.of(e.getKey(), e.getValue()));
    }

    @ParameterizedTest(name = "{0}") @MethodSource("invalidLayouts")
    void invalidInputsFailAtTheResourceWithIdentity(String name, Consumer<JsonObject> mutate) {
        var raw = fixture("third", 3, 9); mutate.accept(raw);
        var error = assertThrows(IllegalArgumentException.class, () -> ModelRitualLayoutLoader.parse(id("third"), raw), name);
        assertTrue(error.getMessage().contains("framework_test:third"), error.getMessage());
    }
}
