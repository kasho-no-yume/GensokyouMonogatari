package com.bitsson.gensokyou.ritual.doll;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Subroutine signatures and call-card rules shared by validation, execution and the editor. */
public final class DollSubroutines {
    public static final String CALL = "call", START = "start", END = "end";
    public static final String ONCE = "once", COUNT = "count", EACH = "each", WHILE = "while";
    public static final List<String> MODES = List.of(ONCE, COUNT, EACH, WHILE);
    public static final int MAX_SUBROUTINES = 16;
    public static final int MAX_NESTING = 4;
    public static final int MAX_ITERATIONS = 64;
    public static final int MAX_FRAMES = MAX_NESTING + 1;
    public static final int MAX_TOTAL_NODES = 96;

    private DollSubroutines() { }

    public record Port(String id, String name, String type) {
        public JsonObject json() {
            var object = new JsonObject();
            object.addProperty("id", id); object.addProperty("name", name); object.addProperty("type", type);
            return object;
        }
    }

    public record Definition(String id, String name, List<Port> inputs, List<Port> outputs) {
        public Port input(String id) {
            for (var port : inputs) if (port.id().equals(id)) return port;
            return null;
        }
        public Port output(String id) {
            for (var port : outputs) if (port.id().equals(id)) return port;
            return null;
        }
        public JsonObject header() {
            var object = new JsonObject();
            object.addProperty("id", id); object.addProperty("name", name);
            var ins = new JsonArray(); inputs.forEach(port -> ins.add(port.json())); object.add("inputs", ins);
            var outs = new JsonArray(); outputs.forEach(port -> outs.add(port.json())); object.add("outputs", outs);
            return object;
        }
    }

    /** Effective data ports of one call card. {@code inputTypes} and {@code outputTypes} use stable port keys. */
    public record CallSpec(String defId, String mode, String element, int limit,
                           Map<String, String> inputTypes, Map<String, String> outputTypes,
                           Map<String, String> singleInputTypes, Map<String, String> startOutputs,
                           Map<String, String> endInputs) {
        public boolean multi() { return !mode.equals(ONCE); }
        public boolean whileMode() { return mode.equals(WHILE); }
        public String inputType(String key) { return inputTypes.getOrDefault(key, ""); }
        public String outputType(String key) { return outputTypes.getOrDefault(key, ""); }
    }

    public static String inputKey(String id) { return "in:" + id; }
    public static String outputKey(String id) { return "out:" + id; }

    public static Map<String, String> startOutputs(Definition definition) {
        var result = new LinkedHashMap<String, String>();
        for (var port : definition.inputs()) result.put(inputKey(port.id()), port.type());
        result.put("index", "number");
        return Map.copyOf(result);
    }

    public static Map<String, String> endInputs(Definition definition) {
        var result = new LinkedHashMap<String, String>();
        for (var port : definition.outputs()) result.put(outputKey(port.id()), port.type());
        return Map.copyOf(result);
    }

    /** Parse one subroutine signature header from the task document. */
    public static Definition readDefinition(String id, String name, JsonElement inputs, JsonElement outputs) {
        if (!id.matches("[A-Za-z0-9_-]{1,64}")) throw invalid("sub_id", id, "");
        String title = name == null ? "" : name.strip();
        if (title.isEmpty() || DollTaskGraph.bytes(title) > 128 || title.chars().anyMatch(Character::isISOControl))
            throw invalid("sub_name", id, "");
        return new Definition(id, title, ports(inputs, id, "in"), ports(outputs, id, "out"));
    }

    private static List<Port> ports(JsonElement raw, String subId, String direction) {
        if (!(raw instanceof JsonArray array) || array.size() > 32) throw invalid("sub_port", subId, direction);
        var result = new ArrayList<Port>();
        var ids = new java.util.HashSet<String>();
        var names = new java.util.HashSet<String>();
        for (var item : array) {
            if (!(item instanceof JsonObject entry) || !entry.keySet().equals(Set.of("id", "name", "type")))
                throw invalid("sub_port", subId, direction);
            if (!(entry.get("id") instanceof JsonPrimitive id) || !id.isString()
                    || !(entry.get("name") instanceof JsonPrimitive name) || !name.isString()
                    || !(entry.get("type") instanceof JsonPrimitive type) || !type.isString())
                throw invalid("sub_port", subId, direction);
            String portId = id.getAsString(), portName = name.getAsString().strip(), portType = type.getAsString();
            if (!portId.matches("[A-Za-z0-9_-]{1,24}") || !ids.add(portId))
                throw invalid("sub_port", subId, portId);
            if (portName.isEmpty() || DollTaskGraph.bytes(portName) > 128
                    || portName.chars().anyMatch(Character::isISOControl) || !names.add(portName))
                throw invalid("sub_port_name", subId, portId);
            try { DollValue.element(portType); }
            catch (IllegalArgumentException error) { throw invalid("sub_port_type", subId, portId); }
            result.add(new Port(portId, portName, portType));
        }
        return List.copyOf(result);
    }

    /** Validate a call card's fields and derive its effective typed ports. */
    public static CallSpec spec(DollTaskGraph.Node node, Map<String, Definition> definitions) {
        var values = node.values();
        String ref = string(values, "ref");
        var definition = definitions.get(ref);
        if (definition == null) throw invalid("call_ref", node.id(), ref);
        String mode = string(values, "mode");
        if (!MODES.contains(mode)) throw invalid("call_mode", node.id(), mode);
        int limit = 1;
        if (!mode.equals(ONCE)) {
            limit = integer(values.get("limit"));
            if (limit < 1 || limit > MAX_ITERATIONS) throw invalid("call_limit", node.id(), "");
        }
        String element = mode.equals(EACH) ? string(values, "element") : "";
        if (mode.equals(EACH)) {
            var port = definition.input(element);
            if (port == null) throw invalid("call_element", node.id(), element);
            if (!DollValue.SCALARS.contains(port.type())) throw invalid("call_element", node.id(), element);
        }
        var allowed = new java.util.HashSet<String>(Set.of("ref", "mode"));
        if (!mode.equals(ONCE)) allowed.add("limit");
        if (mode.equals(EACH)) allowed.add("element");
        if (mode.equals(COUNT)) allowed.add("count");
        if (mode.equals(WHILE)) allowed.add("condition");
        for (var port : definition.inputs()) allowed.add(inputKey(port.id()));
        for (var key : values.keySet()) if (!allowed.contains(key)) throw invalid("graph_fields", node.id(), key);
        var singleInputs = new LinkedHashMap<String, String>();
        for (var port : definition.inputs()) singleInputs.put(inputKey(port.id()), port.type());
        var inputs = new LinkedHashMap<String, String>();
        for (var port : definition.inputs()) {
            String type = mode.equals(EACH) && port.id().equals(element) ? "list<" + port.type() + ">" : port.type();
            inputs.put(inputKey(port.id()), type);
        }
        if (mode.equals(COUNT)) inputs.put("count", "number");
        if (mode.equals(WHILE)) inputs.put("condition", "boolean");
        var outputs = new LinkedHashMap<String, String>();
        for (var port : definition.outputs()) {
            if (!mode.equals(ONCE) && !DollValue.SCALARS.contains(port.type()))
                throw invalid("call_mode_list", node.id(), port.id());
            String type = mode.equals(ONCE) ? port.type() : "list<" + port.type() + ">";
            outputs.put(outputKey(port.id()), type);
        }
        return new CallSpec(ref, mode, element, limit, Map.copyOf(inputs), Map.copyOf(outputs),
                Map.copyOf(singleInputs), startOutputs(definition), endInputs(definition));
    }

    public static int integer(JsonElement raw) {
        if (!(raw instanceof JsonPrimitive p) || !p.isNumber()) throw new IllegalArgumentException("value_number");
        try { return p.getAsBigDecimal().intValueExact(); }
        catch (ArithmeticException error) { throw new IllegalArgumentException("value_number"); }
    }

    public static String string(JsonObject values, String key) {
        var raw = values.get(key);
        return raw instanceof JsonPrimitive p && p.isString() ? p.getAsString() : "";
    }

    private static IllegalArgumentException invalid(String code, String location, String detail) {
        return new IllegalArgumentException(code + ":" + location + (detail == null || detail.isEmpty() ? "" : ":" + detail));
    }
}
