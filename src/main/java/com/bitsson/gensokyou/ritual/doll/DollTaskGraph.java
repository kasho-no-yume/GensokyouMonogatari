package com.bitsson.gensokyou.ritual.doll;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Server-loadable immutable graph document; no editor, world reads or execution dependencies. */
public final class DollTaskGraph {
    public static final int VERSION = 3;
    public static final int VARIABLE_VERSION = 4;
    public static final int MAX_BYTES = 8128;
    public static final int MAX_NODES = 32;
    public static final List<String> EDITABLE_KINDS = List.of("move", DollVariables.DECLARE, DollVariables.READ);
    public static final boolean EXECUTION_AVAILABLE = true;

    public record Node(String id, String kind, double x, double y, JsonObject values) {
        public Node { values = values.deepCopy(); }
        @Override public JsonObject values() { return values.deepCopy(); }
    }
    public record Edge(String id, String from, String output, String to, String input, String type) { }

    private final String source, name, mode;
    private final List<Node> nodes;
    private final List<Edge> edges;
    private final List<DollWorldTarget> targets;
    private final DollVariables variables;

    private DollTaskGraph(String source, String name, String mode, List<Node> nodes,
                          List<Edge> edges, List<DollWorldTarget> targets, DollVariables variables) {
        this.variables = variables;
        this.source = source; this.name = name; this.mode = mode;
        this.nodes = List.copyOf(nodes); this.edges = List.copyOf(edges); this.targets = List.copyOf(targets);
    }
    public String source() { return source; }
    public String name() { return name; }
    public String mode() { return mode; }
    public List<Node> nodes() { return nodes; }
    public List<Edge> edges() { return edges; }
    public DollVariables variables() { return variables; }
    public List<DollWorldTarget> targets() { return targets; }
    public int workCards() { return (int) nodes.stream().filter(n -> n.kind().equals("move")).count(); }

    public record Move(String nodeId, DollWorldTarget target) { }

    /** Compile an immutable movement plan from the published document, in flow order. */
    public static List<Move> compileMovement(String source, Predicate<ResourceLocation> dimensions) {
        return read(source, true, dimensions).movement();
    }

    List<Move> movement() { return movement(Map.of()); }

    public List<Move> movement(Map<String, DollValue> overrides) {
        Map<String, Node> byId = new HashMap<>();
        Map<String, String> next = new HashMap<>();
        for (Node node : nodes) byId.put(node.id(), node);
        for (Edge edge : edges) if (edge.type().equals("flow")) next.put(edge.from(), edge.to());

        String start = nodes.stream().filter(node -> node.kind().equals("start")).findFirst().orElseThrow().id();
        List<Move> plan = new ArrayList<>();
        for (String id = next.get(start); id != null; id = next.get(id)) {
            Node node = byId.get(id);
            if (node.kind().equals("move")) {
                plan.add(new Move(id, variables.target(node, overrides).require(id)));
            }
        }
        return List.copyOf(plan);
    }

    /** Drafts may be unfinished; publishing additionally requires one complete linear flow. */
    public static DollTaskGraph read(String source, boolean publish, Predicate<ResourceLocation> dimensions) {
        return read(source, publish, dimensions, true);
    }

    public static DollTaskGraph stored(String source, boolean publish) {
        return read(source, publish, dim -> true, false);
    }

    private static DollTaskGraph read(String source, boolean publish, Predicate<ResourceLocation> dimensions, boolean live) {
        if (source == null || bytes(source) > MAX_BYTES) throw invalid("graph_size", "");
        try {
            JsonObject root = DollSource.parse(source);
            if (!root.has("version") || !root.get("version").isJsonPrimitive()
                    || !root.get("version").getAsJsonPrimitive().isNumber()) throw invalid("graph_version", "");
            var version = root.get("version").getAsBigDecimal();
            boolean extended = version.compareTo(java.math.BigDecimal.valueOf(VARIABLE_VERSION)) == 0;
            if (!extended && version.compareTo(java.math.BigDecimal.valueOf(VERSION)) != 0) throw invalid("graph_version", "");
            if (extended) {
                DollSource.checkDocument(source);
                if (!Set.of("version", "name", "mode", "nodes", "edges", "serial").containsAll(root.keySet()))
                    throw invalid("graph_format", "");
            }
            if (extended && root.has("serial") && (!root.get("serial").isJsonPrimitive() || !root.getAsJsonPrimitive("serial").isNumber()
                    || root.get("serial").getAsBigDecimal().intValueExact() < 0)) throw invalid("graph_format", "");
            if (!root.has("name") || !root.get("name").isJsonPrimitive() || !root.get("name").getAsJsonPrimitive().isString()
                    || !root.has("mode") || !root.get("mode").isJsonPrimitive() || !root.get("mode").getAsJsonPrimitive().isString())
                throw invalid("graph_format", "");
            String name = root.get("name").getAsString(), mode = root.get("mode").getAsString();
            if (bytes(name) > 128 || publish && name.isBlank()) throw invalid("graph_name", "");
            if (!List.of("once", "shift").contains(mode)) throw invalid("graph_mode", "");
            JsonArray ns = root.getAsJsonArray("nodes"), es = root.getAsJsonArray("edges");
            if (ns.size() < 2 || ns.size() > MAX_NODES || es.size() > (extended ? 2 : 1) * MAX_NODES) throw invalid("graph_nodes", "");
            List<Node> nodes = new ArrayList<>(); List<Edge> edges = new ArrayList<>();
            List<DollWorldTarget> targets = new ArrayList<>(); Map<String, Node> byId = new HashMap<>();
            for (var value : ns) {
                JsonObject n = value.getAsJsonObject();
                String id = identifier(n, "id"), kind = DollValue.string(n.get("kind"));
                if (extended && !Set.of("id", "kind", "x", "y", "values").equals(n.keySet())) throw invalid("graph_fields", id);
                if (!List.of("start", "end", "move").contains(kind) && !(extended && EDITABLE_KINDS.contains(kind)))
                    throw invalid("kind_unavailable", id);
                if (!n.get("x").isJsonPrimitive() || !n.get("x").getAsJsonPrimitive().isNumber()
                        || !n.get("y").isJsonPrimitive() || !n.get("y").getAsJsonPrimitive().isNumber()) throw invalid("graph_position", id);
                double x = n.get("x").getAsDouble(), y = n.get("y").getAsDouble();
                if (!Double.isFinite(x) || !Double.isFinite(y) || Math.abs(x) > 1_000_000 || Math.abs(y) > 1_000_000)
                    throw invalid("graph_position", id);
                JsonObject fields = n.getAsJsonObject("values");
                if (fields == null || !kind.equals(DollVariables.DECLARE) && !kind.equals(DollVariables.READ)
                        && fields.keySet().stream().anyMatch(k -> !kind.equals("move") || !k.equals("target")))
                    throw invalid("graph_fields", id);
                if (kind.equals("move")) {
                    var target = fields.get("target");
                    if (target != null && target.isJsonObject()) {
                        if (extended && !Set.of("dimension", "x", "y", "z", "face").containsAll(target.getAsJsonObject().keySet()))
                            throw invalid("target_format", id);
                        DollWorldTarget address;
                        try { address = DollWorldTarget.read(target.getAsJsonObject()); }
                        catch (RuntimeException error) { throw invalid("target_format", id); }
                        if (!dimensions.test(address.dimension())) throw invalid("target_dimension", id);
                    } else if (target != null && (!target.isJsonPrimitive() || !target.getAsString().isEmpty())) {
                        throw invalid("target_format", id);
                    }
                }
                Node node = new Node(id, kind, x, y, fields);
                if (byId.putIfAbsent(id, node) != null) throw invalid("graph_duplicate", id);
                nodes.add(node);
            }
            if (nodes.stream().filter(n -> n.kind().equals("start")).count() != 1
                    || nodes.stream().filter(n -> n.kind().equals("end")).count() != 1) throw invalid("graph_endpoints", "");
            var variables = new DollVariables(nodes, publish, live, dimensions);
            Map<String, String> next = new HashMap<>(); Set<String> inputs = new HashSet<>(), edgeIds = new HashSet<>();
            int dataEdges = 0;
            for (var value : es) {
                JsonObject e = value.getAsJsonObject(); JsonArray from = e.getAsJsonArray("from"), to = e.getAsJsonArray("to");
                String edgeId = identifier(e, "id");
                if (extended && !Set.of("id", "from", "to", "type").equals(e.keySet())) throw invalid("graph_port", edgeId);
                if (from.size() != 2 || to.size() != 2) throw invalid("graph_port", edgeId);
                Edge edge = new Edge(edgeId, DollValue.string(from.get(0)), DollValue.string(from.get(1)),
                        DollValue.string(to.get(0)), DollValue.string(to.get(1)), DollValue.string(e.get("type")));
                Node a = byId.get(edge.from()), b = byId.get(edge.to());
                if (!edgeIds.add(edge.id())) throw invalid("graph_duplicate", edge.id());
                if (a == null || b == null || a == b) throw invalid("graph_port", edge.id());
                if (edge.type().equals("flow")) {
                    if (!List.of("start", "move").contains(a.kind()) || !List.of("move", "end").contains(b.kind())
                            || !edge.output().equals("next") || !edge.input().equals("in")) throw invalid("graph_port", edge.id());
                    if (!inputs.add(edge.to()) || next.putIfAbsent(edge.from(), edge.to()) != null)
                        throw invalid("graph_duplicate", edge.id());
                } else {
                    if (!a.kind().equals(DollVariables.READ) || !b.kind().equals("move")) throw invalid("graph_port", edge.id());
                    variables.connect(edge);
                    dataEdges++;
                }
                if (next.size() > MAX_NODES || dataEdges > MAX_NODES) throw invalid("graph_nodes", edge.id());
                edges.add(edge);
            }
            // Check all components, including disconnected cycles in an unfinished draft.
            for (Node node : nodes) {
                if (node.kind.equals("move")) {
                    var target = variables.target(node, Map.of());
                    if (publish || target.address() != null) targets.add(target.require(node.id));
                }
                Set<String> path = new HashSet<>(); String id = node.id();
                while (id != null) {
                    if (!path.add(id)) throw invalid("graph_cycle", id);
                    id = next.get(id);
                }
            }
            if (publish) {
                Set<String> reached = new HashSet<>(); String id = nodes.stream().filter(n -> n.kind().equals("start")).findFirst().orElseThrow().id();
                while (id != null) { reached.add(id); id = next.get(id); }
                if (targets.isEmpty()) throw invalid("missing_action", "");
                for (var node : nodes) if ((node.kind.equals("move") || node.kind.equals("end")) && !reached.contains(node.id))
                    throw invalid("graph_unreachable", node.id);
            }
            return new DollTaskGraph(source, name, mode, nodes, edges, targets, variables);
        } catch (IllegalArgumentException error) { throw error; }
        catch (RuntimeException error) { throw invalid("graph_format", ""); }
    }

    public static String blank() {
        return "{\"version\":3,\"name\":\"\",\"mode\":\"once\",\"nodes\":[{\"id\":\"start\",\"kind\":\"start\",\"x\":275,\"y\":35,\"values\":{}},{\"id\":\"end\",\"kind\":\"end\",\"x\":260,\"y\":370,\"values\":{}}],\"edges\":[]}";
    }

    public static int bytes(String text) { return text.getBytes(StandardCharsets.UTF_8).length; }
    private static String identifier(JsonObject object, String key) {
        String id = DollValue.string(object.get(key));
        if (!id.matches("[A-Za-z0-9_-]{1,64}")) throw invalid("graph_id", "");
        return id;
    }
    private static IllegalArgumentException invalid(String code, String location) {
        return new IllegalArgumentException(code + (location.isEmpty() ? "" : ":" + location));
    }
}
