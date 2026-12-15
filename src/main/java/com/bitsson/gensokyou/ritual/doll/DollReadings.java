package com.bitsson.gensokyou.ritual.doll;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/** Bound to one execution and round, indexed by actual work occurrence along the selected path. */
final class DollReadings {
    static final class Waiting extends RuntimeException {
        final String node;
        Waiting(String node) { super(null, null, false, false); this.node = node; }
    }

    private record Key(int step, String sensor) { }
    record Reading(long round, int step, String consumer, String sensor, String kind, int radius,
                   int cost, boolean truncated, DollValue value) {
        JsonObject json() {
            var o = new JsonObject();
            o.addProperty("round", round); o.addProperty("step", step); o.addProperty("consumer", consumer);
            o.addProperty("sensor", sensor); o.addProperty("kind", kind); o.addProperty("radius", radius);
            o.addProperty("cost", cost); o.addProperty("truncated", truncated); o.add("value", value.json());
            return o;
        }
    }

    private final Map<Key, Reading> entries = new LinkedHashMap<>();

    void clear() { entries.clear(); }
    int size() { return entries.size(); }
    Reading get(int step, String id) { return entries.get(new Key(step, id)); }

    DollValue read(DollExecution job, DollWorkshop workshop, DollDeployment doll, DollWorkshop.Environment world,
                   DollTaskGraph.Node node, Function<String, DollValue> input) {
        var key = new Key(job.step + 1, node.id());
        var prior = entries.get(key);
        if (prior != null) return prior.value;
        // Resolve dependencies first. A nested request can yield after some of its inputs have been paid.
        var kind = node.kind();
        boolean search = kind.equals(DollSensors.CHESTS);
        var center = search ? (DollValue.Position) input.apply("center") : null;
        var radiusInput = search ? input.apply("radius") : null;
        var limitInput = search ? input.apply("limit") : null;
        var item = kind.equals(DollSensors.COUNT) ? (DollValue.ItemType) input.apply("type") : null;
        try {
            if (!workshop.id.equals(doll.workshop) || doll.epoch != workshop.epoch || !doll.id.equals(job.doll)
                    || !job.id.equals(doll.assignment) || workshop.dolls.get(doll.stand) != doll)
                throw new IllegalArgumentException("sensor_custody");
            if (doll.custody == DollDeployment.Custody.CHECKOUT || doll.custody == DollDeployment.Custody.CHECKIN)
                throw new Waiting(node.id());
            if (doll.custody != DollDeployment.Custody.REMOTE || doll.inventory == null)
                throw new IllegalArgumentException("sensor_custody");
            var dimension = world.dimension();
            var pos = BlockPos.containing(doll.position());
            int radius = 0, limit = 0, chunks = 0;
            if (search) {
                radius = DollSensors.positive(radiusInput, "radius");
                limit = DollSensors.positive(limitInput, "limit");
                if (center != null) {
                    if (!center.dimension().equals(dimension)) throw new IllegalArgumentException("target_cross_dimension");
                    pos = center.target().pos();
                }
                world.validate(new DollWorldTarget(dimension, pos, null), node.id());
                chunks = DollChestSearch.chunks(pos, radius);
            }
            if (!world.budget().acquire(job.id, radius, chunks)) throw new Waiting(node.id());
            DollValue value;
            boolean truncated = false;
            switch (kind) {
                case DollSensors.SELF -> value = DollSensors.position(dimension, pos);
                case DollSensors.WORKSHOP -> value = DollSensors.position(dimension, workshop.anchor);
                case DollSensors.BAG -> value = world.backpack(doll);
                case DollSensors.COUNT -> {
                    int total = 0;
                    for (var slot : world.backpack(doll).items()) {
                        var stack = (DollValue.Demand) slot;
                        if (stack.item().equals(item)) total += stack.count();
                    }
                    value = DollSensors.number(total);
                }
                case DollSensors.CHESTS -> {
                    var result = DollChestSearch.scan(world.area(job), dimension, pos, radius, limit);
                    value = result.positions();
                    truncated = result.truncated();
                }
                default -> throw new IllegalArgumentException("kind_unavailable");
            }
            int price = DollSensors.price(radius);
            int bound = job.document.program().queries(job.steps.get(job.step)).get(node.id());
            if (job.reserved < bound || price > bound) throw new IllegalStateException("Missing query reservation");
            entries.put(key, new Reading(job.rounds + 1, key.step, job.currentNode(), node.id(), kind, radius, price, truncated, value));
            job.reserved -= bound;
            job.spent += price;
            workshop.returnPower(bound - price);
            return value;
        } catch (IllegalArgumentException failure) {
            throw new IllegalArgumentException(failure.getMessage().split(":", 2)[0] + ":" + node.id());
        }
    }

    /** A positive cost is the paid marker. Keeping each entry separate avoids NBT's string length limit. */
    void save(CompoundTag n) {
        if (entries.isEmpty()) return;
        var list = new ListTag();
        entries.values().forEach(r -> list.add(StringTag.valueOf(r.json().toString())));
        n.put("Readings", list);
    }

    void load(CompoundTag n, DollExecution job) {
        if (!n.contains("Readings")) return;
        var list = n.getList("Readings", Tag.TAG_STRING);
        var program = job.document.program();
        if (program == null || list.isEmpty() || list.size() > program.queryCount()) throw invalid();
        for (int i = 0; i < list.size(); i++) {
            var raw = DollSource.snapshot(list.getString(i), 12 * 1024);
            int step = raw.get("step").getAsInt();
            if (step < 1 || step > job.step + 1) throw invalid();
            var consumer = job.steps.get(step - 1);
            var sensor = raw.get("sensor").getAsString();
            var kind = raw.get("kind").getAsString();
            int radius = raw.get("radius").getAsInt(), cost = raw.get("cost").getAsInt();
            long round = raw.get("round").getAsLong();
            boolean truncated = raw.get("truncated").getAsBoolean();
            int bound = program.queries(consumer).getOrDefault(sensor, 0);
            if (!consumer.node().equals(raw.get("consumer").getAsString())
                    || job.document.nodes().stream().noneMatch(node -> node.id().equals(sensor) && node.kind().equals(kind))
                    || round != job.rounds + (job.status == DollExecution.Status.COMPLETED ? 0 : 1)
                    || (kind.equals(DollSensors.CHESTS) ? radius < 1 || radius > DollSensors.MAX_RADIUS : radius != 0 || truncated)
                    || cost != DollSensors.price(radius) || cost > bound) throw invalid();
            var value = DollValue.read(DollSensors.output(kind), raw.get("value"), false, dim -> true);
            if (value instanceof DollValue.Sequence seq && seq.items().size() > (radius > 0 ? DollSensors.MAX_LIMIT : 9)) throw invalid();
            var reading = new Reading(round, step, consumer.node(), sensor, kind, radius, cost, truncated, value);
            if (entries.put(new Key(step, sensor), reading) != null) throw invalid();
        }
    }

    private static IllegalArgumentException invalid() { return new IllegalArgumentException("Invalid sensor reading"); }

    JsonArray omittedSensors(int included) {
        var ids = new JsonArray();
        entries.keySet().stream().limit(entries.size() - included).map(Key::sensor).distinct().forEach(ids::add);
        return ids;
    }

    /** A record request gets the most recent whole readings that fit, in consumption order. */
    JsonArray detail(int bytes) {
        var result = new JsonArray();
        for (var reading : new java.util.ArrayList<>(entries.values()).reversed()) {
            var data = reading.json();
            bytes -= DollTaskGraph.bytes(data.toString()) + 1;
            if (bytes < 0) break;
            result.asList().addFirst(data);
        }
        return result;
    }
}
