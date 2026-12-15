package com.bitsson.gensokyou.ritual.doll;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
    public static final int CONDITIONAL_VERSION = 7;
    public static final int SUBROUTINE_VERSION = 8;
    public static final int MAX_BYTES = 8128;
    public static final int MAX_DOCUMENT_BYTES = 32768;
    public static final int MAX_NODES = 32;
    public static final int MAX_TOTAL_EDGES = 256;
    private static final List<String> OPERATION_KINDS = List.of("move", DollVariables.DECLARE, DollVariables.READ,
            DollVariables.SET, DollOperations.ARITHMETIC, DollOperations.CONCAT, DollOperations.POSITION,
            DollOperations.SPLIT_POSITION, DollOperations.ITEM, DollOperations.SPLIT_ITEM, DollOperations.LIST,
            DollOperations.APPEND, DollOperations.LENGTH, DollOperations.GET);
    private static final List<String> SENSOR_KINDS = java.util.stream.Stream.concat(
            OPERATION_KINDS.stream(), DollSensors.KINDS.stream()).toList();
    public static final List<String> EDITABLE_KINDS = java.util.stream.Stream.concat(
            SENSOR_KINDS.stream(), java.util.stream.Stream.concat(DollOperations.LOGIC.stream(),
                    java.util.stream.Stream.of(DollFlow.CONDITION, DollFlow.MERGE, DollSubroutines.CALL))).toList();
    public static final boolean EXECUTION_AVAILABLE = true;

    public record Node(String id, String kind, double x, double y, JsonObject values) {
        public Node { values = values.deepCopy(); }
        @Override public JsonObject values() { return values.deepCopy(); }
    }
    public record Edge(String id, String from, String output, String to, String input, String type) { }

    public static final class Subgraph {
        private final String id, name, start, end;
        private final DollSubroutines.Definition definition;
        private final List<Node> nodes;
        private final List<Edge> edges;
        private final DollVariables variables;
        private final DollFlow flow;
        private final DollOperations program;
        private final List<DollOperations.Step> steps;

        private Subgraph(String id, String name, DollSubroutines.Definition definition, List<Node> nodes,
                         List<Edge> edges, DollVariables variables, DollFlow flow, DollOperations program,
                         List<String> order, String start, String end) {
            this.id = id; this.name = name; this.definition = definition;
            this.nodes = List.copyOf(nodes); this.edges = List.copyOf(edges);
            this.variables = variables; this.flow = flow; this.program = program;
            this.steps = program != null ? program.steps() : order.stream()
                    .map(node -> new DollOperations.Step(node, false, null)).toList();
            this.start = start; this.end = end;
        }
        public String id() { return id; }
        public String name() { return name; }
        public DollSubroutines.Definition definition() { return definition; }
        public List<Node> nodes() { return nodes; }
        public List<Edge> edges() { return edges; }
        public DollVariables variables() { return variables; }
        public DollFlow flow() { return flow; }
        public DollOperations program() { return program; }
        public List<DollOperations.Step> steps() { return steps; }
        public String start() { return start; }
        public String end() { return end; }
        public Node node(String id) { return nodes.stream().filter(n -> n.id().equals(id)).findFirst().orElse(null); }
    }

    private final String source, name, mode;
    private final List<Node> nodes;
    private final List<Edge> edges;
    private final List<DollWorldTarget> targets;
    private final DollVariables variables;
    private final DollOperations program;
    private final List<DollOperations.Step> steps;
    private final Map<String, Subgraph> subroutines;
    private final Map<String, DollSubroutines.Definition> definitions;
    private final Subgraph root;

    private DollTaskGraph(String source, String name, String mode, List<Node> nodes, List<Edge> edges,
                          List<DollWorldTarget> targets, DollVariables variables, DollOperations program,
                          List<String> order, Map<String, Subgraph> subroutines,
                          Map<String, DollSubroutines.Definition> definitions, Subgraph root) {
        this.variables = variables;
        this.program = program;
        this.source = source; this.name = name; this.mode = mode;
        this.nodes = List.copyOf(nodes); this.edges = List.copyOf(edges); this.targets = List.copyOf(targets);
        this.steps = program != null ? program.steps() : order.stream()
                .map(id -> new DollOperations.Step(id, false, null)).toList();
        this.subroutines = Map.copyOf(subroutines);
        this.definitions = Map.copyOf(definitions);
        this.root = root;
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
    public Map<String, Subgraph> subroutines() { return subroutines; }
    public Map<String, DollSubroutines.Definition> definitions() { return definitions; }
    public Subgraph root() { return root; }
    public Subgraph subroutine(String id) { return id.isEmpty() ? root : subroutines.get(id); }
    public boolean hasSubroutines() { return !subroutines.isEmpty(); }
    public boolean operations() { return program != null; }
    public boolean conditional() { return program != null && program.flow().conditional(); }
    public int workCards() {
        if (hasSubroutines()) return Math.max(price(), conditional() ? program.flow().bound(Map.of(), id -> 1) : steps.size());
        return conditional() ? program.flow().bound(Map.of(), id -> 1) : steps.size();
    }
    public int price() { return program == null ? steps.size() : program.price(); }
    public int moveCards() { return (int) steps.stream().filter(step -> !step.assignment() && !condition(step.node())).count(); }
    public boolean condition(String id) { return program != null && program.flow().condition(id); }
    public List<DollOperations.Step> route(Map<String, Boolean> choices) {
        return program == null ? steps : program.route(choices);
    }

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

    /** Drafts may be unfinished. Published paths must all reach the same end. */
    public static DollTaskGraph read(String source, boolean publish, Predicate<ResourceLocation> dimensions) {
        return read(source, publish, dimensions, true);
    }

    public static DollTaskGraph stored(String source, boolean publish) {
        return read(source, publish, dim -> true, false);
    }

    private record RawGraph(List<Node> nodes, List<Edge> edges, String start, String end, Map<String, Node> byId,
                            boolean moves) { }

    private static DollTaskGraph read(String source, boolean publish, Predicate<ResourceLocation> dimensions, boolean live) {
        if (source == null || bytes(source) > MAX_DOCUMENT_BYTES) throw invalid("graph_size", "");
        try {
            JsonObject parsedRoot = DollSource.parse(source);
            if (!parsedRoot.has("version") || !parsedRoot.get("version").isJsonPrimitive()
                    || !parsedRoot.get("version").getAsJsonPrimitive().isNumber()) throw invalid("graph_version", "");
            var version = parsedRoot.get("version").getAsBigDecimal();
            boolean v3 = version.compareTo(java.math.BigDecimal.valueOf(VERSION)) == 0;
            boolean v4 = version.compareTo(java.math.BigDecimal.valueOf(VARIABLE_VERSION)) == 0;
            boolean v6 = version.compareTo(java.math.BigDecimal.valueOf(SENSOR_VERSION)) == 0;
            boolean v7 = version.compareTo(java.math.BigDecimal.valueOf(CONDITIONAL_VERSION)) == 0;
            boolean v8 = version.compareTo(java.math.BigDecimal.valueOf(SUBROUTINE_VERSION)) == 0;
            boolean operations = v8 || v7 || v6 || version.compareTo(java.math.BigDecimal.valueOf(OPERATIONS_VERSION)) == 0;
            boolean extended = v4 || operations;
            if (!extended && !v3) throw invalid("graph_version", "");
            if (!v8 && bytes(source) > MAX_BYTES) throw invalid("graph_size", "");
            if (extended) {
                DollSource.checkDocument(source);
                var allowedRoot = new HashSet<>(Set.of("version", "name", "mode", "nodes", "edges", "serial"));
                if (v8) allowedRoot.add("subroutines");
                if (!allowedRoot.containsAll(parsedRoot.keySet())) throw invalid("graph_format", "");
            }
            if (extended && parsedRoot.has("serial") && (!parsedRoot.get("serial").isJsonPrimitive()
                    || !parsedRoot.getAsJsonPrimitive("serial").isNumber()
                    || parsedRoot.get("serial").getAsBigDecimal().intValueExact() < 0)) throw invalid("graph_format", "");
            if (!parsedRoot.has("name") || !parsedRoot.get("name").isJsonPrimitive()
                    || !parsedRoot.getAsJsonPrimitive("name").isString()
                    || !parsedRoot.has("mode") || !parsedRoot.get("mode").isJsonPrimitive()
                    || !parsedRoot.getAsJsonPrimitive("mode").isString()) throw invalid("graph_format", "");
            String name = parsedRoot.get("name").getAsString(), mode = parsedRoot.get("mode").getAsString();
            if (bytes(name) > 128 || publish && name.isBlank()) throw invalid("graph_name", "");
            if (!List.of("once", "shift").contains(mode)) throw invalid("graph_mode", "");

            Map<String, DollSubroutines.Definition> definitions = new LinkedHashMap<>();
            List<SubEntry> subEntries = new ArrayList<>();
            if (v8) readDefinitions(parsedRoot, definitions, subEntries);

            List<String> allowed = v8 ? EDITABLE_KINDS : v7 ? EDITABLE_KINDS.stream()
                    .filter(kind -> !kind.equals(DollSubroutines.CALL)).toList()
                    : v6 ? SENSOR_KINDS : operations ? OPERATION_KINDS
                    : v4 ? List.of(DollVariables.DECLARE, DollVariables.READ) : List.of();
            RawGraph rootRaw = parseGraph(parsedRoot.getAsJsonArray("nodes"), parsedRoot.getAsJsonArray("edges"),
                    allowed, extended, v7, v8, operations, publish, dimensions, "root");
            int totalNodes = rootRaw.nodes().size(), totalEdges = rootRaw.edges().size();
            var variables = new DollVariables(rootRaw.nodes(), publish, live, dimensions);
            if (!operations) for (var edge : rootRaw.edges()) if (!edge.type().equals("flow")) variables.connect(edge);
            var rootFlow = new DollFlow(rootRaw.byId(), rootRaw.edges(), rootRaw.start(),
                    publish && (rootRaw.moves() || v8));
            Map<String, RawGraph> rawSubs = new LinkedHashMap<>();
            Map<String, DollVariables> subVars = new LinkedHashMap<>();
            Map<String, DollFlow> flows = new LinkedHashMap<>();
            flows.put("", rootFlow);
            for (var entry : subEntries) {
                RawGraph raw = parseGraph(entry.nodes(), entry.edges(), allowed, extended, v7, v8, operations, publish,
                        dimensions, entry.definition().id());
                rawSubs.put(entry.definition().id(), raw);
                totalNodes = Math.addExact(totalNodes, raw.nodes().size());
                totalEdges = Math.addExact(totalEdges, raw.edges().size());
                if (totalNodes > DollSubroutines.MAX_TOTAL_NODES || totalEdges > MAX_TOTAL_EDGES)
                    throw invalid("graph_nodes", entry.definition().id());
                var v = new DollVariables(raw.nodes(), variables.taskMap(), true, publish, live, dimensions);
                subVars.put(entry.definition().id(), v);
                var subFlow = new DollFlow(raw.byId(), raw.edges(), raw.start(), publish);
                if (publish && subFlow.route(Map.of()).isEmpty())
                    throw invalid("missing_action", entry.definition().id());
                flows.put(entry.definition().id(), subFlow);
            }
            if (!v8 && !subEntries.isEmpty()) throw invalid("graph_format", "");

            Map<String, Map<String, DollSubroutines.CallSpec>> specs = new LinkedHashMap<>();
            specs.put("", collectCalls(rootRaw, definitions));
            Map<String, List<String>> callTargets = new LinkedHashMap<>();
            callTargets.put("", new ArrayList<>(specs.get("").values().stream().map(DollSubroutines.CallSpec::defId).toList()));
            for (var entry : subEntries) {
                var id = entry.definition().id();
                var map = collectCalls(rawSubs.get(id), definitions);
                specs.put(id, map);
                callTargets.put(id, new ArrayList<>(map.values().stream().map(DollSubroutines.CallSpec::defId).toList()));
            }
            checkCalls(definitions, callTargets);

            var opsById = new LinkedHashMap<String, DollOperations>();
            var rootOps = operations ? new DollOperations(rootRaw.nodes(), rootRaw.edges(), rootFlow, variables,
                    publish, live, dimensions, specs.get(""), Map.of(), Map.of()) : null;
            opsById.put("", rootOps);
            for (var entry : subEntries) {
                var def = entry.definition();
                var raw = rawSubs.get(def.id());
                opsById.put(def.id(), new DollOperations(raw.nodes(), raw.edges(), flows.get(def.id()),
                        subVars.get(def.id()), publish, live, dimensions, specs.get(def.id()),
                        DollSubroutines.startOutputs(def), DollSubroutines.endInputs(def)));
            }
            for (var ops : opsById.values()) if (ops != null)
                ops.bindDefinitionPrice(id -> opsById.get(id) == null ? 0 : opsById.get(id).price());
            if (publish) {
                checkResultAvailability(rootRaw, specs.get(""), rootFlow);
                for (var entry : subEntries) checkResultAvailability(rawSubs.get(entry.definition().id()),
                        specs.get(entry.definition().id()), flows.get(entry.definition().id()));
            }

            List<String> order = rootFlow.route(Map.of());
            List<DollWorldTarget> targets = new ArrayList<>();
            for (Node node : rootRaw.nodes()) {
                if (node.kind.equals("move") && !operations) {
                    var target = variables.target(node, Map.of());
                    if (publish || target.address() != null) targets.add(target.require(node.id));
                }
            }
            if (publish) {
                boolean action = v8 ? !rootFlow.route(Map.of()).isEmpty() : rootRaw.moves();
                if (!action) throw invalid("missing_action", "");
            }
            var subgraphs = new LinkedHashMap<String, Subgraph>();
            for (var entry : subEntries) {
                var def = entry.definition();
                var raw = rawSubs.get(def.id());
                subgraphs.put(def.id(), new Subgraph(def.id(), def.name(), def, raw.nodes(), raw.edges(),
                        subVars.get(def.id()), flows.get(def.id()), opsById.get(def.id()),
                        flows.get(def.id()).route(Map.of()), raw.start(), raw.end()));
            }
            var rootGraph = new Subgraph("", name, null, rootRaw.nodes(), rootRaw.edges(), variables, rootFlow,
                    rootOps, order, rootRaw.start(), rootRaw.end());
            return new DollTaskGraph(source, name, mode, rootRaw.nodes(), rootRaw.edges(), targets, variables,
                    rootOps, order, subgraphs, definitions, rootGraph);
        } catch (IllegalArgumentException error) { throw error; }
        catch (RuntimeException error) { throw invalid("graph_format", ""); }
    }

    private static void checkResultAvailability(RawGraph raw, Map<String, DollSubroutines.CallSpec> specs,
                                                DollFlow flow) {
        if (specs.isEmpty()) return;
        var nodes = raw.byId();
        var flowNodes = new HashSet<String>();
        for (var node : raw.nodes()) {
            String kind = node.kind();
            if (!flow.allSteps().contains(node.id()) && !kind.equals("start") && !kind.equals("end")
                    && !kind.equals(DollFlow.MERGE) && !DollFlow.WORK_KINDS.contains(kind)) continue;
            flowNodes.add(node.id());
        }
        var successors = new HashMap<String, List<String>>();
        var preds = new HashMap<String, List<String>>();
        var inDegree = new HashMap<String, Integer>();
        for (var node : raw.nodes()) if (node.kind().equals("merge") || node.kind().equals("end")
                || node.kind().equals("start") || DollFlow.WORK_KINDS.contains(node.kind())) {
            flowNodes.add(node.id()); inDegree.putIfAbsent(node.id(), 0);
        }
        for (var edge : raw.edges()) if (edge.type().equals("flow")) {
            successors.computeIfAbsent(edge.from(), ignored -> new ArrayList<>()).add(edge.to());
            preds.computeIfAbsent(edge.to(), ignored -> new ArrayList<>()).add(edge.from());
            inDegree.merge(edge.to(), 1, Integer::sum);
        }
        var pending = new java.util.ArrayDeque<String>();
        for (var id : flowNodes) if (inDegree.getOrDefault(id, 0) == 0) pending.add(id);
        var dominators = new HashMap<String, java.util.Set<String>>();
        dominators.put(raw.start(), Set.of(raw.start()));
        var processed = new HashSet<String>();
        while (!pending.isEmpty()) {
            String id = pending.remove();
            if (!processed.add(id)) continue;
            if (!id.equals(raw.start())) {
                var predecessors = preds.getOrDefault(id, List.of());
                Set<String> dom = null;
                for (var parent : predecessors) {
                    var parentDom = dominators.get(parent);
                    if (parentDom == null) continue;
                    if (dom == null) dom = new HashSet<>(parentDom);
                    else dom.retainAll(parentDom);
                }
                if (dom == null) dom = new HashSet<>();
                dom.add(id);
                dominators.put(id, dom);
            }
            for (var next : successors.getOrDefault(id, List.of()))
                if (inDegree.merge(next, -1, Integer::sum) == 0) pending.add(next);
        }
        var wires = new HashMap<String, List<Edge>>();
        for (var edge : raw.edges()) if (!edge.type().equals("flow"))
            wires.computeIfAbsent(edge.from(), ignored -> new ArrayList<>()).add(edge);
        for (var call : specs.keySet()) {
            var frontier = new HashSet<String>();
            for (var wire : wires.getOrDefault(call, List.of())) frontier.add(wire.to());
            var seen = new HashSet<String>();
            while (!frontier.isEmpty()) {
                var next = new HashSet<String>();
                for (var id : frontier) {
                    if (!seen.add(id)) continue;
                    var node = nodes.get(id);
                    if (node == null) continue;
                    boolean consumer = node.kind().equals("end") || node.kind().equals("move")
                            || node.kind().equals(DollVariables.SET) || node.kind().equals(DollFlow.CONDITION)
                            || node.kind().equals(DollSubroutines.CALL);
                    if (consumer && !dominators.getOrDefault(id, Set.of()).contains(call))
                        throw invalid("result_available", id + ":" + call);
                    for (var wire : wires.getOrDefault(id, List.of())) next.add(wire.to());
                }
                frontier = next;
            }
        }
    }

    private record SubEntry(DollSubroutines.Definition definition, JsonArray nodes, JsonArray edges) { }

    private static void readDefinitions(JsonObject root, Map<String, DollSubroutines.Definition> definitions,
                                        List<SubEntry> entries) {
        var raw = root.has("subroutines") ? root.get("subroutines") : new JsonArray();
        if (!(raw instanceof JsonArray array) || array.size() > DollSubroutines.MAX_SUBROUTINES)
            throw invalid("sub_id", "");
        var names = new HashSet<String>();
        for (var item : array) {
            if (!(item instanceof JsonObject entry)
                    || !entry.keySet().equals(Set.of("id", "name", "inputs", "outputs", "nodes", "edges")))
                throw invalid("graph_format", "");
            if (!(entry.get("id") instanceof com.google.gson.JsonPrimitive idPrimitive) || !idPrimitive.isString()
                    || !(entry.get("name") instanceof com.google.gson.JsonPrimitive namePrimitive) || !namePrimitive.isString())
                throw invalid("sub_id", "");
            if (definitions.containsKey(idPrimitive.getAsString())) throw invalid("sub_duplicate", idPrimitive.getAsString());
            var def = DollSubroutines.readDefinition(idPrimitive.getAsString(), namePrimitive.getAsString(),
                    entry.get("inputs"), entry.get("outputs"));
            if (!names.add(def.name())) throw invalid("sub_name", def.id() + ":" + def.name());
            if (!(entry.get("nodes") instanceof JsonArray nodes) || !(entry.get("edges") instanceof JsonArray edges))
                throw invalid("graph_format", def.id());
            definitions.put(def.id(), def);
            entries.add(new SubEntry(def, nodes, edges));
        }
    }

    private static Map<String, DollSubroutines.CallSpec> collectCalls(RawGraph graph,
                                                                      Map<String, DollSubroutines.Definition> definitions) {
        var result = new LinkedHashMap<String, DollSubroutines.CallSpec>();
        for (var node : graph.nodes()) if (node.kind().equals(DollSubroutines.CALL))
            result.put(node.id(), DollSubroutines.spec(node, definitions));
        return Map.copyOf(result);
    }

    private static void checkCalls(Map<String, DollSubroutines.Definition> definitions,
                                   Map<String, List<String>> targets) {
        var state = new HashMap<String, Integer>();
        var path = new ArrayList<String>();
        for (var id : definitions.keySet()) cycleCheck(id, targets, state, path);
        for (var start : targets.keySet()) depthCheck(start, 0, new HashSet<>(), targets);
    }

    private static void cycleCheck(String id, Map<String, List<String>> targets, Map<String, Integer> state,
                                   List<String> path) {
        int mark = state.getOrDefault(id, 0);
        if (mark == 2) return;
        if (mark == 1) {
            int at = path.indexOf(id);
            var chain = new ArrayList<>(path.subList(at, path.size())); chain.add(id);
            throw invalid("call_cycle", String.join(">", chain));
        }
        state.put(id, 1); path.add(id);
        for (var next : targets.getOrDefault(id, List.of())) cycleCheck(next, targets, state, path);
        path.remove(path.size() - 1); state.put(id, 2);
    }

    private static void depthCheck(String id, int depth, Set<String> ancestors, Map<String, List<String>> targets) {
        if (depth > DollSubroutines.MAX_NESTING) {
            var chain = new ArrayList<>(ancestors); chain.add(id);
            throw invalid("call_depth", String.join(">", chain));
        }
        var nextAncestors = new HashSet<>(ancestors);
        if (!nextAncestors.add(id)) return;
        for (var next : targets.getOrDefault(id, List.of())) depthCheck(next, depth + 1, nextAncestors, targets);
    }

    private static RawGraph parseGraph(JsonArray ns, JsonArray es, List<String> allowed, boolean extended,
                                       boolean v7, boolean v8, boolean operations, boolean publish,
                                       Predicate<ResourceLocation> dimensions, String graphId) {
        if (ns == null || es == null || ns.size() < 2 || ns.size() > MAX_NODES
                || es.size() > (operations ? 4 : 2) * MAX_NODES) throw invalid("graph_nodes", graphId.equals("root") ? "" : graphId);
        List<Node> nodes = new ArrayList<>(); List<Edge> edges = new ArrayList<>();
        Map<String, Node> byId = new HashMap<>();
        for (var value : ns) {
            if (!(value instanceof JsonObject n)) throw invalid("graph_format", graphId);
            String id = identifier(n, "id"), kind = DollValue.string(n.get("kind"));
            if (!List.of("start", "end", "move").contains(kind) && !allowed.contains(kind))
                throw invalid("kind_unavailable", id);
            if (kind.equals(DollSubroutines.CALL) && !v8) throw invalid("kind_unavailable", id);
            if (extended && n.keySet().stream().anyMatch(key -> !Set.of("id", "kind", "x", "y", "values").contains(key)))
                throw invalid("graph_fields", id);
            if (!n.get("x").isJsonPrimitive() || !n.get("x").getAsJsonPrimitive().isNumber()
                    || !n.get("y").isJsonPrimitive() || !n.get("y").getAsJsonPrimitive().isNumber())
                throw invalid("graph_position", id);
            double x = n.get("x").getAsDouble(), y = n.get("y").getAsDouble();
            if (!Double.isFinite(x) || !Double.isFinite(y) || Math.abs(x) > 1_000_000 || Math.abs(y) > 1_000_000)
                throw invalid("graph_position", id);
            JsonObject fields = n.getAsJsonObject("values");
            if (fields == null || !kind.equals(DollVariables.DECLARE) && !kind.equals(DollVariables.READ)
                    && !operations && fields.keySet().stream().anyMatch(k -> !kind.equals("move") || !k.equals("target")))
                throw invalid("graph_fields", id);
            String typeKey = kind.equals(DollVariables.DECLARE) ? "type" : "element";
            if (!(v7 || v8) && fields.has(typeKey) && fields.get(typeKey).isJsonPrimitive()
                    && Set.of("boolean", "list<boolean>").contains(fields.get(typeKey).getAsString()))
                throw invalid("value_type", id);
            if (v8 && kind.equals(DollSubroutines.CALL)) {
                // Full call-card validation runs when call specs are collected; reject malformed JSON early.
                var values = fields;
                if (!(values.get("ref") instanceof com.google.gson.JsonPrimitive ref) || !ref.isString()
                        || !(values.get("mode") instanceof com.google.gson.JsonPrimitive mode) || !mode.isString())
                    throw invalid("graph_fields", id);
            }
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
        Set<String> edgeIds = new HashSet<>();
        int dataEdges = 0, flowEdges = 0;
        if (es != null) for (var value : es) {
            if (!(value instanceof JsonObject e)) throw invalid("graph_format", graphId);
            JsonArray from = e.getAsJsonArray("from"), to = e.getAsJsonArray("to");
            String edgeId = identifier(e, "id");
            if (extended && !Set.of("id", "from", "to", "type").equals(e.keySet())) throw invalid("graph_port", edgeId);
            if (from == null || to == null || from.size() != 2 || to.size() != 2) throw invalid("graph_port", edgeId);
            Edge edge = new Edge(edgeId, DollValue.string(from.get(0)), DollValue.string(from.get(1)),
                    DollValue.string(to.get(0)), DollValue.string(to.get(1)), DollValue.string(e.get("type")));
            Node a = byId.get(edge.from()), b = byId.get(edge.to());
            if (!edgeIds.add(edge.id())) throw invalid("graph_duplicate", edge.id());
            if (a == null || b == null || a == b) throw invalid("graph_port", edge.id());
            if (edge.type().equals("flow")) flowEdges++;
            else {
                if (!operations && !v8) {
                    if (!a.kind().equals(DollVariables.READ) || !b.kind().equals("move")) throw invalid("graph_port", edge.id());
                }
                dataEdges++;
            }
            if (flowEdges > MAX_NODES || dataEdges > (operations ? 4 : 1) * MAX_NODES)
                throw invalid("graph_nodes", edge.id());
            edges.add(edge);
        }
        String start = nodes.stream().filter(n -> n.kind().equals("start")).findFirst().orElseThrow().id();
        String end = nodes.stream().filter(n -> n.kind().equals("end")).findFirst().orElseThrow().id();
        boolean moves = nodes.stream().anyMatch(n -> n.kind().equals("move"));
        return new RawGraph(List.copyOf(nodes), List.copyOf(edges), start, end, byId, moves);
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
