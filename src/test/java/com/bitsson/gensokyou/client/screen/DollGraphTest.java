package com.bitsson.gensokyou.client.screen;

import com.bitsson.gensokyou.ritual.doll.DollValue;
import com.bitsson.gensokyou.ritual.doll.DollVariables;
import com.bitsson.gensokyou.testkit.DollVariableRoute;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DollGraphTest {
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
}
