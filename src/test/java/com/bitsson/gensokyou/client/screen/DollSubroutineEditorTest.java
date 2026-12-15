package com.bitsson.gensokyou.client.screen;

import com.bitsson.gensokyou.ritual.doll.DollTaskGraph;
import com.bitsson.gensokyou.support.MinecraftTestBootstrap;
import com.bitsson.gensokyou.testkit.DollVariableRoute;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DollSubroutineEditorTest {
    @BeforeAll static void bootstrap() { MinecraftTestBootstrap.ensureStarted(); }

    static DollGraph extractMoveGraph() {
        return DollGraph.read(DollVariableRoute.graph(1, false).toString());
    }

    @Test void extractionPromotesInputTransfersBackupAndUndoesOnce() {
        var graph = extractMoveGraph();
        var move = graph.node("m0");
        move.values.add("target", DollVariableRoute.position(33, 70, 44));
        var before = graph.json();
        var preview = graph.previewExtraction(Set.of("m0"));
        assertTrue(preview.ok(), preview.conflicts().toString());
        assertEquals(1, preview.inputs().size());
        assertEquals("东仓", preview.inputs().getFirst().name());
        assertEquals("position", preview.inputs().getFirst().type());
        assertEquals(before, graph.json(), "preview is read-only");
        var call = graph.extractSubroutine(Set.of("m0"), "巡查单点");
        assertEquals(8, graph.version);
        assertEquals("call", call.kind);
        var sub = graph.subroutine(call.value("ref"));
        assertNotNull(sub); assertEquals("巡查单点", sub.name);
        assertEquals(1, sub.inputs.size()); assertEquals("东仓", sub.inputs.getFirst().name());
        assertNull(graph.node("m0"));
        assertEquals(1, graph.edges.stream().filter(e -> e.from().equals("read") && e.to().equals(call.id)).count());
        assertEquals(1, graph.edges.stream().filter(e -> e.to().equals(call.id) && e.input().startsWith("in:")).count());
        var extractedMove = sub.nodes.stream().filter(n -> n.id.equals("m0")).findFirst().orElseThrow();
        assertFalse(extractedMove.values.has("target"));
        assertTrue(call.values.has("in:" + sub.inputs.getFirst().id()));
        var doc = DollTaskGraph.stored(graph.json(), true);
        assertEquals(1, doc.subroutines().size());
        assertEquals(2, doc.price());
        graph.undo();
        assertEquals(before, graph.json());
        graph.redo();
        assertEquals(8, graph.version);
    }

    @Test void extractionRejectsHalfBranch() {
        var graph = extractMoveGraph();
        var startEdge = graph.edges.stream().filter(e -> e.from().equals("start") && e.type().equals("flow")).findFirst().orElseThrow();
        var condition = graph.place("condition", 0, 0, startEdge);
        var preview = graph.previewExtraction(Set.of(condition.id));
        assertFalse(preview.ok());
        assertTrue(preview.conflicts().getFirst().startsWith("extract_half_branch"), preview.conflicts().toString());
    }

    @Test void signatureConflictAndUsedDefinitionAreProtected() {
        var graph = extractMoveGraph();
        var call = graph.extractSubroutine(Set.of("m0"), "巡查单点");
        var sub = graph.subroutine(call.value("ref"));
        graph.renameSubroutine(sub.id, "巡查");
        assertEquals("巡查", graph.subroutine(sub.id).name);
        assertThrows(IllegalArgumentException.class, () -> graph.updateSubroutine(sub.id, "巡查",
                List.of(), sub.outputs));
        assertThrows(IllegalArgumentException.class, () -> graph.deleteSubroutine(sub.id));
        assertNotNull(graph.subroutine(sub.id));
    }


    @Test void extractionOfCallCardCreatesNestedDefinitionAndNamedReturn() {
        var source = com.bitsson.gensokyou.testkit.DollSubroutineRoute.singlePatrol(new net.minecraft.core.BlockPos(10, 64, 20));
        var graph = DollGraph.read(source.toString());
        var preview = graph.previewExtraction(Set.of("call"));
        assertTrue(preview.ok(), preview.conflicts().toString());
        assertEquals(0, preview.inputs().size());
        assertEquals(1, preview.outputs().size());
        var outer = graph.extractSubroutine(Set.of("call"), "外层巡查");
        var sub = graph.subroutine(outer.value("ref"));
        assertEquals(2, graph.subroutines.size());
        assertEquals(1, sub.outputs.size());
        var inner = sub.nodes.stream().filter(n -> n.kind.equals("call")).findFirst().orElseThrow();
        assertEquals("patrol", inner.value("ref"));
        var stored = DollTaskGraph.stored(graph.json(), true);
        assertEquals(2, stored.subroutines().size());
    }

    @Test void extractionCopiesSharedSensorIntoSubgraph() {
        var graph = DollGraph.read(DollVariableRoute.graph(2, false).toString());
        var graphDoc = DollTaskGraph.stored(graph.json(), true);
        assertNotNull(graphDoc);
        // Add a self sensor feeding both moves through a split position card.
        var sensor = graph.make("sensor_self", 0, 0, "self");
        var split = graph.make("op_split_position", 0, 100, "split");
        graph.connect(graph.port("self", "value", true), graph.port("split", "value", false));
        var target = graph.make("op_position", 0, 200, "pos");
        graph.connect(graph.port("split", "y", true), graph.port("pos", "y", false));
        graph.connect(graph.port("pos", "value", true), graph.port("m0", "target", false));
        var pos2 = graph.make("op_position", 0, 300, "pos2");
        graph.connect(graph.port("split", "y", true), graph.port("pos2", "y", false));
        graph.connect(graph.port("pos2", "value", true), graph.port("m1", "target", false));
        var preview = graph.previewExtraction(Set.of("m0", "m1"));
        assertTrue(preview.ok(), preview.conflicts().toString());
        var call = graph.extractSubroutine(Set.of("m0", "m1"), "连走两处");
        var sub = graph.subroutine(call.value("ref"));
        assertTrue(sub.nodes.stream().anyMatch(n -> n.kind.equals("sensor_self")), "sensor is cloned inside");
        assertEquals(1, sub.nodes.stream().filter(n -> n.kind.equals("sensor_self")).count());
        var doc = DollTaskGraph.stored(graph.json(), true);
        assertNotNull(doc);
    }
}
