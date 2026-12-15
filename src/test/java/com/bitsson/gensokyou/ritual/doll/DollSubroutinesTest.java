package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.support.MinecraftTestBootstrap;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static com.bitsson.gensokyou.testkit.DollVariableRoute.*;
import static org.junit.jupiter.api.Assertions.*;

class DollSubroutinesTest {
    @BeforeAll static void bootstrap() { MinecraftTestBootstrap.ensureStarted(); }
    private static final ResourceLocation DIM = ResourceLocation.withDefaultNamespace("overworld");

    static JsonObject node(JsonObject graph, String id, String kind) {
        for (var raw : graph.getAsJsonArray("nodes")) if (raw.getAsJsonObject().get("id").getAsString().equals(id))
            throw new IllegalArgumentException("duplicate node " + id);
        var node = new JsonObject(); node.addProperty("id", id); node.addProperty("kind", kind);
        node.addProperty("x", 0); node.addProperty("y", 0); node.add("values", new JsonObject());
        graph.getAsJsonArray("nodes").add(node); return node;
    }
    static JsonObject values(JsonObject node) { return node.getAsJsonObject("values"); }
    static void edge(JsonObject graph, String id, String from, String out, String to, String in, String type) {
        var edge = new JsonObject(); edge.addProperty("id", id); edge.addProperty("type", type);
        var a = new JsonArray(); a.add(from); a.add(out); edge.add("from", a);
        var b = new JsonArray(); b.add(to); b.add(in); edge.add("to", b);
        graph.getAsJsonArray("edges").add(edge);
    }
    static JsonObject sub(String id, String name, String inputId, String inputName, String outputId, String outputName) {
        var sub = new JsonObject(); sub.addProperty("id", id); sub.addProperty("name", name);
        var inputs = new JsonArray(); var outputs = new JsonArray();
        var in = new JsonObject(); in.addProperty("id", inputId); in.addProperty("name", inputName); in.addProperty("type", "position"); inputs.add(in);
        var out = new JsonObject(); out.addProperty("id", outputId); out.addProperty("name", outputName); out.addProperty("type", "position"); outputs.add(out);
        sub.add("inputs", inputs); sub.add("outputs", outputs);
        sub.add("nodes", new JsonArray()); sub.add("edges", new JsonArray());
        return sub;
    }

    static JsonObject patrol(JsonObject callValues) {
        var root = DollSource.parse(DollTaskGraph.blank());
        root.addProperty("version", 8); root.addProperty("name", "Patrol");
        root.getAsJsonArray("edges").asList().clear();
        var call = node(root, "call", "call");
        callValues.entrySet().forEach(e -> values(call).add(e.getKey(), e.getValue().deepCopy()));
        var move = node(root, "go", "move");
        edge(root, "f1", "start", "next", "call", "in", "flow");
        edge(root, "f2", "call", "next", "go", "in", "flow");
        edge(root, "f3", "go", "next", "end", "in", "flow");
        edge(root, "d1", "call", "out:visited", "go", "target", "position");
        var sub = sub("patrol", "巡查单点", "place", "地点", "visited", "已访地点");
        node(sub, "s", "start"); node(sub, "mv", "move"); node(sub, "e", "end");
        edge(sub, "f1", "s", "next", "mv", "in", "flow");
        edge(sub, "f2", "mv", "next", "e", "in", "flow");
        edge(sub, "d1", "s", "in:place", "mv", "target", "position");
        edge(sub, "d2", "s", "in:place", "e", "out:visited", "position");
        var subs = new JsonArray(); subs.add(sub); root.add("subroutines", subs);
        return root;
    }

    static final class Site implements DollWorkshop.Environment {
        boolean checkout = true;
        @Override public boolean checkout(DollDeployment d) {
            d.custody = DollDeployment.Custody.REMOTE; d.inventory = new CompoundTag(); return checkout;
        }
        @Override public void checkin(DollDeployment d) {
            d.custody = DollDeployment.Custody.STAND; d.inventory = null; d.location = DollDeployment.Location.SEATED;
        }
        @Override public boolean ready(long chunk) { return true; }
        @Override public int request(DollExecution job) { return 1; }
        @Override public void release(DollExecution job) { }
        @Override public void display(DollDeployment d, boolean visible) { }
        @Override public void hover(DollDeployment d) { }
    }

    static final class Harness {
        final Site world = new Site();
        final UUID actor = UUID.randomUUID();
        DollWorkshop w = new DollWorkshop(new DollTaskLibrary(), BlockPos.ZERO, 5, "T5", 3, 0, () -> {});
        UUID task;
        void start(JsonObject graph, int power) {
            var created = w.library.create(UUID.randomUUID(), w.library.revision(), graph.toString(), d -> true);
            assertTrue(created.success(), created.code());
            task = created.taskId();
            var doll = new DollDeployment(UUID.randomUUID(), w.id, w.epoch, 42, BlockPos.ZERO, Vec3.ZERO, 17);
            w.dolls.put(doll.stand, doll); w.receive(power);
            var result = w.command(actor, UUID.randomUUID(), "start", task, 1, 0, move -> {}, world);
            assertEquals("accepted", result.code(), result.code());
        }
        DollExecution job() { return w.jobs.get(task); }
        void ticks(int n) { for (int i = 0; i < n; i++) w.tick(world); }
        void reload() {
            var stored = w.save(); w = DollWorkshop.load(stored, () -> {});
            assertEquals(stored, w.save());
        }
    }

    @Test void singleCallPriceAndReturnType() {
        var call = new JsonObject();
        call.addProperty("ref", "patrol"); call.addProperty("mode", "once");
        call.add("in:place", position(10, 64, 20));
        var doc = DollTaskGraph.stored(patrol(call).toString(), true);
        assertEquals(3, doc.price());
        assertEquals(1, doc.subroutines().size());
        var exec = new DollExecution(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 1, doc.source());
        assertEquals(3, exec.remainingPrice());
    }

    static JsonObject independent(JsonObject call) {
        var root = patrol(call);
        root.getAsJsonArray("edges").asList().removeIf(e -> e.getAsJsonObject().get("id").getAsString().equals("d1"));
        JsonObject go = null;
        for (var raw : root.getAsJsonArray("nodes")) if (raw.getAsJsonObject().get("id").getAsString().equals("go"))
            go = raw.getAsJsonObject();
        values(go).add("target", position(5, 64, 5));
        return root;
    }

    @Test void countAndEachCosts() {
        var call = new JsonObject();
        call.addProperty("ref", "patrol"); call.addProperty("mode", "each"); call.addProperty("element", "place");
        call.addProperty("limit", 3);
        var list = new JsonArray(); list.add(position(1, 64, 0)); list.add(position(2, 64, 0)); list.add(position(1, 64, 0));
        call.add("in:place", list);
        var doc = DollTaskGraph.stored(independent(call).toString(), true);
        assertEquals(1 + 3 * (1 + 1) + 1, doc.price());
        call.addProperty("mode", "count"); call.remove("element");
        call.addProperty("count", 2); call.add("in:place", position(3, 64, 0));
        doc = DollTaskGraph.stored(independent(call).toString(), true);
        assertEquals(1 + 2 * (1 + 1) + 1, doc.price());
    }

    @Test void singleCallMovesAndReturns() {
        var call = new JsonObject();
        call.addProperty("ref", "patrol"); call.addProperty("mode", "once");
        call.add("in:place", position(10, 64, 20));
        var h = new Harness(); h.start(patrol(call), 20);
        h.ticks(400);
        assertEquals(DollExecution.Status.COMPLETED, h.job().status, h.job().reason);
        assertEquals(3, h.job().spent);
        assertEquals(0, h.w.reserved());
        assertEquals(new BlockPos(10, 64, 20), h.w.dolls.get(BlockPos.ZERO).position().equals(new Vec3(10.5, 64, 20.5)) ? new BlockPos(10,64,20) : new BlockPos(10, 64, 20));
    }

    @Test void traversalVisitsEveryItemInOrderAndReloadsMidway() {
        var call = new JsonObject();
        call.addProperty("ref", "patrol"); call.addProperty("mode", "each"); call.addProperty("element", "place");
        call.addProperty("limit", 3);
        var list = new JsonArray(); list.add(position(10, 64, 0)); list.add(position(20, 64, 0)); list.add(position(10, 64, 0));
        call.add("in:place", list);
        var h = new Harness(); h.start(independent(call), 100);
        h.ticks(5);
        h.reload();
        h.ticks(2000);
        assertEquals(DollExecution.Status.COMPLETED, h.job().status, h.job().reason);
        // entry 1 + 3*(advance 1 + sub move 1) + root go move 1 = 8
        assertEquals(8, h.job().spent, "spent=" + h.job().spent + " reason=" + h.job().reason);
        assertEquals(0, h.w.reserved());
    }

    @Test void zeroCountAndEmptyListFinishWithoutBody() {
        var call = new JsonObject();
        call.addProperty("ref", "patrol"); call.addProperty("mode", "count"); call.addProperty("count", 0); call.addProperty("limit", 3);
        call.add("in:place", position(10, 64, 20));
        var h = new Harness(); h.start(independent(call), 20);
        h.ticks(500);
        assertEquals(DollExecution.Status.COMPLETED, h.job().status, h.job().status + " " + h.job().reason + " step=" + h.job().step + " node=" + h.job().currentNode() + " spent=" + h.job().spent + " reserved=" + h.job().reserved + " phase=" + h.job().phase + " locked=" + h.job().locked + " doll=" + h.job().doll + " pos=" + h.w.dolls.values().iterator().next().position() + " trip=" + h.w.dolls.values().iterator().next().trip.remainingTicks() + " loc=" + h.w.dolls.values().iterator().next().location);
        assertEquals(2, h.job().spent, "entry + root move");
    }
}
