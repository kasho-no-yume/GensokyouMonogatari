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
    public static final int OPERATIONS_VERSION = 5;
    public static final int SENSOR_VERSION = 6;
    public static final int MAX_BYTES = 8128;
    public static final int MAX_NODES = 32;
    private static final List<String> OPERATION_KINDS = List.of("move", DollVariables.DECLARE, DollVariables.READ,
            DollVariables.SET, DollOperations.ARITHMETIC, DollOperations.CONCAT, DollOperations.POSITION,
            DollOperations.SPLIT_POSITION, DollOperations.ITEM, DollOperations.SPLIT_ITEM, DollOperations.LIST,
            DollOperations.APPEND, DollOperations.LENGTH, DollOperations.GET);
    public static final List<String> EDITABLE_KINDS = java.util.stream.Stream.concat(
            OPERATION_KINDS.stream(), DollSensors.KINDS.stream()).toList();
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
    private final DollOperations program;
    private final List<String> order;
    private final List<DollOperations.Step> steps;

    private DollTaskGraph(String source, String name, String mode, List<Node> nodes, List<Edge> edges,
                          List<DollWorldTarget> targets, DollVariables variables, DollOperations program,
                          List<String> order) {
        this.variables = variables;
        this.program = program;
        this.order = List.copyOf(order);
        this.source = source; this.name = name; this.mode = mode;
        this.nodes = List.copyOf(nodes); this.edges = List.copyOf(edges); this.targets = List.copyOf(targets);
        this.steps = program != null ? program.steps() : this.order.stream()
                .map(id -> new DollOperations.Step(id, false, null)).toList();
    }
    public String source() { return source; }
    public String name() { return name; }
    public String mode() { return mode; }
    public List<Node> nodes() { return nodes; }
    public List<Edge> edges() { return edges; }
    public DollVariables variables() { return variables; }
    public DollOperations program() { return program; }
    public List<DollWorldTarget> targets() { return targets; }
    public List<DollOperations.Step> steps() { return steps; }
    public boolean operations() { return program != null; }
    public int workCards() { return steps.size(); }
    public int price() { return steps.size() + (program == null ? 0 : program.queryPrice()); }
    public int moveCards() { return (int) steps.stream().filter(step -> !step.assignment()).count(); }

    public record Move(String nodeId, DollWorldTarget target) { }

    public Map<String, DollValue> initial(Map<String, DollValue> overrides) { return variables.initial(overrides); }

    public DollWorldTarget targetAt(int step, Map<String, DollValue> values) {
        var current = steps.get(step);
        if (program != null) return program.target(current, values);
        return variables.target(byId().get(current.node()), values).require(current.node());
    }

    public DollValue valueAt(int step, Map<String, DollValue> values) {
        var current = steps.get(step);
        if (program == null || !current.assignment()) throw new IllegalArgumentException("graph_port:" + current.node());
        return program.value(current, values);
    }

    public boolean assignment(String nodeId) {
        return steps.stream().anyMatch(step -> step.node().equals(nodeId) && step.assignment());
    }

    public int stepOf(String nodeId) {
        for (int i = 0; i < steps.size(); i++) if (steps.get(i).node().equals(nodeId)) return i + 1;
        return 0;
    }

    private Map<String, Node> byId() {
        var result = new HashMap<String, Node>();
        for (var node : nodes) result.put(node.id(), node);
        return result;
    }

    /** Compile an immutable movement plan from the published document, in flow order. */
    public static List<Move> compileMovement(String source, Predicate<ResourceLocation> dimensions) {
        return read(source, true, dimensions).movement();
    }

    List<Move> movement() { return movement(Map.of()); }

    public List<Move> movement(Map<String, DollValue> overrides) {
        if (program != null) return program.movement(overrides);
        var byId = byId();
        var result = new ArrayList<Move>();
        for (var step : steps) {
            var node = byId.get(step.node());
            result.add(new Move(node.id(), variables.target(node, overrides).require(node.id())));
        }
        return List.copyOf(result);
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
            boolean v3 = version.compareTo(java.math.BigDecimal.valueOf(VERSION)) == 0;
            boolean v4 = version.compareTo(java.math.BigDecimal.valueOf(VARIABLE_VERSION)) == 0;
            boolean v6 = version.compareTo(java.math.BigDecimal.valueOf(SENSOR_VERSION)) == 0;
            boolean operations = v6 || version.compareTo(java.math.BigDecimal.valueOf(OPERATIONS_VERSION)) == 0;
            boolean extended = v4 || operations;
            if (!extended && !v3) throw invalid("graph_version", "");
            if (extended) {
                DollSource.checkDocument(source);
                if (!Set.of("version", "name", "mode", "nodes", "edges", "serial").containsAll(root.keySet()))
                    throw invalid("graph_format", "");
            }
            if (extended && root.has("serial") && (!root.get("serial").isJsonPrimitive() || !root.getAsJsonPrimitive("serial").isNumber()
                    || root.get("serial").getAsBigDecimal().intValueExact() < 0)) throw invalid("graph_format", "");
            if (!root.has("name") || !root.get("name").isJsonPrimitive() || !root.getAsJsonPrimitive("name").isString()
                    || !root.has("mode") || !root.get("mode").isJsonPrimitive() || !root.getAsJsonPrimitive("mode").isString())
                throw invalid("graph_format", "");
            String name = root.get("name").getAsString(), mode = root.get("mode").getAsString();
            if (bytes(name) > 128 || publish && name.isBlank()) throw invalid("graph_name", "");
            if (!List.of("once", "shift").contains(mode)) throw invalid("graph_mode", "");
            JsonArray ns = root.getAsJsonArray("nodes"), es = root.getAsJsonArray("edges");
            if (ns.size() < 2 || ns.size() > MAX_NODES || es.size() > (operations ? 4 : extended ? 2 : 1) * MAX_NODES)
                throw invalid("graph_nodes", "");
            List<Node> nodes = new ArrayList<>(); List<Edge> edges = new ArrayList<>();
            List<DollWorldTarget> targets = new ArrayList<>(); Map<String, Node> byId = new HashMap<>();
            List<String> allowed = v6 ? EDITABLE_KINDS : operations ? OPERATION_KINDS : v4 ? List.of(DollVariables.DECLARE, DollVariables.READ) : List.of();
            for (var value : ns) {
                JsonObject n = value.getAsJsonObject();
                String id = identifier(n, "id"), kind = DollValue.string(n.get("kind"));
                if (extended && !Set.of("id", "kind", "x", "y", "values").equals(n.keySet())) throw invalid("graph_fields", id);
                if (!List.of("start", "end", "move").contains(kind) && !allowed.contains(kind))
                    throw invalid("kind_unavailable", id);
                if (!n.get("x").isJsonPrimitive() || !n.get("x").getAsJsonPrimitive().isNumber()
                        || !n.get("y").isJsonPrimitive() || !n.get("y").getAsJsonPrimitive().isNumber()) throw invalid("graph_position", id);
                double x = n.get("x").getAsDouble(), y = n.get("y").getAsDouble();
                if (!Double.isFinite(x) || !Double.isFinite(y) || Math.abs(x) > 1_000_000 || Math.abs(y) > 1_000_000)
                    throw invalid("graph_position", id);
                JsonObject fields = n.getAsJsonObject("values");
                if (fields == null || !kind.equals(DollVariables.DECLARE) && !kind.equals(DollVariables.READ)
                        && !operations && fields.keySet().stream().anyMatch(k -> !kind.equals("move") || !k.equals("target")))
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
                    boolean sourceOk = List.of("start", "move").contains(a.kind()) || operations && a.kind().equals(DollVariables.SET);
                    boolean targetOk = List.of("move", "end").contains(b.kind()) || operations && b.kind().equals(DollVariables.SET);
                    if (!sourceOk || !targetOk || !edge.output().equals("next") || !edge.input().equals("in"))
                        throw invalid("graph_port", edge.id());
                    if (!inputs.add(edge.to()) || next.putIfAbsent(edge.from(), edge.to()) != null)
                        throw invalid("graph_duplicate", edge.id());
                } else {
                    if (!operations) {
                        if (!a.kind().equals(DollVariables.READ) || !b.kind().equals("move")) throw invalid("graph_port", edge.id());
                        variables.connect(edge);
                    }
                    dataEdges++;
                }
                if (next.size() > MAX_NODES || dataEdges > (operations ? 4 : 1) * MAX_NODES) throw invalid("graph_nodes", edge.id());
                edges.add(edge);
            }
            String start = nodes.stream().filter(n -> n.kind().equals("start")).findFirst().orElseThrow().id();
            List<String> order = new ArrayList<>();
            {
                Set<String> path = new HashSet<>(); String id = next.get(start);
                while (id != null) {
                    if (!path.add(id)) throw invalid("graph_cycle", id);
                    var node = byId.get(id);
                    if (!node.kind().equals("end")) order.add(id);
                    id = next.get(id);
                }
            }
            DollOperations program = operations ? new DollOperations(nodes, edges, order, variables, publish, live, dimensions) : null;
            // Check all components, including disconnected cycles in an unfinished draft.
            for (Node node : nodes) {
                if (node.kind.equals("move") && !operations) {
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
                Set<String> reached = new HashSet<>(); String id = start;
                while (id != null) { reached.add(id); id = next.get(id); }
                boolean moves = nodes.stream().anyMatch(n -> n.kind().equals("move"));
                if (!moves) throw invalid("missing_action", "");
                for (var node : nodes) if ((node.kind.equals("move") || node.kind.equals("end")) && !reached.contains(node.id))
                    throw invalid("graph_unreachable", node.id);
                if (program != null) for (var node : nodes) if (node.kind.equals(DollVariables.SET) && !reached.contains(node.id))
                    throw invalid("graph_unreachable", node.id);
            }
            return new DollTaskGraph(source, name, mode, nodes, edges, targets, variables, program, order);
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
