package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.network.DollWorkshopSubmitPayload;
import com.bitsson.gensokyou.support.MinecraftTestBootstrap;
import com.google.gson.JsonParser;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static com.bitsson.gensokyou.testkit.DollVariableRoute.*;
import static org.junit.jupiter.api.Assertions.*;

class DollVariablesTest {
    @BeforeAll static void bootstrap() { MinecraftTestBootstrap.ensureStarted(); }

    private static DollValue value(String type, String json) {
        return DollValue.read(type, JsonParser.parseString(json), true, dim -> true);
    }

    @Test void exactNumbersTextAndUnfilledAreDistinct() {
        for (String number : List.of("0", "-3.25", "96", "80.0", "0.123456789123456789")) {
            var v = value("number", number);
            assertEquals(v, value("number", v.json().toString()));
        }
        assertEquals(value("number", "80"), value("number", "80.0"));
        for (String text : List.of("", " 东仓 02 ", "0012")) assertEquals(new DollValue.Text(text), value("string", "\"" + text + "\""));
        for (String bad : List.of("null", "NaN", "1e99999", "Infinity", "\"80\"", "true"))
            assertThrows(IllegalArgumentException.class, () -> value("number", bad));
        var root = graph(3, false);
        var fields = root.getAsJsonArray("nodes").asList().getLast().getAsJsonObject().getAsJsonObject("values");
        fields.remove("initial");
        assertNull(DollTaskGraph.stored(root.toString(), false).variables().parameters().getFirst().initial());
        assertThrows(IllegalArgumentException.class, () -> DollTaskGraph.stored(root.toString(), true));
    }

    @Test void homogeneousListsAreSnapshotsWithOneBasedFailures() {
        var source = JsonParser.parseString("[3,2,3]").getAsJsonArray();
        var list = (DollValue.Sequence) DollValue.read("list<number>", source, true, dim -> true);
        source.remove(0); list.json().remove(0);
        assertEquals("[3,2,3]", list.json().toString());
        assertThrows(UnsupportedOperationException.class, () -> list.items().clear());
        assertNotEquals(value("list<item>", "[]"), value("list<item_type>", "[]"));
        assertEquals("value_number:2", assertThrows(IllegalArgumentException.class, () -> value("list<number>", "[3,\"2\"]")).getMessage());
        assertThrows(IllegalArgumentException.class, () -> value("list<list<number>>", "[]"));
    }

    @Test void missingItemsRemainReadableButCannotPublish() {
        assertNotEquals(value("string", "\"minecraft:sand\""), value("item_type", "\"minecraft:sand\""));
        assertEquals(96, ((DollValue.Demand) value("item", "{\"id\":\"minecraft:sand\",\"count\":96.0}")).count());
        for (String bad : List.of("minecraft:air", "missing:old", "#minecraft:sand", "sand"))
            assertThrows(IllegalArgumentException.class, () -> value("item_type", "\"" + bad + "\""));
        for (String bad : List.of("0", "-1", "1.5", "2147483648")) assertThrows(IllegalArgumentException.class,
                () -> value("item", "{\"id\":\"minecraft:sand\",\"count\":" + bad + "}"));
        var root = graph(3, false);
        var fields = node(root, "supply", "declare_variable", 0, 500);
        fields.addProperty("name", "补给"); fields.addProperty("type", "list<item>"); fields.addProperty("parameter", true);
        fields.add("initial", JsonParser.parseString("[{\"id\":\"missing:old\",\"count\":96}]"));
        assertEquals(fields.get("initial"), DollTaskGraph.stored(root.toString(), true).variables().parameters().getLast().initial().json());
        assertEquals("value_item:supply:1", assertThrows(IllegalArgumentException.class,
                () -> DollTaskGraph.read(root.toString(), true, dim -> true)).getMessage());
        fields.getAsJsonArray("initial").get(0).getAsJsonObject().addProperty("id", "minecraft:sand");
        assertEquals(3, DollTaskGraph.read(root.toString(), true, dim -> true).workCards());
    }

    @Test void positionBecomesAnIntegerOnlyAtConsumption() {
        var root = graph(3, false);
        var pos = root.getAsJsonArray("nodes").asList().getLast().getAsJsonObject().getAsJsonObject("values").getAsJsonObject("initial");
        pos.addProperty("x", 10.5);
        assertDoesNotThrow(() -> DollTaskGraph.stored(root.toString(), false));
        assertEquals("value_axis_x:m0", assertThrows(IllegalArgumentException.class, () -> DollTaskGraph.stored(root.toString(), true)).getMessage());
        pos.addProperty("x", 10.0);
        var graph = DollTaskGraph.stored(root.toString(), true);
        assertEquals(new net.minecraft.world.phys.Vec3(10.5, 80, -29.5), graph.movement().getFirst().target().feet());
        pos.addProperty("x", 30000001);
        assertThrows(IllegalArgumentException.class, () -> DollTaskGraph.stored(root.toString(), true));
        assertEquals(10, graph.targets().getLast().pos().getX());
    }

    @Test void unrelatedDispatchEditsKeepOriginalDimensionAndBackupFace() {
        var root = graph(3, false);
        var nodes = root.getAsJsonArray("nodes");
        var position = nodes.asList().getLast().getAsJsonObject().getAsJsonObject("values").getAsJsonObject("initial");
        position.addProperty("dimension", "minecraft:the_nether");
        var text = node(root, "note", "declare_variable", 0, 502);
        text.addProperty("name", "备注"); text.addProperty("type", "string"); text.addProperty("parameter", true); text.addProperty("initial", "");
        var graph = DollTaskGraph.stored(root.toString(), true);
        var changes = graph.variables().overrides("{\"inputs\":[{\"id\":\"note\",\"value\":\"0012\"}]}", true);
        var first = graph.movement(changes).getFirst().target();
        assertEquals("minecraft:the_nether", first.dimension().toString()); assertNull(first.face());
        var current = graph.variables().overrides(inputs(position(120, 80, -30)), true);
        assertEquals("minecraft:overworld", graph.movement(current).getFirst().target().dimension().toString());
        root.getAsJsonArray("edges").remove(0);
        var manual = DollTaskGraph.stored(root.toString(), true).movement().getFirst().target();
        assertEquals(net.minecraft.core.Direction.NORTH, manual.face());
        assertEquals("minecraft:overworld", manual.dimension().toString());
    }

    @Test void fullByteBudgetAllowsSmallerReplacementAndRejectsExcessAtomically() {
        var library = new DollTaskLibrary(); var doc = graph(3, false).toString(); var large = pad(doc);
        for (int i = 0; i < 63; i++) assertTrue(library.create(UUID.randomUUID(), library.revision(), large, d -> true).success());
        var id = library.create(UUID.randomUUID(), library.revision(), doc, d -> true).taskId();
        assertTrue(library.saveDraft(0, large, d -> true).success());
        var old = library.find(id); var before = library.save();
        assertEquals("library_full", library.replace(UUID.randomUUID(), old, large, d -> true, () -> fail()).code());
        assertEquals(before, library.save());
        assertTrue(library.replace(UUID.randomUUID(), old, doc.replace("东仓往返", "A"), d -> true, () -> fail()).success());
        assertEquals(2, library.find(id).version());
    }

    @Test void referencesPortsAndFlowHaveIndependentChecks() {
        var root = graph(3, false); var nodes = root.getAsJsonArray("nodes"); var edges = root.getAsJsonArray("edges");
        var ref = nodes.get(2).getAsJsonObject().getAsJsonObject("values");
        var declaration = nodes.asList().getLast().getAsJsonObject();
        var fields = declaration.getAsJsonObject("values"); fields.addProperty("name", "东侧仓库");
        assertEquals(120, DollTaskGraph.stored(root.toString(), true).targets().getLast().pos().getX());
        for (String bad : List.of("", "unknown", "m0")) {
            ref.addProperty("ref", bad); assertThrows(IllegalArgumentException.class, () -> DollTaskGraph.stored(root.toString(), false));
        }
        ref.addProperty("ref", "east");
        var duplicate = declaration.deepCopy(); duplicate.addProperty("id", "copy");
        duplicate.getAsJsonObject("values").addProperty("name", " 东侧仓库 "); nodes.add(duplicate);
        assertThrows(IllegalArgumentException.class, () -> DollTaskGraph.stored(root.toString(), true)); nodes.remove(duplicate);
        var edge = edges.get(0).getAsJsonObject().deepCopy(); edge.addProperty("id", "copy"); edges.add(edge);
        assertThrows(IllegalArgumentException.class, () -> DollTaskGraph.stored(root.toString(), false)); edges.remove(edge);
        edges.get(0).getAsJsonObject().addProperty("type", "number");
        assertThrows(IllegalArgumentException.class, () -> DollTaskGraph.stored(root.toString(), false));
        edges.asList().removeIf(e -> !e.getAsJsonObject().get("type").getAsString().equals("flow"));
        ref.addProperty("ref", ""); assertDoesNotThrow(() -> DollTaskGraph.stored(root.toString(), false));
        assertThrows(IllegalArgumentException.class, () -> DollTaskGraph.stored(root.toString(), true));
        ref.addProperty("ref", "east"); var plan = DollTaskGraph.stored(root.toString(), true).movement();
        assertEquals(new BlockPos(10, 64, 10), plan.getFirst().target().pos());
        assertEquals(-10, plan.getLast().target().pos().getX()); assertNotNull(plan.getLast().target().face());
    }

    @Test void fanOutAndIndependentUtf8Budgets() {
        var root = graph(16, false);
        assertEquals(33, root.getAsJsonArray("edges").size());
        var library = new DollTaskLibrary();
        String source = pad(root.toString());
        assertTrue(library.create(UUID.randomUUID(), 0, source, d -> true).success());
        assertEquals(16, DollTaskGraph.stored(source, true).movement().size());
        String inputs = pad(inputs(position(220, 96, -40)));
        for (String data : List.of(source, inputs)) {
            var packet = new DollWorkshopSubmitPayload(UUID.randomUUID(), library.id(), UUID.randomUUID(),
                    data.equals(inputs) ? "start_inputs" : "update", library.definitions().getFirst().id(), Long.MAX_VALUE, data, 3);
            var buf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                DollWorkshopSubmitPayload.STREAM_CODEC.encode(buf, packet);
                assertEquals(packet, DollWorkshopSubmitPayload.STREAM_CODEC.decode(buf)); assertFalse(buf.isReadable());
            } finally { buf.release(); }
        }
        var graph = DollTaskGraph.stored(source, true);
        assertTrue(graph.variables().overrides("{\"inputs\":[]}", true).isEmpty());
        for (String malformed : List.of("{inputs:[]}", "{\"inputs\":true,\"inputs\":[]}", "{\"inputs\":[]}//"))
            assertThrows(IllegalArgumentException.class, () -> graph.variables().overrides(malformed, true));
        assertEquals(220, graph.movement(graph.variables().overrides(inputs, true)).getLast().target().pos().getX());
        assertThrows(IllegalArgumentException.class, () -> graph.variables().overrides(inputs + " ", true));
        assertThrows(IllegalArgumentException.class, () -> library.saveDraft(0, source + " ", d -> true));
        assertEquals(DollTaskGraph.blank(), library.draft());
    }

    private static String pad(String data) { return data + " ".repeat(DollTaskGraph.MAX_BYTES - DollTaskGraph.bytes(data)); }
}
