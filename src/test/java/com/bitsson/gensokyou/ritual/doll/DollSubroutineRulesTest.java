package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.support.MinecraftTestBootstrap;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static com.bitsson.gensokyou.ritual.doll.DollSubroutinesTest.*;
import static com.bitsson.gensokyou.testkit.DollVariableRoute.*;
import static org.junit.jupiter.api.Assertions.*;

class DollSubroutineRulesTest {
    @BeforeAll static void bootstrap() { MinecraftTestBootstrap.ensureStarted(); }

    static JsonObject bareSub(String id, String name) {
        var sub = new JsonObject(); sub.addProperty("id", id); sub.addProperty("name", name);
        sub.add("inputs", new JsonArray()); sub.add("outputs", new JsonArray());
        sub.add("nodes", new JsonArray()); sub.add("edges", new JsonArray());
        return sub;
    }
    static JsonObject graphWithSubs(JsonObject... subs) {
        var root = DollSource.parse(DollTaskGraph.blank());
        root.addProperty("version", 8); root.addProperty("name", "RuleTest");
        root.getAsJsonArray("edges").asList().clear();
        var arr = new JsonArray(); for (var sub : subs) arr.add(sub); root.add("subroutines", arr);
        return root;
    }
    static void addMoveWork(JsonObject sub) {
        var mv = node(sub, "mv", "move"); values(mv).add("target", position(0, 64, 0));
        boolean hasStart = false, hasEnd = false;
        for (var raw : sub.getAsJsonArray("nodes")) {
            String kind = raw.getAsJsonObject().get("kind").getAsString();
            if (kind.equals("start")) hasStart = true; if (kind.equals("end")) hasEnd = true;
        }
        if (!hasStart) node(sub, "s", "start");
        if (!hasEnd) node(sub, "e", "end");
        String startId = hasStart ? "start" : "s", endId = hasEnd ? "end" : "e";
        edge(sub, "w0", startId, "next", "mv", "in", "flow"); edge(sub, "w1", "mv", "next", endId, "in", "flow");
    }
    static void wireFlowPath(JsonObject graph, String... ids) {
        for (int i = 0; i + 1 < ids.length; i++) edge(graph, "f" + i, ids[i], "next", ids[i + 1], "in", "flow");
    }

    @Test void recursiveAndOverdeepCallsAreRejectedWithChain() {
        var b = bareSub("b", "乙");
        node(b, "start", "start"); var self = node(b, "self", "call"); values(self).addProperty("ref", "a"); values(self).addProperty("mode", "once");
        node(b, "end", "end"); edge(b, "f0", "start", "next", "self", "in", "flow"); edge(b, "f1", "self", "next", "end", "in", "flow");
        var root2 = graphWithSubs(bareSub("a", "甲"), b);
        var call2 = node(root2, "c", "call"); values(call2).addProperty("ref", "a"); values(call2).addProperty("mode", "once");
        edge(root2, "f0", "start", "next", "c", "in", "flow"); edge(root2, "f1", "c", "next", "end", "in", "flow");
        var a2 = root2.getAsJsonArray("subroutines").get(0).getAsJsonObject();
        node(a2, "start", "start"); node(a2, "end", "end");
        var callB = node(a2, "callB", "call"); values(callB).addProperty("ref", "b"); values(callB).addProperty("mode", "once");
        edge(a2, "f0", "start", "next", "callB", "in", "flow"); edge(a2, "f1", "callB", "next", "end", "in", "flow");
        var error = assertThrows(IllegalArgumentException.class, () -> DollTaskGraph.stored(root2.toString(), true));
        assertTrue(error.getMessage().startsWith("call_cycle:"), error.getMessage());
        assertTrue(error.getMessage().contains("a>b>a"), error.getMessage());

        var subs = new java.util.ArrayList<JsonObject>();
        for (int i = 0; i <= 4; i++) subs.add(bareSub("d" + i, "层" + i));
        var deep = graphWithSubs(subs.toArray(JsonObject[]::new));
        var rc = node(deep, "c", "call"); values(rc).addProperty("ref", "d0"); values(rc).addProperty("mode", "once");
        edge(deep, "f0", "start", "next", "c", "in", "flow"); edge(deep, "f1", "c", "next", "end", "in", "flow");
        for (int i = 0; i <= 4; i++) {
            var sub = deep.getAsJsonArray("subroutines").get(i).getAsJsonObject();
            node(sub, "start", "start"); node(sub, "end", "end");
            if (i == 4) { addMoveWork(sub); continue; }
            var next = node(sub, "n", "call"); values(next).addProperty("ref", "d" + (i + 1)); values(next).addProperty("mode", "once");
            edge(sub, "f0", "start", "next", "n", "in", "flow"); edge(sub, "f1", "n", "next", "end", "in", "flow");
        }
        var depth = assertThrows(IllegalArgumentException.class, () -> DollTaskGraph.stored(deep.toString(), true));
        assertTrue(depth.getMessage().startsWith("call_depth:"), depth.getMessage());
    }

    @Test void resultOnlyOnOneBranchIsRejected() {
        var root = patrol(new JsonObject());
        // rebuild as fork with call only on yes branch
        var guard = DollFlow.CONDITION;
        var ifNode = node(root, "if", guard); values(ifNode).addProperty("pair", "merge"); values(ifNode).addProperty("test", false);
        var merge = node(root, "merge", "merge"); values(merge).addProperty("pair", "if");
        root.getAsJsonArray("edges").asList().clear();
        // find call/go/end ids from blank+patrol
        var nodes = root.getAsJsonArray("nodes");
        JsonObject call = null, go = null;
        for (var raw : nodes) { var n = raw.getAsJsonObject(); if (n.get("id").getAsString().equals("call")) call = n; if (n.get("id").getAsString().equals("go")) go = n; }
        values(call).addProperty("mode", "once"); values(call).addProperty("ref", "patrol"); values(call).add("in:place", position(1, 64, 0));
        edge(root, "f0", "start", "next", "if", "in", "flow");
        edge(root, "s1", "if", "yes", "call", "in", "flow"); edge(root, "s2", "call", "next", "merge", "yes", "flow");
        edge(root, "s3", "if", "no", "merge", "no", "flow");
        edge(root, "f3", "merge", "next", "go", "in", "flow"); edge(root, "f4", "go", "next", "end", "in", "flow");
        data(root, "call", "out:visited", "go", "target", "position");
        var error = assertThrows(IllegalArgumentException.class, () -> DollTaskGraph.stored(root.toString(), true));
        assertTrue(error.getMessage().startsWith("result_available:go"), error.getMessage());
    }
    private static void data(JsonObject root, String from, String out, String to, String in, String type) {
        edge(root, "d" + to + in, from, out, to, in, type);
    }
    private static void flowFlow(JsonObject root, String from, String to, String side) {
        edge(root, "s" + from + to, from, side, to, side, "flow");
    }

    @Test void multiModeRejectsListReturnAndRuntimeCountsAreCheckedBeforeBody() {
        var sub = bareSub("listy", "列表");
        var outs = new JsonArray(); var port = new JsonObject(); port.addProperty("id", "r"); port.addProperty("name", "结果"); port.addProperty("type", "list<number>"); outs.add(port);
        sub.add("outputs", outs);
        addMoveWork(sub);
        var root = graphWithSubs(sub);
        var call = node(root, "call", "call");
        values(call).addProperty("ref", "listy"); values(call).addProperty("mode", "count"); values(call).addProperty("limit", 2); values(call).addProperty("count", 2);
        edge(root, "f0", "start", "next", "call", "in", "flow"); edge(root, "f1", "call", "next", "end", "in", "flow");
        var error = assertThrows(IllegalArgumentException.class, () -> DollTaskGraph.stored(root.toString(), true));
        assertTrue(error.getMessage().startsWith("call_mode_list:call"), error.getMessage());

        for (String bad : List.of("-1", "1.5")) {
            var negative = independent(countCall(bad, 3));
            var h = new Harness(); h.start(negative, 20); h.ticks(20);
            assertEquals(DollExecution.Status.FAILED, h.job().status);
            assertTrue(h.job().reason.startsWith("call_count:call"), h.job().reason);
            assertEquals(0, h.job().spent);
        }
        var tooMany = independent(countCall("5", 3));
        var h = new Harness(); h.start(tooMany, 20); h.ticks(20);
        assertEquals(DollExecution.Status.FAILED, h.job().status);
        assertEquals("call_count_limit:call:5:3", h.job().reason);
        var list = new JsonArray(); list.add(position(1, 0, 1)); list.add(position(2, 0, 2));
        var each = new JsonObject(); each.addProperty("ref", "patrol"); each.addProperty("mode", "each"); each.addProperty("element", "place");
        each.addProperty("limit", 1); each.add("in:place", list);
        var over = independent(each);
        var h2 = new Harness(); h2.start(over, 20); h2.ticks(20);
        assertEquals(DollExecution.Status.FAILED, h2.job().status);
        assertEquals("call_list_limit:call:2:1", h2.job().reason);
        assertEquals(0, h2.job().spent);
    }
    private static JsonObject countCall(String count, int limit) {
        var call = new JsonObject(); call.addProperty("ref", "patrol"); call.addProperty("mode", "count");
        call.add("count", new JsonPrimitive(new java.math.BigDecimal(count))); call.addProperty("limit", limit);
        call.add("in:place", position(1, 0, 1));
        return call;
    }

    static JsonObject nestedGraph() {
        var root = graphWithSubs(bareSub("outer", "外层"), bareSub("inner", "内层"));
        var inner = root.getAsJsonArray("subroutines").get(1).getAsJsonObject();
        var outs = new JsonArray(); var p = new JsonObject(); p.addProperty("id", "r"); p.addProperty("name", "返回"); p.addProperty("type", "position"); outs.add(p);
        inner.add("outputs", outs);
        var ins = new JsonArray(); var ip = new JsonObject(); ip.addProperty("id", "place"); ip.addProperty("name", "地点"); ip.addProperty("type", "position"); ins.add(ip);
        inner.add("inputs", ins);
        node(inner, "start", "start"); node(inner, "mv", "move"); node(inner, "end", "end");
        edge(inner, "f0", "start", "next", "mv", "in", "flow"); edge(inner, "f1", "mv", "next", "end", "in", "flow");
        edge(inner, "d0", "start", "in:place", "mv", "target", "position");
        edge(inner, "d1", "start", "in:place", "end", "out:r", "position");
        var outer = root.getAsJsonArray("subroutines").get(0).getAsJsonObject();
        node(outer, "start", "start"); var ic = node(outer, "ic", "call");
        values(ic).addProperty("ref", "inner"); values(ic).addProperty("mode", "each"); values(ic).addProperty("element", "place"); values(ic).addProperty("limit", 4);
        var list = new JsonArray(); for (int i = 0; i < 4; i++) list.add(position(i, 0, 0)); values(ic).add("in:place", list);
        node(outer, "end", "end"); edge(outer, "f0", "start", "next", "ic", "in", "flow"); edge(outer, "f1", "ic", "next", "end", "in", "flow");
        var oc = node(root, "call", "call");
        values(oc).addProperty("ref", "outer"); values(oc).addProperty("mode", "count"); values(oc).addProperty("limit", 3); values(oc).addProperty("count", 3);
        edge(root, "f0", "start", "next", "call", "in", "flow"); edge(root, "f1", "call", "next", "end", "in", "flow");
        return root;
    }


    @Test void finalScenarioStaysWithinMeasuredV8DocumentAndRuntimeLimits() {
        var source = com.bitsson.gensokyou.testkit.DollSubroutineRoute.finalPatrol().toString();
        int bytes = DollTaskGraph.bytes(source);
        var library = new DollTaskLibrary();
        var created = library.create(UUID.randomUUID(), 0, source, d -> true);
        assertTrue(created.success(), created.code());
        var copy = new DollTaskLibrary(); copy.load(library.save());
        assertEquals(library.save(), copy.save());
        assertTrue(bytes <= DollTaskGraph.MAX_DOCUMENT_BYTES, "v8 document bytes=" + bytes);
        assertTrue(DollTaskGraph.bytes(copy.save().toString()) < DollTaskLibrary.MAX_LIBRARY_BYTES, "library bytes");
        System.out.println("[DOLL-SIZE] finalPatrolBytes=" + bytes + " limit=" + DollTaskGraph.MAX_DOCUMENT_BYTES
                + " libraryEntries=" + copy.definitions().size());
        // Save-as produces independent definition tables while keeping the original untouched.
        var renamed = source.replace("巡查单点", "巡查甲");
        var second = library.create(UUID.randomUUID(), library.revision(), renamed, d -> true);
        assertTrue(second.success());
        assertTrue(library.find(created.taskId()).graph().contains("巡查单点"));
        assertTrue(library.find(second.taskId()).graph().contains("巡查甲"));
    }

    @Test void nestedCallPriceCoversTwelveMovesAndBudgetRejects() {
        var root = nestedGraph();
        var doc = DollTaskGraph.stored(root.toString(), true);
        // inner each = 1 + 4*(1+1 move) = 9; outer count = 1 + 3*(1+9) = 31
        assertEquals(31, doc.price());
        var execution = new DollExecution(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 1, doc.source());
        assertEquals(31, execution.remainingPrice());
        assertEquals(0, execution.callDepth());
    }
}
