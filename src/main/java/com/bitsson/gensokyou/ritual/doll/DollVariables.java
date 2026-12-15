package com.bitsson.gensokyou.ritual.doll;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Names are display data. Only IDs from this document participate in binding. */
public final class DollVariables {
    public static final String DECLARE = "declare_variable", READ = "read_variable", SET = "set_variable";
    public static final String PORT = READ + ".value>move.target:position";
    public record Declaration(String id, String name, String type, boolean parameter, @Nullable DollValue initial,
                              boolean local) {
        public Declaration(String id, String name, String type, boolean parameter, @Nullable DollValue initial) {
            this(id, name, type, parameter, initial, false);
        }
        public JsonObject fields() {
            var fields = new JsonObject();
            fields.addProperty("name", name); fields.addProperty("type", type); fields.addProperty("parameter", parameter);
            if (local) fields.addProperty("scope", "local");
            if (initial != null) fields.add("initial", initial.json());
            return fields;
        }

        public static Declaration read(String id, JsonObject fields, boolean live, Predicate<ResourceLocation> dimensions) {
            return read(id, fields, live, dimensions, false);
        }

        public static Declaration read(String id, JsonObject fields, boolean live, Predicate<ResourceLocation> dimensions,
                                       boolean localContext) {
            try {
                if (!Set.of("name", "type", "initial", "parameter", "scope").containsAll(fields.keySet())
                        || !(fields.get("parameter") instanceof JsonPrimitive p) || !p.isBoolean())
                    throw new IllegalArgumentException("graph_fields");
                boolean local = localContext;
                if (fields.has("scope")) {
                    String scope = DollValue.string(fields.get("scope"));
                    if (!Set.of("local", "task").contains(scope)) throw new IllegalArgumentException("graph_fields");
                    local = scope.equals("local");
                }
                if (localContext && !local) throw new IllegalArgumentException("graph_fields");
                if (!localContext && local) throw new IllegalArgumentException("graph_fields");
                String name = DollValue.string(fields.get("name")).strip(), type = DollValue.string(fields.get("type"));
                if (DollTaskGraph.bytes(name) > 128 || name.chars().anyMatch(Character::isISOControl))
                    throw new IllegalArgumentException("variable_name");
                DollValue.element(type);
                if (local && p.getAsBoolean()) throw new IllegalArgumentException("local_parameter");
                return new Declaration(id, name, type, p.getAsBoolean(), fields.has("initial")
                        ? DollValue.read(type, fields.get("initial"), live, dimensions) : null, local);
            } catch (IllegalArgumentException error) { throw located(error, id); }
        }
    }

    public record Target(@Nullable Declaration source, @Nullable DollValue.Position position,
                         @Nullable DollWorldTarget address, String error) {
        public DollWorldTarget require(String node) {
            if (address == null) throw new IllegalArgumentException(error + ":" + node);
            return address;
        }
    }

    private final Map<String, Declaration> declarations = new LinkedHashMap<>();
    private final Map<String, Declaration> tasks = new LinkedHashMap<>();
    private final Map<String, Declaration> locals = new LinkedHashMap<>();
    private final Map<String, Declaration> readers = new HashMap<>();
    private final Map<String, Declaration> inputs = new HashMap<>();

    DollVariables(List<DollTaskGraph.Node> nodes, boolean publish, boolean live, Predicate<ResourceLocation> dimensions) {
        this(nodes, Map.of(), false, publish, live, dimensions);
    }

    DollVariables(List<DollTaskGraph.Node> nodes, Map<String, Declaration> inherited, boolean localContext,
                  boolean publish, boolean live, Predicate<ResourceLocation> dimensions) {
        tasks.putAll(inherited);
        var names = new HashSet<String>();
        for (var node : nodes) if (node.kind().equals(DECLARE)) {
            var d = Declaration.read(node.id(), node.values(), live, dimensions, localContext);
            if (inherited.containsKey(d.id)) throw new IllegalArgumentException("variable_duplicate:" + d.id);
            if (publish) {
                if (d.name.isBlank()) throw new IllegalArgumentException("variable_name:" + d.id);
                if (!names.add(d.name)) throw new IllegalArgumentException("variable_duplicate:" + d.id);
                if (d.initial == null) throw new IllegalArgumentException("variable_empty:" + d.id);
            }
            declarations.put(d.id, d);
            if (d.local) locals.put(d.id, d); else tasks.put(d.id, d);
        }
        for (var d : inherited.values()) declarations.putIfAbsent(d.id(), d);
        for (var node : nodes) if (node.kind().equals(READ)) {
            var fields = node.values();
            if (!fields.keySet().equals(Set.of("ref")) || !(fields.get("ref") instanceof JsonPrimitive p) || !p.isString())
                throw new IllegalArgumentException("graph_fields:" + node.id());
            var ref = p.getAsString();
            if (ref.isEmpty() && !publish) continue;
            var d = declarations.get(ref);
            if (d == null) throw new IllegalArgumentException("variable_ref:" + node.id());
            readers.put(node.id(), d);
        }
    }

    Map<String, Declaration> taskMap() { return Map.copyOf(tasks); }
    List<Declaration> localDeclarations() { return List.copyOf(locals.values()); }
    public boolean local(String id) { var d = declarations.get(id); return d != null && d.local; }
    Map<String, DollValue> localInitial() {
        var result = new LinkedHashMap<String, DollValue>();
        for (var d : locals.values()) if (d.initial != null) result.put(d.id(), d.initial());
        return result;
    }

    void connect(DollTaskGraph.Edge edge) {
        var d = readers.get(edge.from());
        if (d == null || !edge.output().equals("value") || !edge.input().equals("target")
                || !d.type.equals("position") || !d.type.equals(edge.type()))
            throw new IllegalArgumentException("graph_port:" + edge.id());
        if (inputs.putIfAbsent(edge.to(), d) != null) throw new IllegalArgumentException("graph_duplicate:" + edge.id());
    }

    public List<Declaration> parameters() { return declarations.values().stream().filter(Declaration::parameter).toList(); }
    public List<Declaration> declarations() { return List.copyOf(declarations.values()); }
    @Nullable public Declaration declaration(String id) { return declarations.get(id); }

    public Map<String, DollValue> initial(Map<String, DollValue> overrides) {
        var result = new LinkedHashMap<String, DollValue>();
        for (var d : declarations.values()) {
            var value = overrides.containsKey(d.id) ? overrides.get(d.id) : d.initial;
            if (value != null) result.put(d.id, value);
        }
        return result;
    }

    public static String encodeValues(Map<String, DollValue> values) {
        var entries = new JsonArray();
        values.forEach((id, value) -> {
            var entry = new JsonObject(); entry.addProperty("id", id); entry.add("value", value.json()); entries.add(entry);
        });
        var root = new JsonObject(); root.add("values", entries); return root.toString();
    }

    /** Round snapshots are read back against the bound document, never against a newer definition. */
    public Map<String, DollValue> readValues(String source, boolean live) {
        JsonObject root;
        try { root = DollSource.snapshot(source, DollOperations.MAX_STATE_BYTES); }
        catch (RuntimeException invalid) { throw new IllegalArgumentException("value_format"); }
        if (!root.keySet().equals(Set.of("values")) || !(root.get("values") instanceof JsonArray entries)
                || entries.size() > declarations.size()) throw new IllegalArgumentException("value_format");
        var result = new LinkedHashMap<String, DollValue>();
        for (var raw : entries) {
            if (!(raw instanceof JsonObject entry) || !entry.keySet().equals(Set.of("id", "value")))
                throw new IllegalArgumentException("value_format");
            var d = declarations.get(DollValue.string(entry.get("id")));
            if (d == null || result.containsKey(d.id)) throw new IllegalArgumentException("value_format");
            try { result.put(d.id, DollValue.read(d.type, entry.get("value"), live, dim -> true)); }
            catch (IllegalArgumentException error) { throw located(error, d.id); }
        }
        return Map.copyOf(result);
    }

    public static String encode(Map<String, DollValue> changes) {
        var entries = new JsonArray();
        changes.forEach((id, value) -> {
            var entry = new JsonObject(); entry.addProperty("id", id); entry.add("value", value.json()); entries.add(entry);
        });
        var root = new JsonObject(); root.add("inputs", entries); return root.toString();
    }

    public Map<String, DollValue> overrides(String source, boolean live) {
        if (DollTaskGraph.bytes(source) > DollTaskGraph.MAX_BYTES) throw new IllegalArgumentException("input_size");
        JsonObject root;
        try { DollSource.checkDocument(source); root = DollSource.parse(source); }
        catch (RuntimeException invalid) { throw new IllegalArgumentException("input_format"); }
        if (!root.keySet().equals(Set.of("inputs")) || !(root.get("inputs") instanceof JsonArray entries)
                || entries.size() > DollTaskGraph.MAX_NODES) throw new IllegalArgumentException("input_format");
        var result = new HashMap<String, DollValue>();
        for (var raw : entries) {
            if (!(raw instanceof JsonObject entry) || !entry.keySet().equals(Set.of("id", "value")))
                throw new IllegalArgumentException("input_format");
            var d = declarations.get(DollValue.string(entry.get("id")));
            if (d == null || !d.parameter || result.containsKey(d.id)) throw new IllegalArgumentException("input_format");
            try { result.put(d.id, DollValue.read(d.type, entry.get("value"), live, dim -> true)); }
            catch (IllegalArgumentException error) { throw located(error, d.id); }
        }
        return Map.copyOf(result);
    }

    public Target target(DollTaskGraph.Node node, Map<String, DollValue> changes) {
        return resolve(node.values().get("target"), inputs.containsKey(node.id()), inputs.get(node.id()), changes);
    }

    public static Target resolve(JsonElement manual, boolean connected, @Nullable Declaration source, Map<String, DollValue> changes) {
        if (!connected) {
            var target = manual instanceof JsonObject o ? DollWorldTarget.read(o) : null;
            return new Target(null, null, target, target == null ? "target_format" : "");
        }
        if (source == null || !(changes.getOrDefault(source.id, source.initial) instanceof DollValue.Position position))
            return new Target(source, null, null, "variable_empty");
        try { return new Target(source, position, position.target(), ""); }
        catch (IllegalArgumentException error) { return new Target(source, position, null, error.getMessage()); }
    }

    private static IllegalArgumentException located(IllegalArgumentException error, String id) {
        String[] parts = error.getMessage().split(":", 2);
        return new IllegalArgumentException(parts[0] + ":" + id + (parts.length == 2 ? ":" + parts[1] : ""));
    }
}
