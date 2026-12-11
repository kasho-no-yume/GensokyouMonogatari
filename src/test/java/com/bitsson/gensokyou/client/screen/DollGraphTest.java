package com.bitsson.gensokyou.client.screen;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DollGraphTest {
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
