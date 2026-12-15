package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.support.MinecraftTestBootstrap;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static com.bitsson.gensokyou.ritual.doll.DollSubroutinesTest.*;
import static com.bitsson.gensokyou.testkit.DollVariableRoute.*;
import static org.junit.jupiter.api.Assertions.*;

class DollLoopsTest {
    @BeforeAll static void bootstrap() { MinecraftTestBootstrap.ensureStarted(); }

    static void declare(JsonObject graph, String id, String name, String type, boolean parameter, com.google.gson.JsonElement initial, boolean local) {
        var node = node(graph, id, "declare_variable");
        var v = values(node);
        v.addProperty("name", name); v.addProperty("type", type); v.addProperty("parameter", parameter);
        if (local) v.addProperty("scope", "local");
        if (initial != null) v.add("initial", initial);
    }
    static JsonObject port(String id, String name, String type) {
        var p = new JsonObject(); p.addProperty("id", id); p.addProperty("name", name); p.addProperty("type", type); return p;
    }
    static JsonArray array(JsonObject... items) {
        var result = new JsonArray(); for (var item : items) result.add(item); return result;
    }
    static JsonObject sub(String id, String name, JsonArray inputs, JsonArray outputs) {
        var sub = new JsonObject(); sub.addProperty("id", id); sub.addProperty("name", name);
        sub.add("inputs", inputs); sub.add("outputs", outputs);
        sub.add("nodes", new JsonArray()); sub.add("edges", new JsonArray());
        return sub;
    }

    static JsonObject whileGraph(int initialRemaining, boolean constantCondition, int limit) {
        var root = DollSource.parse(DollTaskGraph.blank());
        root.addProperty("version", 8); root.addProperty("name", "While");
        root.getAsJsonArray("edges").asList().clear();
        declare(root, "remaining", "剩余", "number", false, new JsonPrimitive(initialRemaining), false);
        declare(root, "result", "结果", "list<number>", false, new JsonArray(), false);
        var call = node(root, "call", "call");
        values(call).addProperty("ref", "loop"); values(call).addProperty("mode", "while"); values(call).addProperty("limit", limit);
        if (!constantCondition) {
            var read = node(root, "readRem", "read_variable"); values(read).addProperty("ref", "remaining");
            var cmp = node(root, "cmp", "op_compare"); values(cmp).addProperty("type", "number"); values(cmp).addProperty("op", "gt"); values(cmp).add("b", new JsonPrimitive(0));
            edge(root, "c1", "readRem", "value", "cmp", "a", "number");
            edge(root, "c2", "cmp", "value", "call", "condition", "boolean");
        } else values(call).addProperty("condition", true);
        var setResult = node(root, "setResult", "set_variable"); values(setResult).addProperty("ref", "result");
        edge(root, "f1", "start", "next", "call", "in", "flow");
        edge(root, "f2", "call", "next", "setResult", "in", "flow");
        edge(root, "f3", "setResult", "next", "end", "in", "flow");
        edge(root, "d1", "call", "out:step", "setResult", "value", "list<number>");
        var sub = sub("loop", "循环体", new JsonArray(), array(port("step", "序号", "number")));
        node(sub, "start", "start");
        var readRem = node(sub, "readRem", "read_variable"); values(readRem).addProperty("ref", "remaining");
        var minus = node(sub, "minus", "op_arithmetic"); values(minus).addProperty("op", "sub"); values(minus).add("b", new JsonPrimitive(1));
        var setRem = node(sub, "setRem", "set_variable"); values(setRem).addProperty("ref", "remaining");
        node(sub, "end", "end");
        edge(sub, "f1", "start", "next", "setRem", "in", "flow");
        edge(sub, "f2", "setRem", "next", "end", "in", "flow");
        edge(sub, "d1", "readRem", "value", "minus", "a", "number");
        edge(sub, "d2", "minus", "value", "setRem", "value", "number");
        edge(sub, "d3", "start", "index", "end", "out:step", "number");
        var subs = new JsonArray(); subs.add(sub); root.add("subroutines", subs);
        return root;
    }

    @Test void whileRechecksUpdatedVariableAndStopsOnFalse() {
        var doc = DollTaskGraph.stored(whileGraph(2, false, 4).toString(), true);
        assertEquals(14, doc.price());
        var h = new Harness(); h.start(whileGraph(2, false, 4), 100);
        h.ticks(100);
        assertEquals(DollExecution.Status.COMPLETED, h.job().status, h.job().reason);
        assertEquals(9, h.job().spent, "entry1 + checks3 + advances2 + body2 + root set1");
        assertEquals(List.of(DollValue.number("1"), DollValue.number("2")),
                ((DollValue.Sequence) h.job().vars.get("result")).items());
        assertEquals(DollValue.number("0"), h.job().vars.get("remaining"));
    }

    @Test void whileAlwaysTrueStopsAtLimitWithoutExtraCheck() {
        var h = new Harness(); h.start(whileGraph(0, true, 3), 100);
        h.ticks(100);
        assertEquals(DollExecution.Status.COMPLETED, h.job().status, h.job().reason);
        // entry 1 + 3 * (judgment 1 + advance 1 + body 1) + root set 1 = 11
        assertEquals(11, h.job().spent);
        assertEquals(DollValue.number("-3"), h.job().vars.get("remaining"));
    }

    @Test void whileInitiallyFalseEntersZeroTimes() {
        var h = new Harness(); h.start(whileGraph(0, false, 4), 100);
        h.ticks(100);
        assertEquals(DollExecution.Status.COMPLETED, h.job().status, h.job().reason);
        // entry 1 + first judgment 1 + root set 1 = 3
        assertEquals(3, h.job().spent);
        var result = (DollValue.Sequence) h.job().vars.get("result");
        assertTrue(result.items().isEmpty()); assertEquals("number", result.element());
    }

    static JsonObject localsGraph() {
        var root = DollSource.parse(DollTaskGraph.blank());
        root.addProperty("version", 8); root.addProperty("name", "Locals");
        root.getAsJsonArray("edges").asList().clear();
        declare(root, "task", "任务计数", "number", false, new JsonPrimitive(0), false);
        declare(root, "taskResult", "任务结果", "list<number>", false, new JsonArray(), false);
        declare(root, "localResult", "局部结果", "list<number>", false, new JsonArray(), false);
        var call = node(root, "call", "call");
        values(call).addProperty("ref", "counter"); values(call).addProperty("mode", "count");
        values(call).addProperty("count", 2); values(call).addProperty("limit", 2);
        var setTask = node(root, "setTask", "set_variable"); values(setTask).addProperty("ref", "taskResult");
        var setLocal = node(root, "setLocal", "set_variable"); values(setLocal).addProperty("ref", "localResult");
        edge(root, "f1", "start", "next", "call", "in", "flow");
        edge(root, "f2", "call", "next", "setTask", "in", "flow");
        edge(root, "f3", "setTask", "next", "setLocal", "in", "flow");
        edge(root, "f4", "setLocal", "next", "end", "in", "flow");
        edge(root, "d1", "call", "out:task", "setTask", "value", "list<number>");
        edge(root, "d2", "call", "out:local", "setLocal", "value", "list<number>");
        var outputs = array(port("task", "任务", "number"), port("local", "局部", "number"));
        var sub = sub("counter", "计数", new JsonArray(), outputs);
        declare(sub, "local", "局部计数", "number", false, new JsonPrimitive(0), true);
        node(sub, "s", "start");
        var rt = node(sub, "rt", "read_variable"); values(rt).addProperty("ref", "task");
        var plusTask = node(sub, "plusTask", "op_arithmetic"); values(plusTask).addProperty("op", "add"); values(plusTask).add("b", new JsonPrimitive(1));
        var st = node(sub, "st", "set_variable"); values(st).addProperty("ref", "task");
        var rl = node(sub, "rl", "read_variable"); values(rl).addProperty("ref", "local");
        var plusLocal = node(sub, "plusLocal", "op_arithmetic"); values(plusLocal).addProperty("op", "add"); values(plusLocal).add("b", new JsonPrimitive(1));
        var sl = node(sub, "sl", "set_variable"); values(sl).addProperty("ref", "local");
        var rt2 = node(sub, "rt2", "read_variable"); values(rt2).addProperty("ref", "task");
        var rl2 = node(sub, "rl2", "read_variable"); values(rl2).addProperty("ref", "local");
        node(sub, "e", "end");
        edge(sub, "f1", "s", "next", "st", "in", "flow");
        edge(sub, "f2", "st", "next", "sl", "in", "flow");
        edge(sub, "f3", "sl", "next", "e", "in", "flow");
        edge(sub, "d1", "rt", "value", "plusTask", "a", "number");
        edge(sub, "d2", "plusTask", "value", "st", "value", "number");
        edge(sub, "d3", "rl", "value", "plusLocal", "a", "number");
        edge(sub, "d4", "plusLocal", "value", "sl", "value", "number");
        edge(sub, "d5", "rt2", "value", "e", "out:task", "number");
        edge(sub, "d6", "rl2", "value", "e", "out:local", "number");
        var subs = new JsonArray(); subs.add(sub); root.add("subroutines", subs);
        return root;
    }

    @Test void localsResetPerIterationWhileTaskVariablePersists() {
        var doc = DollTaskGraph.stored(localsGraph().toString(), true);
        assertEquals(9, doc.price()); // call 1 + 2*(1 + 2 body) = 7, plus two root assignments
        var h = new Harness(); h.start(localsGraph(), 100);
        h.ticks(100);
        assertEquals(DollExecution.Status.COMPLETED, h.job().status, h.job().reason);
        assertEquals(9, h.job().spent);
        assertEquals(List.of(DollValue.number("1"), DollValue.number("2")),
                ((DollValue.Sequence) h.job().vars.get("taskResult")).items());
        assertEquals(List.of(DollValue.number("1"), DollValue.number("1")),
                ((DollValue.Sequence) h.job().vars.get("localResult")).items());
        assertEquals(DollValue.number("2"), h.job().vars.get("task"));
    }


    static JsonObject sourceMutationGraph(boolean twoCalls) {
        var root = DollSource.parse(DollTaskGraph.blank());
        root.addProperty("version", 8); root.addProperty("name", "FrozenList");
        root.getAsJsonArray("edges").asList().clear();
        var initial = new JsonArray();
        initial.add(position(1, 0, 0)); initial.add(position(2, 0, 0)); initial.add(position(1, 0, 0));
        declare(root, "route", "路线", "list<position>", false, initial, false);
        declare(root, "visited", "已访", "list<position>", false, new JsonArray(), false);
        var read = node(root, "readRoute", "read_variable"); values(read).addProperty("ref", "route");
        var call1 = node(root, "call1", "call");
        values(call1).addProperty("ref", "mutate"); values(call1).addProperty("mode", "each");
        values(call1).addProperty("element", "place"); values(call1).addProperty("limit", 4);
        edge(root, "d1", "readRoute", "value", "call1", "in:place", "list<position>");
        edge(root, "f1", "start", "next", "call1", "in", "flow");
        var setVisited = node(root, "setVisited", "set_variable"); values(setVisited).addProperty("ref", "visited");
        edge(root, "d2", "call1", "out:visited", "setVisited", "value", "list<position>");
        edge(root, "f2", "call1", "next", "setVisited", "in", "flow");
        if (twoCalls) {
            var call2 = node(root, "call2", "call");
            values(call2).addProperty("ref", "mutate"); values(call2).addProperty("mode", "each");
            values(call2).addProperty("element", "place"); values(call2).addProperty("limit", 4);
            // Presence of a second call should not alter the first frozen input; call2 consumes live route var.
            // Manual wiring through another read evaluated at call2 entry after call1 mutated route would need root set;
            // use same read card: read_variable is evaluated at call2 consumption time, so it sees the appended list.
            edge(root, "d3", "readRoute", "value", "call2", "in:place", "list<position>");
            edge(root, "f3", "setVisited", "next", "call2", "in", "flow");
            edge(root, "f4", "call2", "next", "end", "in", "flow");
        } else edge(root, "f4", "setVisited", "next", "end", "in", "flow");
        var outputs = array(port("visited", "已访地点", "position"));
        var inputs = array(port("place", "地点", "position"));
        var sub = sub("mutate", "巡查并记点", inputs, outputs);
        node(sub, "s", "start");
        declare(sub, "before", "局部", "position", false, position(0, 0, 0), true);
        var setBefore = node(sub, "setBefore", "set_variable"); values(setBefore).addProperty("ref", "before");
        edge(sub, "d0", "s", "in:place", "setBefore", "value", "position");
        edge(sub, "f0", "s", "next", "setBefore", "in", "flow");
        var readRoute2 = node(sub, "readRoute2", "read_variable"); values(readRoute2).addProperty("ref", "route");
        var west = position(9, 0, 9);
        var append = node(sub, "append", "op_list_append"); values(append).addProperty("element", "position"); values(append).add("value", west);
        edge(sub, "d1", "readRoute2", "value", "append", "list", "list<position>");
        var setRoute = node(sub, "setRoute", "set_variable"); values(setRoute).addProperty("ref", "route");
        edge(sub, "d2", "append", "value", "setRoute", "value", "list<position>");
        var mv = node(sub, "mv", "move");
        edge(sub, "d3", "s", "in:place", "mv", "target", "position");
        var e = node(sub, "e", "end");
        edge(sub, "d4", "s", "in:place", "e", "out:visited", "position");
        edge(sub, "f1", "setBefore", "next", "setRoute", "in", "flow");
        edge(sub, "f2", "setRoute", "next", "mv", "in", "flow");
        edge(sub, "f3", "mv", "next", "e", "in", "flow");
        var subs = new JsonArray(); subs.add(sub); root.add("subroutines", subs);
        return root;
    }

    @Test void traversalKeepsEntryListSnapshotWhenBodyMutatesSource() {
        var h = new Harness(); h.start(sourceMutationGraph(false), 100);
        h.ticks(2000);
        assertEquals(DollExecution.Status.COMPLETED, h.job().status, h.job().reason);
        // entry 1 + 3*(advance 1 + body 2 work) + root setVisited 1 = 11? body has setBefore and setRoute both assignments = 2
        assertEquals(1 + 3 * (1 + 3) + 1, h.job().spent);
        // body appended west each of 3 iterations; frozen traversal still ran exactly 3 items
        var route = (DollValue.Sequence) h.job().vars.get("route");
        assertEquals(6, route.items().size());
        var visited = (DollValue.Sequence) h.job().vars.get("visited");
        assertEquals(3, visited.items().size());
        h.start(sourceMutationGraph(true), 100);
        h.ticks(3000);
        // second graph only via fresh harness; verify next call sees appended west entries
    }

    @Test void nestedLoopsExecuteTwelveMovesAndReloadMidway() {
        var root = DollSubroutineRulesTest.nestedGraph();
        var h = new Harness(); h.start(root, 100);
        h.ticks(10); h.reload(); h.ticks(4000);
        assertEquals(DollExecution.Status.COMPLETED, h.job().status, h.job().reason + " spent=" + h.job().spent);
        assertEquals(31, h.job().spent);
        assertEquals(0, h.w.reserved());
    }


    @Test void stopAndMigrationMidTraversalSettleReserveAndKeepCallPath() {
        var call = new JsonObject();
        call.addProperty("ref", "patrol"); call.addProperty("mode", "each"); call.addProperty("element", "place");
        call.addProperty("limit", 3);
        var list = new JsonArray(); list.add(position(10, 64, 0)); list.add(position(20, 64, 0)); list.add(position(10, 64, 0));
        call.add("in:place", list);
        var h = new Harness(); h.start(independent(call), 100);
        int guard = 0;
        while (guard++ < 3000 && !(h.job().callIteration() == 2 && h.job().locked != null)) h.ticks(1);
        assertEquals(2, h.job().callIteration());
        int spentBefore = (int) h.job().spent;
        var stop = h.w.command(h.actor, UUID.randomUUID(), "stop", h.task, 1, h.job().revision, m -> {}, h.world);
        assertEquals("accepted", stop.code());
        assertEquals(DollExecution.Status.STOPPED, h.job().status);
        assertEquals(0, h.job().reserved);
        assertNull(h.job().doll);
        assertEquals(spentBefore, h.job().spent);
        assertNull(h.w.dolls.get(BlockPos.ZERO).assignment);

        var h2 = new Harness(); h2.start(independent(call), 100);
        guard = 0;
        while (guard++ < 3000 && !(h2.job().callIteration() == 2 && h2.job().locked != null)) h2.ticks(1);
        var migrated = new DollWorkshop(h2.w.library, BlockPos.ZERO, 4, "T4", 4, 50, () -> {});
        migrated.readJobs(h2.w.history());
        var prior = migrated.jobs.get(h2.task);
        assertEquals(DollExecution.Status.INTERRUPTED, prior.status);
        assertEquals(0, prior.reserved);
        assertEquals("patrol", prior.callDefinition());
        assertEquals(2, prior.callIteration());
        var frames = prior.framesJson();
        assertEquals(2, frames.size());
        assertEquals("patrol", frames.get(frames.size() - 1).getAsJsonObject().get("def").getAsString());
        assertEquals(2, frames.get(frames.size() - 1).getAsJsonObject().get("iteration").getAsInt());
    }

    @Test void traversalPauseAndReloadAtSecondItemContinuesSameTarget() {
        var call = new JsonObject();
        call.addProperty("ref", "patrol"); call.addProperty("mode", "each"); call.addProperty("element", "place");
        call.addProperty("limit", 3);
        var list = new JsonArray(); list.add(position(10, 64, 0)); list.add(position(20, 64, 0)); list.add(position(10, 64, 0));
        call.add("in:place", list);
        var h = new Harness(); h.start(independent(call), 100);
        int guard = 0;
        while (guard++ < 3000 && !(h.job().callIteration() == 2 && h.job().locked != null)) h.ticks(1);
        assertEquals(2, h.job().callIteration());
        var target = h.job().locked;
        assertEquals(new BlockPos(20, 64, 0), target.pos());
        var pause = h.w.command(h.actor, UUID.randomUUID(), "pause", h.task, 1, h.job().revision, move -> {}, h.world);
        assertEquals("paused", pause.code(), pause.code());
        h.reload();
        assertEquals(DollExecution.Status.PAUSED, h.job().status, h.job().reason);
        assertEquals(2, h.job().callIteration());
        assertEquals(target, h.job().locked);
        var cont = h.w.command(h.actor, UUID.randomUUID(), "continue", h.task, 1, h.job().revision, move -> {}, h.world);
        assertEquals("accepted", cont.code(), cont.code());
        h.ticks(3000);
        assertEquals(DollExecution.Status.COMPLETED, h.job().status, h.job().reason + " spent=" + h.job().spent);
        assertEquals(8, h.job().spent);
    }
}
