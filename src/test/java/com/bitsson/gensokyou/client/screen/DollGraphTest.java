package com.bitsson.gensokyou.client.screen;

import com.bitsson.gensokyou.ritual.doll.DollTaskGraph;
import com.bitsson.gensokyou.ritual.doll.DollTaskLibrary;
import com.bitsson.gensokyou.ritual.doll.DollValue;
import com.bitsson.gensokyou.ritual.doll.DollVariables;
import com.bitsson.gensokyou.testkit.DollOperationRoute;
import com.bitsson.gensokyou.testkit.DollVariableRoute;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DollGraphTest {
    @Test void fullSizeConditionalDefinitionCanBeReplayedAndCopiedWithoutGrowing() {
        var root = com.bitsson.gensokyou.testkit.DollConditionalRoute.choose(null);
        var notes = DollVariableRoute.node(root, "notes", "declare_variable", -104, 0);
        notes.addProperty("type", "string"); notes.addProperty("name", "Notes");
        notes.addProperty("parameter", false); notes.addProperty("initial", "");
        int room = DollTaskGraph.MAX_BYTES - DollTaskGraph.bytes(root.toString());
        notes.addProperty("initial", "箱".repeat(room / 3) + "x".repeat(room % 3));
        assertEquals(DollTaskGraph.MAX_BYTES, DollTaskGraph.bytes(root.toString()));
        var library = new DollTaskLibrary();
        var created = library.create(UUID.randomUUID(), 0, root.toString(), dim -> true);
        var restored = new DollTaskLibrary(); restored.load(library.save());
        var graph = DollGraph.read(restored.find(created.taskId()).graph());
        assertEquals(DollTaskGraph.MAX_BYTES, DollTaskGraph.bytes(graph.json()));
        assertTrue(graph.check().issues().isEmpty());
        assertFalse(graph.node("go").values.has("target"));
        var data = new JsonObject(); var choices = new JsonArray();
        choices.add(new com.bitsson.gensokyou.ritual.doll.DollOperations.Decision(3, "choice", false, "0 > 0", List.of()).json());
        data.add("decisions", choices); data.addProperty("step", 5);
        graph.readPath(data);
        assertEquals(List.of("sethome", "setboxes", "choice", "empty", "go"), graph.steps());
        graph.name = "有箱去箱，无箱返航";
        var copy = restored.create(UUID.randomUUID(), restored.revision(), graph.json(), dim -> true);
        assertTrue(copy.success()); assertNotEquals(created.taskId(), copy.taskId());
        assertEquals(9, DollTaskGraph.stored(restored.find(copy.taskId()).graph(), true).price());
    }

    @Test void booleanLaunchAndCopiedDefinitionKeepTheirOwnChoiceAndBackup() {
        var graph = DollGraph.read(DollVariableRoute.graph(1, false).toString());
        var condition = graph.place("condition", 0, 0, graph.edges.stream().filter(e -> e.from().equals("start")).findFirst().orElseThrow());
        condition.values.addProperty("test", false);
        var yes = graph.edges.stream().filter(e -> e.output().equals("yes")).findFirst().orElseThrow();
        var move = graph.place("move", 0, 0, yes);
        move.values.add("target", DollVariableRoute.position(3, 70, 4));
        var declaration = graph.make(DollVariables.DECLARE, 0, 0, "flag");
        graph.define(new DollVariables.Declaration(declaration.id, "visit", "boolean", true, new DollValue.Bool(true)));
        var read = graph.make(DollVariables.READ, 0, 0, "visit"); graph.bind(read, "flag");
        var input = graph.port(condition.id, "test", false);
        assertEquals("", graph.connect(graph.port("visit", "value", true), input));
        var count = graph.make("op_list_length", 0, 0, "count"); count.values.add("list", new JsonArray());
        assertEquals("wire_type", graph.connect(graph.port("count", "value", true), input));
        assertEquals("visit", graph.connection(condition.id, "test").from());
        String source = graph.json();
        var doc = DollTaskGraph.stored(source, true);
        assertEquals(2, doc.movement(java.util.Map.of()).size());
        assertEquals(1, doc.movement(doc.variables().overrides("{\"inputs\":[{\"id\":\"flag\",\"value\":false}]}", true)).size());
        var copy = DollGraph.read(source); copy.name = "Alternative";
        copy.disconnect(condition.id, "test");
        assertFalse(copy.node(condition.id).values.get("test").getAsBoolean());
        assertEquals(1, DollTaskGraph.stored(copy.json(), true).movement(java.util.Map.of()).size());
        assertEquals(source, graph.json()); assertEquals(7, copy.version);
    }

    @Test void pairInsertionKeepsTheOtherSideAndDeleteUndoRestoresAllLinks() {
        var graph = DollGraph.read(DollVariableRoute.graph(1, false).toString());
        String old = graph.json();
        var condition = graph.place("condition", 0, 0, graph.edges.stream().filter(e -> e.from().equals("start")).findFirst().orElseThrow());
        var merge = graph.node(condition.value("pair"));
        assertEquals(7, graph.version); assertEquals(condition.id, merge.value("pair"));
        condition.values.addProperty("test", false);
        assertEquals(2, graph.check().cost());
        var yes = graph.edges.stream().filter(e -> e.output().equals("yes")).findFirst().orElseThrow();
        var no = graph.edges.stream().filter(e -> e.output().equals("no")).findFirst().orElseThrow();
        assertNotEquals(graph.port(merge.id, "yes", false).x(), graph.port(merge.id, "no", false).x());
        var before = graph.json();
        var move = graph.place("move", 0, 0, yes);
        move.values.add("target", DollVariableRoute.position(3, 70, 4));
        assertTrue(graph.edges.contains(no)); assertEquals(3, graph.check().cost());
        assertEquals(1, graph.document().movement(java.util.Map.of()).size());
        var inserted = graph.json();
        graph.delete(merge.id, null);
        assertNull(graph.node(condition.id)); assertNotNull(graph.node(move.id));
        graph.undo(); assertEquals(inserted, graph.json());
        graph.undo(); assertEquals(before, graph.json());
        graph.undo(); assertEquals(old, graph.json());
    }

    @Test void actualStepsAndSkippedSideAreSeparateFromTheDefinition() {
        var graph = DollGraph.read(com.bitsson.gensokyou.testkit.DollConditionalRoute.choose(null).toString());
        assertEquals(5, graph.check().cost()); assertNull(graph.targetAtStep(graph.node("go")));
        String definition = graph.json();
        for (boolean yes : List.of(true, false)) {
            var data = new JsonObject(); var choices = new JsonArray();
            choices.add(new com.bitsson.gensokyou.ritual.doll.DollOperations.Decision(3, "choice", yes, "", List.of()).json());
            data.add("decisions", choices); data.addProperty("step", 5);
            graph.readPath(data);
            assertEquals(List.of("sethome", "setboxes", "choice", yes ? "found" : "empty", "go"), graph.steps());
            assertEquals(java.util.Set.of(yes ? "empty" : "found"), graph.skipped);
            assertEquals(definition, graph.json());
        }
    }

    @Test void v4DataLinksSurviveRebindingFailureUndoRedoAndDetachedCopies() {
        var graph = DollGraph.read(DollVariableRoute.graph(3, false).toString());
        assertEquals(3, graph.check().cost()); assertEquals(3, graph.steps().size());
        assertTrue(graph.ports(graph.node("east")).isEmpty());
        assertEquals(1, graph.ports(graph.node("read")).size());
        var original = graph.json();
        var d = graph.declaration(graph.node("read"));
        graph.define(new DollVariables.Declaration(d.id(), "东侧仓库", d.type(), true, d.initial()));
        assertEquals("东侧仓库", graph.port("read", "value", true).label());
        assertEquals("东仓", DollGraph.read(original).declarations().getFirst().name());
        var other = graph.make(DollVariables.DECLARE, 0, 400, "other");
        graph.define(new DollVariables.Declaration(other.id, "other", "number", false, DollValue.number("42")));
        var snapshot = graph.json();
        assertThrows(IllegalArgumentException.class, () -> graph.bind(graph.node("read"), "other"));
        assertThrows(IllegalArgumentException.class, () -> graph.define(new DollVariables.Declaration(d.id(), "east", "number", true, DollValue.number("1"))));
        assertThrows(IllegalArgumentException.class, () -> graph.delete(d.id(), null));
        assertEquals(snapshot, graph.json());
        var c = DollValue.read("position", DollVariableRoute.position(220, 96, -40), true, dim -> true);
        graph.define(new DollVariables.Declaration(other.id, "other", "position", false, c));
        var reader = graph.make(DollVariables.READ, 200, 0, "second"); graph.bind(reader, "other");
        graph.connect(graph.port("second", "value", true), graph.port("m0", "target", false));
        assertEquals(220, graph.target(graph.node("m0")).address().pos().getX());
        graph.undo(); assertEquals(120, graph.target(graph.node("m0")).address().pos().getX());
        graph.redo(); assertEquals(220, graph.target(graph.node("m0")).address().pos().getX());
        graph.undo(); graph.delete("read", null);
        assertEquals(10, graph.target(graph.node("m0")).address().pos().getX());
        assertEquals(-10, graph.target(graph.node("m2")).address().pos().getX());
        graph.undo(); assertEquals(120, graph.target(graph.node("m2")).address().pos().getX());
        assertEquals(120, graph.target(graph.node("m0")).address().pos().getX());
    }

    @Test void addingAReaderUpgradesOnlyTheWorkingDocumentAndPreservesEmptyInputs() {
        var graph = DollGraph.liveBlank(); var old = graph.json();
        graph.remember(); graph.make(DollVariables.READ, 10, 20, null); assertEquals(4, graph.version);
        graph.undo(); assertEquals(3, graph.version); assertEquals(old, graph.json());
        var other = DollGraph.read(DollVariableRoute.graph(1, false).toString());
        other.delete(null, "dm0"); assertNull(other.target(other.node("m0")).address());
        assertFalse(other.check().issues().isEmpty()); other.undo(); assertTrue(other.check().issues().isEmpty());
    }

    @Test void replacingSourceAndUndoingRestoresBothEdgeAndLiteral() {
        var graph = DollGraph.example();
        assertTrue(graph.check().issues().isEmpty());
        assertEquals(35, graph.check().cost());
        var number = graph.make("number", 90, 160, null);
        var input = graph.port("put", "count", false);
        var before = graph.json();
        assertEquals("wire_type", graph.connect(graph.port("binding", "target", true), input));
        assertEquals(before, graph.json());
        assertEquals("", graph.connect(graph.port(number.id, "value", true), input));
        assertEquals(number.id, graph.connection("put", "count").from());
        assertEquals("8", graph.node("put").value("count"));
        assertEquals(5, graph.edges.size());
        graph.undo();
        assertEquals(before, graph.json());
        graph.redo();
        assertEquals(number.id, graph.connection("put", "count").from());
    }

    @Test void importedLoopKeepsBodyAndAfterPathsWhenCardMoves() {
        var graph = DollGraph.read("""
                {"version":1,"name":"Workshop","steps":[{"op":"repeat","times":3,
                 "body":[{"op":"wait","ticks":40}]},{"op":"notify","text":"Ready"}]}
                """);
        var loop = graph.nodes.stream().filter(node -> node.kind.equals("repeat")).findFirst().orElseThrow();
        var snapshot = graph.json();
        var edges = java.util.List.copyOf(graph.edges);
        graph.remember();
        loop.x -= 150;
        assertEquals(edges, graph.edges);
        assertEquals("3", loop.value("count"));
        assertTrue(graph.edges.stream().anyMatch(edge -> edge.from().equals(loop.id) && edge.output().equals("body")));
        assertTrue(graph.edges.stream().anyMatch(edge -> edge.from().equals(loop.id) && edge.output().equals("after")));
        graph.undo();
        assertEquals(snapshot, graph.json());
        assertEquals(snapshot, DollGraph.read(snapshot).json());
    }

    @Test void v6PendingSearchDoesNotReadDeclarationDefaultsAndRestoresManualInputs() {
        var graph = DollGraph.read(com.bitsson.gensokyou.testkit.DollSensorRoute.nearby(null, 8).toString());
        var search = graph.node("readboxes");
        assertEquals(6, graph.version);
        assertTrue(graph.check().issues().isEmpty(), graph.check().issues().toString());
        assertTrue(graph.pending(graph.node("visit")));
        assertNull(graph.targetAtStep(graph.node("back")));
        assertEquals(10, graph.document().price());
        assertEquals(List.of("position", "number", "number", "list<position>"), graph.ports(search).stream().map(DollGraph.Port::type).toList());
        var count = graph.make("sensor_count", 0, 0, "count");
        graph.make("op_arithmetic", 0, 0, "math");
        graph.make("read_variable", 0, 0, "reader");
        assertEquals(6, graph.version);
        assertEquals("wire_type", graph.connect(graph.port(count.id, "value", true), graph.port(search.id, "center", false)));
        assertEquals("", graph.connect(graph.port(count.id, "value", true), graph.port(search.id, "radius", false)));
        assertEquals(16, graph.document().program().maxRadius());
        graph.disconnect(search.id, "radius");
        assertEquals(4, graph.document().program().maxRadius());
        assertEquals("4", search.value("radius"));
        assertEquals("", graph.connect(graph.port("readhome", "value", true), graph.port(search.id, "center", false)));
        graph.disconnect(search.id, "center");
        assertFalse(search.values.has("center"));
    }

    @Test void v5SharedPositionCardReadsEachStepAndLaunchOverride() {
        var graph = DollGraph.read(DollOperationRoute.cruiseSource(80));
        assertEquals(DollTaskGraph.OPERATIONS_VERSION, graph.version);
        assertEquals(List.of("m0", "set", "m1"), graph.steps());
        assertTrue(graph.check().issues().isEmpty());
        assertEquals(3, graph.check().cost());
        assertEquals(List.of(1, 2, 3), graph.consumingSteps("read"));
        assertEquals(DollValue.number("80"), graph.valuesBefore(1).get("height"));
        assertEquals(DollValue.number("96"), graph.valuesBefore(3).get("height"));
        assertEquals(80, graph.targetAtStep(graph.node("m0")).pos().getY());
        assertEquals(96, graph.targetAtStep(graph.node("m1")).pos().getY());
        var document = DollTaskGraph.stored(graph.json(), true);
        graph.overrides = document.variables().overrides(DollOperationRoute.inputs(90), true); graph.previewChanged();
        assertEquals(90, graph.targetAtStep(graph.node("m0")).pos().getY());
        assertEquals(106, graph.targetAtStep(graph.node("m1")).pos().getY());
        assertEquals(DollValue.number("80"), graph.declaration(graph.node("height")).initial());
    }

    @Test void v5WritersProtectTypeRenameAndDeleteAndCompatibleRebindUndoesOnce() {
        var graph = DollGraph.read(DollOperationRoute.cruiseSource(80));
        for (var edge : List.copyOf(graph.edges)) if (edge.from().equals("read")) graph.delete(null, edge.id());
        graph.delete("read", null);
        var before = graph.json();
        var height = graph.declaration(graph.node("height"));
        assertThrows(IllegalArgumentException.class, () -> graph.delete("height", null));
        assertThrows(IllegalArgumentException.class, () -> graph.define(
                new DollVariables.Declaration(height.id(), "巡航高度", "string", true, new DollValue.Text("x"))));
        assertEquals(before, graph.json());
        var other = graph.make(DollVariables.DECLARE, 0, 0, "height2");
        graph.define(new DollVariables.Declaration(other.id, "备用高度", "number", true, DollValue.number("70")));
        graph.setTarget(graph.node("set"), "height2");
        assertEquals("height2", graph.node("set").value("ref"));
        graph.undo();
        assertEquals("height", graph.node("set").value("ref"));
        var text = graph.make(DollVariables.DECLARE, 0, 0, "note");
        graph.define(new DollVariables.Declaration(text.id, "备注", "string", false, new DollValue.Text("x")));
        var textRead = graph.make(DollVariables.READ, 0, 80, "noteRead");
        graph.bind(textRead, "note");
        var snapshot = graph.json();
        assertThrows(IllegalArgumentException.class, () -> graph.setTarget(graph.node("set"), "note"));
        assertEquals(snapshot, graph.json());
        assertEquals("wire_type", graph.connect(graph.port("noteRead", "value", true), graph.port("set", "value", false)));
    }

    @Test void v5ListRowsFollowTheirStableIdsWhenReorderedAndRestoreBackups() {
        var graph = DollGraph.liveBlank();
        var first = graph.make(DollVariables.DECLARE, 0, 0, "a");
        graph.define(new DollVariables.Declaration(first.id, "甲", "string", false, new DollValue.Text("沙子")));
        var second = graph.make(DollVariables.DECLARE, 0, 60, "b");
        graph.define(new DollVariables.Declaration(second.id, "乙", "string", false, new DollValue.Text("煤炭")));
        var out = graph.make(DollVariables.DECLARE, 400, 0, "out");
        graph.define(new DollVariables.Declaration(out.id, "清单", "list<string>", false, new DollValue.Sequence("string", List.of())));
        var readA = graph.make(DollVariables.READ, 0, 140, "readA"); graph.bind(readA, "a");
        var readB = graph.make(DollVariables.READ, 0, 220, "readB"); graph.bind(readB, "b");
        var list = graph.make(com.bitsson.gensokyou.ritual.doll.DollOperations.LIST, 200, 120, "list");
        var values = new JsonObject();
        values.addProperty("element", "string");
        var items = new JsonArray();
        var r1 = new JsonObject(); r1.addProperty("id", "r1"); r1.addProperty("value", "手填甲");
        var r2 = new JsonObject(); r2.addProperty("id", "r2"); r2.add("value", new com.google.gson.JsonPrimitive("煤炭"));
        items.add(r1); items.add(r2); values.add("items", items);
        graph.update(list, values);
        assertEquals("", graph.connect(graph.port("readA", "value", true), graph.port("list", "item:r1", false)));
        assertEquals("", graph.connect(graph.port("readB", "value", true), graph.port("list", "item:r2", false)));
        var set = graph.make(DollVariables.SET, 200, 300, "set");
        graph.setTarget(set, "out");
        assertEquals("", graph.connect(graph.port("list", "value", true), graph.port("set", "value", false)));
        assertEquals("", graph.connect(graph.port("start", "next", true), graph.port("set", "in", false)));
        assertEquals("", graph.connect(graph.port("set", "next", true), graph.port("end", "in", false)));
        assertEquals(List.of("沙子", "煤炭"), ((DollValue.Sequence) graph.valueAtStep(set)).items()
                .stream().map(value -> ((DollValue.Text) value).text()).toList());
        // Swap rows: wires stay on r1/r2 while manual backups remain on the row objects.
        var swapped = values.deepCopy();
        var swappedItems = new JsonArray();
        swappedItems.add(r2.deepCopy()); swappedItems.add(r1.deepCopy());
        swapped.add("items", swappedItems);
        graph.update(list, swapped);
        assertEquals(List.of("煤炭", "沙子"), ((DollValue.Sequence) graph.valueAtStep(set)).items()
                .stream().map(value -> ((DollValue.Text) value).text()).toList());
        assertTrue(graph.edges.stream().anyMatch(edge -> edge.to().equals("list") && edge.input().equals("item:r1") && edge.from().equals("readA")));
        // Disconnect restores the original manual backup of that row.
        graph.disconnect("list", "item:r1");
        assertEquals(List.of("煤炭", "手填甲"), ((DollValue.Sequence) graph.valueAtStep(set)).items()
                .stream().map(value -> ((DollValue.Text) value).text()).toList());
    }

    @Test void v5RecordObservationsOverridePerStepValues() {
        var graph = DollGraph.read(DollOperationRoute.cruiseSource(80));
        var document = DollTaskGraph.stored(graph.json(), true);
        graph.overrides = document.variables().overrides(DollOperationRoute.inputs(90), true); graph.previewChanged();
        var payload = new JsonArray();
        var observation = new JsonObject();
        observation.addProperty("step", 2); observation.addProperty("node", "set"); observation.addProperty("ref", "height");
        observation.addProperty("name", "巡航高度");
        observation.add("before", DollValue.number("90").json());
        observation.add("after", DollValue.number("106").json());
        payload.add(observation);
        graph.readObservations(payload);
        assertEquals(DollValue.number("90"), graph.valuesBefore(1).get("height"));
        assertEquals(DollValue.number("106"), graph.valuesBefore(3).get("height"));
        assertTrue(graph.observationLines().getFirst().contains("90 → 106"));
    }

    @Test void addingAnOperationUpgradesOnlyTheWorkingCopyAndUndoesCleanly() {
        var graph = DollGraph.liveBlank();
        var original = graph.json();
        assertEquals(3, graph.version);
        graph.remember();
        graph.make(com.bitsson.gensokyou.ritual.doll.DollOperations.POSITION, 10, 10, null);
        assertEquals(DollTaskGraph.OPERATIONS_VERSION, graph.version);
        graph.undo();
        assertEquals(3, graph.version);
        assertEquals(original, graph.json());
    }
}
