package com.bitsson.gensokyou.ritual.doll;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * Typed value cards and per-step evaluation. A live resolver is supplied only by the assigned execution.
 */
public final class DollOperations {
    public static final String SET = "set_variable";
    public static final String ARITHMETIC = "op_arithmetic";
    public static final String CONCAT = "op_concat";
    public static final String POSITION = "op_position";
    public static final String SPLIT_POSITION = "op_split_position";
    public static final String ITEM = "op_item";
    public static final String SPLIT_ITEM = "op_split_item";
    public static final String LIST = "op_list";
    public static final String APPEND = "op_list_append";
    public static final String LENGTH = "op_list_length";
    public static final String GET = "op_list_get";
    public static final String COMPARE = "op_compare", AND = "op_and", OR = "op_or", NOT = "op_not";
    public static final List<String> LOGIC = List.of(COMPARE, AND, OR, NOT);
    public static final List<String> COMPARISONS = List.of("eq", "ne", "gt", "lt", "ge", "le");

    public static List<String> comparisons(String type) {
        return type.equals("number") ? COMPARISONS : COMPARISONS.subList(0, 2);
    }

    public static final List<String> OPERATIONS = List.of(ARITHMETIC, CONCAT, POSITION, SPLIT_POSITION,
            ITEM, SPLIT_ITEM, LIST, APPEND, LENGTH, GET);
    public static final List<String> OPERATORS = List.of("add", "sub", "mul", "div");
    public static final int MAX_VISITS = 512;
    public static final int MAX_DEPTH = 32;
    public static final int MAX_STATE_BYTES = 24 * 1024;
    public static final int MAX_OBSERVATIONS = 64;
    public static final MathContext DIVISION = new MathContext(16, RoundingMode.HALF_EVEN);

    public record Step(String node, boolean assignment, @Nullable String ref) { }
    public record Preview(int step, String node, @Nullable DollValue before, @Nullable DollValue after,
                          @Nullable DollWorldTarget target) { }
    public record Observation(int step, String node, String ref, String name, DollValue before, DollValue after) {
        public JsonObject json() {
            var value = new JsonObject();
            value.addProperty("step", step); value.addProperty("node", node); value.addProperty("ref", ref);
            value.addProperty("name", name);
            value.add("before", before.json()); value.add("after", after.json());
            return value;
        }
    }

    private record Wire(String from, String output, String to, String input) { }

    private final Map<String, DollTaskGraph.Node> byId = new LinkedHashMap<>();
    private final Map<String, Wire> wires = new HashMap<>();
    private final Map<String, List<String>> rows = new HashMap<>();
    private final Map<String, String> references = new HashMap<>();
    private final DollVariables variables;
    private final DollFlow flow;
    private final List<Step> steps;
    private final Map<String, Step> work = new LinkedHashMap<>();
    private final Map<String, Map<String, Integer>> queries = new HashMap<>();
    private final Map<String, Map<String, Integer>> conditionQueries = new HashMap<>();
    private final Set<String> pending = new HashSet<>();
    private final boolean live;
    private final Predicate<ResourceLocation> dimensions;
    private final Map<String, DollSubroutines.CallSpec> calls;
    private final Map<String, String> startOutputs, endInputs;
    private ToIntFunction<String> definitionPrice = id -> 0;

    /** Evaluation frame: shared task variables plus current locals, frozen start inputs and completed call outputs. */
    public record Context(Map<String, DollValue> vars, Map<String, DollValue> inputs, int index,
                          Map<String, Map<String, DollValue>> calls) {
        public static Context of(Map<String, DollValue> vars) { return new Context(vars, Map.of(), 0, Map.of()); }
    }

    DollOperations(List<DollTaskGraph.Node> nodes, List<DollTaskGraph.Edge> edges, DollFlow flow,
                DollVariables variables, boolean publish, boolean live, Predicate<ResourceLocation> dimensions) {
        this(nodes, edges, flow, variables, publish, live, dimensions, Map.of(), Map.of(), Map.of());
    }

    DollOperations(List<DollTaskGraph.Node> nodes, List<DollTaskGraph.Edge> edges, DollFlow flow,
                DollVariables variables, boolean publish, boolean live, Predicate<ResourceLocation> dimensions,
                Map<String, DollSubroutines.CallSpec> calls, Map<String, String> startOutputs,
                Map<String, String> endInputs) {
        this.flow = flow;
        this.variables = variables;
        this.live = live;
        this.dimensions = dimensions;
        this.calls = calls;
        this.startOutputs = startOutputs;
        this.endInputs = endInputs;
        for (var node : nodes) byId.put(node.id(), node);
        for (var node : nodes) if (node.kind().equals(SET)) references.put(node.id(), reference(node));
        for (var node : nodes) validate(node, publish);
        for (var edge : edges) if (!edge.type().equals("flow")) connect(edge);
        for (var node : nodes) checkManual(node, publish);
        checkCycles();
        for (String id : flow.route(Map.of())) work.put(id, new Step(id, byId.get(id).kind().equals(SET), references.get(id)));
        this.steps = List.copyOf(work.values());
        var unknown = new HashSet<String>();
        for (var step : steps) {
            var prices = queryDependencies(step.node(), "");
            var condition = calls.get(step.node());
            if (condition != null) {
                conditionQueries.put(step.node(), Map.copyOf(queryDependencies(step.node(), "condition")));
                if (unknownDependency(step.node(), "", unknown) || unknownDependency(step.node(), "condition", unknown))
                    pending.add(step.node());
            } else if (unknownDependency(step.node(), "", unknown)) pending.add(step.node());
            boolean sampled = !prices.isEmpty() || !conditionQueries.getOrDefault(step.node(), Map.of()).isEmpty();
            if (sampled) pending.add(step.node());
            queries.put(step.node(), Map.copyOf(prices));
            if (step.assignment()) {
                if (pending.contains(step.node())) unknown.add(step.ref());
                else if (!flow.conditional()) unknown.remove(step.ref());
            }
        }
    }

    void bindDefinitionPrice(ToIntFunction<String> prices) { definitionPrice = prices; }

    public boolean isCall(String id) { return calls.containsKey(id); }
    public DollSubroutines.CallSpec callSpec(String id) { return calls.get(id); }
    public Map<String, Integer> conditionQueries(String id) { return conditionQueries.getOrDefault(id, Map.of()); }
    public boolean startNode(String id) { var n = byId.get(id); return n != null && n.kind().equals("start") && !startOutputs.isEmpty(); }

    private Map<String, Integer> queryDependencies(String nodeId, String phase) {
        var found = new HashSet<String>();
        if (phase.equals("condition")) {
            var wire = wires.get(nodeId + ":condition");
            if (wire != null) dependencyNodes(wire.from(), found);
        } else if (calls.containsKey(nodeId)) {
            var spec = calls.get(nodeId);
            for (var key : spec.inputTypes().keySet()) {
                if (key.equals("condition")) continue;
                var wire = wires.get(nodeId + ":" + key);
                if (wire != null) dependencyNodes(wire.from(), found);
            }
        } else {
            dependencyNodes(nodeId, found);
            found.remove(nodeId);
        }
        var prices = new HashMap<String, Integer>();
        for (var id : found) {
            var node = byId.get(id);
            if (node != null && DollSensors.KINDS.contains(node.kind())) prices.put(id, DollSensors.price(radiusBound(node)));
        }
        return prices;
    }

    private void dependencyNodes(String id, Set<String> seen) {
        if (!seen.add(id)) return;
        for (var wire : wires.values()) if (wire.to.equals(id)) dependencyNodes(wire.from, seen);
    }

    private boolean unknownDependency(String nodeId, String phase, Set<String> unknown) {
        var seen = new HashSet<String>();
        if (phase.equals("condition")) {
            var wire = wires.get(nodeId + ":condition");
            if (wire != null) dependencyNodes(wire.from(), seen);
        } else if (calls.containsKey(nodeId)) {
            for (var key : calls.get(nodeId).inputTypes().keySet()) {
                if (key.equals("condition")) continue;
                var wire = wires.get(nodeId + ":" + key);
                if (wire != null) dependencyNodes(wire.from(), seen);
            }
        } else dependencyNodes(nodeId, seen);
        for (var id : seen) {
            var node = byId.get(id);
            if (node != null && node.kind().equals(DollVariables.READ) && unknown.contains(reference(node))) return true;
        }
        return false;
    }

    private void dependencies(String id, Set<String> seen) {
        if (!seen.add(id)) return;
        for (var wire : wires.values()) if (wire.to.equals(id)) dependencies(wire.from, seen);
    }

    private int radiusBound(DollTaskGraph.Node node) {
        if (!node.kind().equals(DollSensors.CHESTS)) return 0;
        if (wires.containsKey(node.id() + ":radius") || !node.values().has("radius")) return DollSensors.MAX_RADIUS;
        return node.values().get("radius").getAsInt();
    }

    public boolean pending(Step step) { return pending.contains(step.node()); }
    public Map<String, Integer> queries(Step step) { return queries.get(step.node()); }
    public Map<String, Integer> queries(String node) { return queries.getOrDefault(node, Map.of()); }
    public int nodeCost(String id) { return cost(id); }
    public DollFlow flow() { return flow; }
    private int queryCost(String id) { return queries.get(id).values().stream().reduce(0, Math::addExact); }
    private int conditionQueryCost(String id) {
        return conditionQueries.getOrDefault(id, Map.of()).values().stream().reduce(0, Math::addExact);
    }
    private int cost(String id) { return calls.containsKey(id) ? callCost(id) : Math.addExact(1, queryCost(id)); }

    private int callCost(String id) {
        var spec = calls.get(id);
        int entry = Math.addExact(1, queryCost(id));
        int nested = definitionPrice.applyAsInt(spec.defId());
        if (spec.mode().equals(DollSubroutines.ONCE)) return Math.addExact(entry, nested);
        int count = staticCount(id, spec);
        int perIteration = Math.addExact(1, nested);
        if (spec.whileMode()) perIteration = Math.addExact(perIteration, Math.addExact(1, conditionQueryCost(id)));
        try { return Math.addExact(entry, Math.multiplyExact(count, perIteration)); }
        catch (ArithmeticException overflow) { throw located("expr_overflow", id, ""); }
    }

    /** Static upper bound; a manual count or literal list may narrow the declared limit. */
    public int staticCount(String id, DollSubroutines.CallSpec spec) {
        if (spec.mode().equals(DollSubroutines.COUNT) && !wires.containsKey(id + ":count")) {
            try {
                int value = DollSubroutines.integer(byId.get(id).values().get("count"));
                if (value >= 0 && value <= spec.limit()) return value;
            } catch (RuntimeException ignored) { }
        }
        if (spec.mode().equals(DollSubroutines.EACH)) {
            String key = DollSubroutines.inputKey(spec.element());
            if (!wires.containsKey(id + ":" + key)) {
                var raw = byId.get(id).values().get(key);
                if (raw instanceof JsonArray array && array.size() <= spec.limit()) return array.size();
            }
        }
        return spec.limit();
    }

    public int price() { return flow.bound(Map.of(), this::cost); }
    public int sidePrice(String id, boolean yes) { return flow.side(id, yes, this::cost); }
    public int queryPrice() { return flow.bound(Map.of(), this::queryCost); }
    public int queryCount() { return flow.bound(Map.of(), id -> queries.getOrDefault(id, Map.of()).size()); }
    public int maxRadius() {
        var all = new HashMap<String, Integer>();
        queries.values().forEach(all::putAll);
        conditionQueries.values().forEach(all::putAll);
        return all.keySet().stream().map(byId::get).mapToInt(this::radiusBound).max().orElse(0);
    }

    public Map<String, Integer> callQueries(String id) { return queries.getOrDefault(id, Map.of()); }

    private static String reference(DollTaskGraph.Node node) {
        var value = node.values().get("ref");
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString() : "";
    }

    private void validate(DollTaskGraph.Node node, boolean publish) {
        switch (node.kind()) {
            case DollFlow.CONDITION -> requireKeys(node, Set.of("pair", "test"));
            case DollFlow.MERGE -> requireKeys(node, Set.of("pair"));
            case DollSensors.SELF, DollSensors.WORKSHOP, DollSensors.BAG -> requireKeys(node, Set.of());
            case DollSensors.COUNT -> requireKeys(node, Set.of("type"));
            case DollSensors.CHESTS -> requireKeys(node, Set.of("center", "radius", "limit"));
            case SET -> {
                requireKeys(node, Set.of("ref", "value"));
                String ref = reference(node);
                if (ref.isEmpty()) {
                    if (publish) throw located("variable_ref", node.id(), "");
                    return;
                }
                if (variables.declaration(ref) == null) throw located("variable_ref", node.id(), ref);
            }
            case ARITHMETIC -> {
                requireKeys(node, Set.of("op", "a", "b"));
                if (!OPERATORS.contains(string(node, "op"))) throw located("graph_fields", node.id(), "op");
            }
            case COMPARE -> {
                requireKeys(node, Set.of("type", "op", "a", "b"));
                String type = string(node, "type");
                try { DollValue.element(type); }
                catch (IllegalArgumentException error) { throw relocate(error, node.id()); }
                if (!comparisons(type).contains(string(node, "op"))) throw located("graph_fields", node.id(), "op");
            }
            case AND, OR, CONCAT -> requireKeys(node, Set.of("a", "b"));
            case NOT -> requireKeys(node, Set.of("value"));
            case POSITION -> {
                requireKeys(node, Set.of("x", "y", "z", "dimension", "base"));
                var dimension = ResourceLocation.tryParse(string(node, "dimension"));
                if (dimension == null || dimension.getPath().isEmpty()) throw located("target_dimension", node.id(), "");
                if (live && !dimensions.test(dimension)) throw located("target_dimension", node.id(), "");
            }
            case SPLIT_POSITION, SPLIT_ITEM -> requireKeys(node, Set.of("value"));
            case ITEM -> requireKeys(node, Set.of("type", "count"));
            case LIST -> {
                requireKeys(node, Set.of("element", "items"));
                if (!DollValue.SCALARS.contains(element(node))) throw located("value_type", node.id(), "");
                var items = node.values().get("items");
                if (!(items instanceof JsonArray array) || array.size() > DollValue.MAX_ITEMS)
                    throw located("value_list", node.id(), "");
                var ids = new HashSet<String>();
                var index = 0;
                for (var raw : array) {
                    index++;
                    if (!(raw instanceof JsonObject entry) || !entry.has("id")
                            || entry.keySet().stream().anyMatch(key -> !key.equals("id") && !key.equals("value")))
                        throw located("graph_fields", node.id(), Integer.toString(index));
                    String id = DollValue.string(entry.get("id"));
                    if (!id.matches("r[0-9]{1,3}") || !ids.add(id))
                        throw located("graph_duplicate", node.id(), Integer.toString(index));
                }
                rows.put(node.id(), array.asList().stream().map(raw -> DollValue.string(raw.getAsJsonObject().get("id"))).toList());
            }
            case APPEND -> {
                requireKeys(node, Set.of("element", "list", "value"));
                if (!DollValue.SCALARS.contains(element(node))) throw located("value_type", node.id(), "");
            }
            case LENGTH -> {
                requireKeys(node, Set.of("element", "list"));
                if (!DollValue.SCALARS.contains(element(node))) throw located("value_type", node.id(), "");
            }
            case GET -> {
                requireKeys(node, Set.of("element", "list", "index"));
                if (!DollValue.SCALARS.contains(element(node))) throw located("value_type", node.id(), "");
            }
            case DollVariables.READ -> requireKeys(node, Set.of("ref"));
            case "start" -> requireKeys(node, Set.of());
            case "end" -> {
                for (var key : node.values().keySet()) if (!endInputs.containsKey(key))
                    throw located("graph_fields", node.id(), key);
            }
            case DollSubroutines.CALL -> { if (!calls.containsKey(node.id())) throw located("call_ref", node.id(), ""); }
            case "move" -> requireKeys(node, Set.of("target"));
            case DollVariables.DECLARE -> { }
            default -> throw located("kind_unavailable", node.id(), "");
        }
    }

    private static void requireKeys(DollTaskGraph.Node node, Set<String> allowed) {
        for (var key : node.values().keySet()) if (!allowed.contains(key))
            throw located("graph_fields", node.id(), key);
    }

    private static String string(DollTaskGraph.Node node, String key) {
        var value = node.values().get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString() : "";
    }

    private static String element(DollTaskGraph.Node node) {
        return string(node, "element");
    }

    private void connect(DollTaskGraph.Edge edge) {
        var from = byId.get(edge.from());
        var to = byId.get(edge.to());
        if (from == null || to == null) throw located("graph_port", edge.id(), "");
        String output = outputType(from, edge.output());
        String input = inputType(to, edge.input());
        if (output.isEmpty() || input.isEmpty() || !output.equals(input) || !edge.type().equals(output))
            throw located("graph_port", edge.id(), "");
        var wire = new Wire(edge.from(), edge.output(), edge.to(), edge.input());
        if (wires.putIfAbsent(edge.to() + ":" + edge.input(), wire) != null)
            throw located("graph_duplicate", edge.id(), "");
    }

    private void checkManual(DollTaskGraph.Node node, boolean publish) {
        for (var key : manualKeys(node)) {
            if (wires.containsKey(node.id() + ":" + key)) continue;
            if (node.kind().equals("move")) {
                checkTarget(node, publish);
                continue;
            }
            var type = inputType(node, key);
            if (type.isEmpty()) continue;
            var value = node.values().get(key);
            if (value == null) {
                if (publish) throw located("variable_empty", node.id(), key);
                continue;
            }
            try {
                var parsed = DollValue.read(type, value, live, dimensions);
                if (node.kind().equals(DollSensors.CHESTS)) {
                    if (parsed instanceof DollValue.Position p) p.target();
                    else DollSensors.positive(parsed, key);
                }
            }
            catch (IllegalArgumentException error) { throw relocate(error, node.id()); }
        }
        if (node.kind().equals(LIST)) {
            var items = node.values().getAsJsonArray("items");
            for (var raw : items) {
                var entry = raw.getAsJsonObject();
                String id = entry.get("id").getAsString();
                if (wires.containsKey(node.id() + ":item:" + id)) continue;
                var value = entry.get("value");
                if (value == null) {
                    if (publish) throw located("variable_empty", node.id(), id);
                    continue;
                }
                try { DollValue.read(element(node), value, false, dimensions); }
                catch (IllegalArgumentException error) { throw relocate(error, node.id()); }
            }
        }
        if (node.kind().equals(POSITION) && node.values().has("base") && !wires.containsKey(node.id() + ":base")) {
            try { DollValue.read("position", node.values().get("base"), live, dimensions); }
            catch (IllegalArgumentException error) { throw relocate(error, node.id()); }
        }
    }

    private void checkTarget(DollTaskGraph.Node node, boolean publish) {
        var target = node.values().get("target");
        if (!(target instanceof JsonObject address)) {
            if (publish) throw located("target_format", node.id(), "");
            return;
        }
        try {
            var parsed = DollWorldTarget.read(address);
            if (live && !dimensions.test(parsed.dimension())) throw located("target_dimension", node.id(), "");
        } catch (IllegalArgumentException error) {
            if (error.getMessage() != null && error.getMessage().startsWith("target_")) throw located(error.getMessage(), node.id(), "");
            throw located("target_format", node.id(), "");
        }
    }

    private List<String> manualKeys(DollTaskGraph.Node node) {
        return switch (node.kind()) {
            case SET, NOT -> List.of("value");
            case DollFlow.CONDITION -> List.of("test");
            case ARITHMETIC, CONCAT, COMPARE, AND, OR -> List.of("a", "b");
            case POSITION -> List.of("x", "y", "z");
            case SPLIT_POSITION, SPLIT_ITEM -> List.of("value");
            case ITEM -> List.of("type", "count");
            case APPEND -> List.of("list", "value");
            case LENGTH -> List.of("list");
            case GET -> List.of("list", "index");
            case DollSensors.COUNT -> List.of("type");
            case DollSensors.CHESTS -> node.values().has("center") ? List.of("center", "radius", "limit") : List.of("radius", "limit");
            case DollSubroutines.CALL -> List.copyOf(calls.get(node.id()).inputTypes().keySet());
            case "end" -> endInputs.isEmpty() ? List.of() : List.copyOf(endInputs.keySet());
            case "move" -> List.of("target");
            default -> List.of();
        };
    }

    private void checkCycles() {
        Set<String> done = new HashSet<>(), active = new HashSet<>();
        for (var node : byId.values()) if (cycle(node.id(), done, active)) throw located("graph_cycle", node.id(), "");
    }

    private boolean cycle(String id, Set<String> done, Set<String> active) {
        if (active.contains(id)) return true;
        if (!done.add(id)) return false;
        active.add(id);
        for (var wire : wires.values()) if (wire.from.equals(id) && cycle(wire.to, done, active)) return true;
        active.remove(id);
        return false;
    }

    /** The declared type of an output key, or empty when the port does not exist. */
    public String outputType(DollTaskGraph.Node node, String key) {
        return switch (node.kind()) {
            case DollVariables.READ -> {
                var d = variables.declaration(reference(node));
                yield d != null && key.equals("value") ? d.type() : "";
            }
            case ARITHMETIC -> key.equals("value") ? "number" : "";
            case COMPARE, AND, OR, NOT -> key.equals("value") ? "boolean" : "";
            case CONCAT -> key.equals("value") ? "string" : "";
            case POSITION -> key.equals("value") ? "position" : "";
            case SPLIT_POSITION -> switch (key) {
                case "x", "y", "z" -> "number";
                case "base" -> "position";
                default -> "";
            };
            case ITEM -> key.equals("value") ? "item" : "";
            case SPLIT_ITEM -> switch (key) {
                case "type" -> "item_type";
                case "count" -> "number";
                default -> "";
            };
            case LIST, APPEND -> key.equals("value") ? listType(node) : "";
            case LENGTH -> key.equals("value") ? "number" : "";
            case GET -> key.equals("value") ? element(node) : "";
            case DollSubroutines.CALL -> calls.get(node.id()).outputType(key);
            case "start" -> startOutputs.getOrDefault(key, "");
            case "end" -> "";
            default -> key.equals("value") ? DollSensors.output(node.kind()) : "";
        };
    }

    /** The declared type of an input key, or empty when the port does not exist. */
    public String inputType(DollTaskGraph.Node node, String key) {
        return switch (node.kind()) {
            case SET -> {
                if (!key.equals("value")) yield "";
                var d = variables.declaration(reference(node));
                yield d == null ? "" : d.type();
            }
            case "move" -> key.equals("target") ? "position" : "";
            case ARITHMETIC -> key.equals("a") || key.equals("b") ? "number" : "";
            case COMPARE -> key.equals("a") || key.equals("b") ? string(node, "type") : "";
            case AND, OR -> key.equals("a") || key.equals("b") ? "boolean" : "";
            case NOT -> key.equals("value") ? "boolean" : "";
            case DollFlow.CONDITION -> key.equals("test") ? "boolean" : "";
            case CONCAT -> key.equals("a") || key.equals("b") ? "string" : "";
            case POSITION -> key.equals("x") || key.equals("y") || key.equals("z") ? "number"
                    : key.equals("base") ? "position" : "";
            case SPLIT_POSITION -> key.equals("value") ? "position" : "";
            case ITEM -> key.equals("type") ? "item_type" : key.equals("count") ? "number" : "";
            case SPLIT_ITEM -> key.equals("value") ? "item" : "";
            case LIST -> key.startsWith("item:") && rows(node.id()).contains(key.substring(5)) ? element(node) : "";
            case APPEND -> key.equals("list") ? listType(node) : key.equals("value") ? element(node) : "";
            case LENGTH -> key.equals("list") ? listType(node) : "";
            case GET -> key.equals("list") ? listType(node) : key.equals("index") ? "number" : "";
            case DollSubroutines.CALL -> calls.get(node.id()).inputType(key);
            case "start" -> "";
            case "end" -> endInputs.getOrDefault(key, "");
            default -> DollSensors.input(node.kind(), key);
        };
    }

    public List<String> rows(String nodeId) { return rows.getOrDefault(nodeId, List.of()); }

    private static String listType(DollTaskGraph.Node node) {
        return "list<" + element(node) + ">";
    }

    public List<Step> steps() { return steps; }
    List<Step> route(Map<String, Boolean> choices) {
        return choices.isEmpty() ? steps : flow.route(choices).stream().map(work::get).toList();
    }

    /** Package-private evaluation entry used by tests and the editor preview. */
    DollValue outputAt(String node, String key, Map<String, DollValue> vars) {
        return new Eval(vars, DollSensors.OFFLINE).output(node, key);
    }

    public Map<String, DollValue> initial(Map<String, DollValue> overrides) {
        var result = new LinkedHashMap<String, DollValue>();
        for (var d : variables.declarations()) {
            var value = overrides.containsKey(d.id()) ? overrides.get(d.id()) : d.initial();
            if (value != null) result.put(d.id(), value);
        }
        return result;
    }

    public DollValue value(Step step, Map<String, DollValue> vars) {
        return value(step, vars, DollSensors.OFFLINE);
    }

    DollValue value(Step step, Map<String, DollValue> vars, DollSensors.Resolver resolver) {
        return value(step, Context.of(vars), resolver);
    }

    public DollValue value(Step step, Context context, DollSensors.Resolver resolver) {
        if (!step.assignment() || step.ref() == null) throw new IllegalArgumentException("graph_port:" + step.node());
        var node = byId.get(step.node());
        DollValue value;
        try { value = new Eval(context, resolver).input(node, "value"); }
        catch (IllegalArgumentException error) { throw relocateTo(error, step.node()); }
        checkState(context.vars(), step.ref(), value, step.node());
        return value;
    }

    public DollValue callInput(String node, String key, Context context, DollSensors.Resolver resolver) {
        try { return new Eval(context, resolver).input(byId.get(node), key); }
        catch (IllegalArgumentException error) { throw relocateTo(error, node); }
    }

    public boolean callCondition(String node, Context context, DollSensors.Resolver resolver) {
        try { return new Eval(context, resolver).bool(byId.get(node), "condition"); }
        catch (IllegalArgumentException error) { throw relocateTo(error, node); }
    }

    public DollValue endValue(String node, String key, Context context, DollSensors.Resolver resolver) {
        try { return new Eval(context, resolver).input(byId.get(node), key); }
        catch (IllegalArgumentException error) { throw relocateTo(error, node); }
    }

    public DollValue startOutput(String node, String key, Context context) {
        return new Eval(context, DollSensors.OFFLINE).output(node, key);
    }

    public record Decision(int step, String node, boolean result, String comparison, List<String> shortCircuits) {
        public JsonObject json() {
            var data = new JsonObject();
            data.addProperty("step", step); data.addProperty("node", node); data.addProperty("result", result);
            data.addProperty("exit", result ? "yes" : "no"); data.addProperty("comparison", comparison);
            var skipped = new JsonArray(); shortCircuits.forEach(skipped::add); data.add("shortCircuits", skipped);
            return data;
        }
    }

    Decision decide(int index, Step step, Map<String, DollValue> vars, DollSensors.Resolver resolver) {
        return decide(index, step, Context.of(vars), resolver);
    }

    Decision decide(int index, Step step, Context context, DollSensors.Resolver resolver) {
        var eval = new Eval(context, resolver);
        try {
            boolean result = eval.bool(byId.get(step.node()), "test");
            // Only a direct comparison describes the decision. A nested comparison may be inverted or combined.
            var input = wires.get(step.node() + ":test");
            var comparison = input != null && input.from().equals(eval.comparedNode) ? eval.comparison : "";
            return new Decision(index, step.node(), result, comparison, List.copyOf(eval.shortCircuits));
        } catch (IllegalArgumentException error) { throw relocateTo(error, step.node()); }
    }

    public DollWorldTarget target(Step step, Map<String, DollValue> vars) {
        return target(step, vars, DollSensors.OFFLINE);
    }

    /** Resolve direct sensor wires in a historical view using only that occurrence's recorded outputs. */
    public DollWorldTarget recordedTarget(Step step, Map<String, DollValue> vars, Map<String, DollValue> readings) {
        return target(step, Context.of(vars), (node, input) -> {
            var value = readings.get(node.id());
            if (value == null) throw located("sensor_pending", node.id(), "");
            return value;
        });
    }

    DollWorldTarget target(Step step, Map<String, DollValue> vars, DollSensors.Resolver resolver) {
        return target(step, Context.of(vars), resolver);
    }

    public DollWorldTarget target(Step step, Context context, DollSensors.Resolver resolver) {
        if (step.assignment() || flow.condition(step.node()) || calls.containsKey(step.node())
                || byId.get(step.node()).kind().equals("end") || byId.get(step.node()).kind().equals("start"))
            throw new IllegalArgumentException("graph_port:" + step.node());
        var node = byId.get(step.node());
        DollValue value;
        try { value = new Eval(context, resolver).input(node, "target"); }
        catch (IllegalArgumentException error) { throw relocateTo(error, step.node()); }
        if (!(value instanceof DollValue.Position position)) throw located("target_format", step.node(), "");
        try { return position.target(); }
        catch (IllegalArgumentException error) { throw relocate(error, step.node()); }
    }

    /** Reports a failure at the consuming work step while keeping the upstream card in the detail. */
    private static IllegalArgumentException relocateTo(IllegalArgumentException error, String step) {
        String message = error.getMessage() == null ? "graph_format" : error.getMessage();
        String[] parts = message.split(":", 3);
        if (parts.length > 1 && parts[1].equals(step)) return error;
        String upstream = parts.length > 1 ? parts[1] : "";
        String detail = parts.length > 2 ? ":" + parts[2] : "";
        return new IllegalArgumentException(parts[0] + ":" + step + (upstream.isEmpty() ? "" : ":" + upstream) + detail);
    }

    public List<Preview> preview(Map<String, DollValue> overrides) {
        var vars = new LinkedHashMap<>(initial(overrides));
        var result = new ArrayList<Preview>();
        var choices = new HashMap<String, Boolean>();
        var route = route(choices);
        for (int index = 0; index < route.size(); index++) {
            var step = route.get(index);
            if (calls.containsKey(step.node())) {
                result.add(new Preview(index + 1, step.node(), null, null, null));
                var spec = calls.get(step.node());
                if (pending(step) || !spec.outputTypes().isEmpty()) break;
                continue;
            }
            if (flow.condition(step.node())) {
                result.add(new Preview(index + 1, step.node(), null, null, null));
                if (pending(step)) break;
                choices.put(step.node(), decide(index + 1, step, vars, DollSensors.OFFLINE).result());
                route = route(choices);
                continue;
            }
            if (pending(step)) {
                var before = step.assignment() ? vars.remove(step.ref()) : null;
                result.add(new Preview(index + 1, step.node(), before, null, null));
                continue;
            }
            if (step.assignment()) {
                var before = vars.get(step.ref());
                var after = value(step, vars);
                result.add(new Preview(index + 1, step.node(), before, after, null));
                vars.put(step.ref(), after);
            } else {
                result.add(new Preview(index + 1, step.node(), null, null, target(step, vars)));
            }
        }
        return List.copyOf(result);
    }

    public List<DollTaskGraph.Move> movement(Map<String, DollValue> overrides) {
        return preview(overrides).stream().filter(p -> p.target() != null)
                .map(p -> new DollTaskGraph.Move(p.node(), p.target())).toList();
    }

    /** Assignment results must stay inside the runtime frame budget before they are committed. */
    public static void checkState(Map<String, DollValue> vars, String ref, DollValue value, String node) {
        var next = new LinkedHashMap<>(vars);
        next.put(ref, value);
        if (DollTaskGraph.bytes(DollVariables.encodeValues(next)) > MAX_STATE_BYTES)
            throw located("value_limit", node, "");
    }

    private final class Eval {
        private final Map<String, DollValue> vars;
        private final Context context;
        private final DollSensors.Resolver resolver;
        private final Map<String, Map<String, DollValue>> memo = new HashMap<>();
        private final Set<String> active = new HashSet<>();
        private final List<String> shortCircuits = new ArrayList<>();
        private String comparedNode = "", comparison = "";
        private int visits;

        Eval(Map<String, DollValue> vars, DollSensors.Resolver resolver) { this(Context.of(vars), resolver); }
        Eval(Context context, DollSensors.Resolver resolver) {
            this.context = context; this.vars = context.vars(); this.resolver = resolver;
        }

        DollValue output(String nodeId, String key) {
            var values = outputs(nodeId);
            var value = values.get(key);
            if (value == null) throw located("graph_port", nodeId, key);
            return value;
        }

        DollValue input(DollTaskGraph.Node node, String key) {
            var wire = wires.get(node.id() + ":" + key);
            if (wire != null) return output(wire.from, wire.output);
            var type = inputType(node, key);
            var raw = node.values().get(key);
            if (key.startsWith("item:") && node.kind().equals(LIST)) {
                String id = key.substring(5);
                raw = null;
                for (var entry : node.values().getAsJsonArray("items"))
                    if (id.equals(entry.getAsJsonObject().get("id").getAsString())) {
                        raw = entry.getAsJsonObject().get("value");
                        break;
                    }
            }
            if (raw == null || type.isEmpty()) throw located("variable_empty", node.id(), key);
            try { return DollValue.read(type, raw, false, dimensions); }
            catch (IllegalArgumentException error) { throw relocate(error, node.id()); }
        }

        Map<String, DollValue> outputs(String nodeId) {
            var cached = memo.get(nodeId);
            if (cached != null) return cached;
            if (++visits > MAX_VISITS || active.size() >= MAX_DEPTH) throw located("expr_limit", nodeId, "");
            var node = byId.get(nodeId);
            if (node == null) throw located("graph_port", nodeId, "");
            if (!active.add(nodeId)) throw located("graph_cycle", nodeId, "");
            try {
                var result = compute(node);
                memo.put(nodeId, result);
                return result;
            } finally { active.remove(nodeId); }
        }

        private Map<String, DollValue> compute(DollTaskGraph.Node node) {
            var result = new LinkedHashMap<String, DollValue>();
            switch (node.kind()) {
                case DollSensors.SELF, DollSensors.WORKSHOP, DollSensors.BAG, DollSensors.COUNT, DollSensors.CHESTS ->
                    result.put("value", resolver.read(node, key -> key.equals("center") && !node.values().has(key)
                            && !wires.containsKey(node.id() + ":center") ? null : input(node, key)));
                case DollVariables.READ -> {
                    var d = variables.declaration(reference(node));
                    if (d == null) throw located("variable_ref", node.id(), "");
                    var value = vars.get(d.id());
                    if (value == null) throw located("variable_empty", node.id(), "");
                    result.put("value", value);
                }
                case "start" -> {
                    for (var key : startOutputs.keySet()) {
                        if (key.equals("index")) {
                            if (context.index() < 1) throw located("variable_empty", node.id(), key);
                            result.put(key, new DollValue.Numeric(BigDecimal.valueOf(context.index())));
                        } else {
                            var value = context.inputs().get(key);
                            if (value == null) throw located("variable_empty", node.id(), key);
                            result.put(key, value);
                        }
                    }
                }
                case "end" -> { }
                case DollSubroutines.CALL -> {
                    var values = context.calls().get(node.id());
                    if (values == null) throw located("variable_empty", node.id(), "");
                    for (var entry : values.entrySet()) result.put(entry.getKey(), entry.getValue());
                }
                case ARITHMETIC -> result.put("value", arithmetic(node));
                case COMPARE -> result.put("value", compare(node));
                case AND, OR -> {
                    boolean left = bool(node, "a");
                    boolean skip = left == node.kind().equals(OR);
                    if (skip) shortCircuits.add(node.id());
                    result.put("value", new DollValue.Bool(skip ? left : bool(node, "b")));
                }
                case NOT -> result.put("value", new DollValue.Bool(!bool(node, "value")));
                case CONCAT -> {
                    String a = text(node, "a"), b = text(node, "b");
                    try { result.put("value", new DollValue.Text(a + b)); }
                    catch (IllegalArgumentException error) { throw located("value_text", node.id(), ""); }
                }
                case POSITION -> result.put("value", position(node));
                case SPLIT_POSITION -> {
                    var position = positionValue(node, "value");
                    result.put("x", position.x()); result.put("y", position.y()); result.put("z", position.z());
                    result.put("base", position);
                }
                case ITEM -> {
                    var type = input(node, "type");
                    if (!(type instanceof DollValue.ItemType item)) throw located("value_item", node.id(), "");
                    var count = number(node, "count");
                    try { result.put("value", new DollValue.Demand(item, count.number().intValueExact())); }
                    catch (ArithmeticException | IllegalArgumentException error) { throw located("value_count", node.id(), ""); }
                }
                case SPLIT_ITEM -> {
                    var item = input(node, "value");
                    if (!(item instanceof DollValue.Demand demand)) throw located("value_type", node.id(), "");
                    result.put("type", demand.item());
                    result.put("count", new DollValue.Numeric(BigDecimal.valueOf(demand.count())));
                }
                case LIST -> {
                    var items = new ArrayList<DollValue>();
                    for (var row : rows(node.id())) items.add(input(node, "item:" + row));
                    try { result.put("value", new DollValue.Sequence(element(node), items)); }
                    catch (IllegalArgumentException error) { throw relocate(error, node.id()); }
                }
                case APPEND -> {
                    var list = sequence(node, "list");
                    var value = input(node, "value");
                    var items = new ArrayList<>(list.items());
                    if (items.size() >= DollValue.MAX_ITEMS) throw located("value_list", node.id(), "");
                    items.add(value);
                    try { result.put("value", new DollValue.Sequence(element(node), items)); }
                    catch (IllegalArgumentException error) { throw relocate(error, node.id()); }
                }
                case LENGTH -> result.put("value", new DollValue.Numeric(BigDecimal.valueOf(sequence(node, "list").items().size())));
                case GET -> {
                    var list = sequence(node, "list");
                    var index = number(node, "index");
                    int position;
                    try { position = index.number().intValueExact(); }
                    catch (ArithmeticException error) { throw located("expr_index", node.id(), index.number().toPlainString() + ":" + list.items().size()); }
                    if (position < 1 || position > list.items().size())
                        throw located("expr_index", node.id(), position + ":" + list.items().size());
                    result.put("value", list.items().get(position - 1));
                }
                default -> throw located("kind_unavailable", node.id(), "");
            }
            return result;
        }

        private boolean bool(DollTaskGraph.Node node, String key) {
            if (input(node, key) instanceof DollValue.Bool flag) return flag.value();
            throw located("value_type", node.id(), key);
        }

        private DollValue.Bool compare(DollTaskGraph.Node node) {
            var a = input(node, "a");
            var b = input(node, "b");
            String op = string(node, "op");
            if (a instanceof DollValue.Numeric left && b instanceof DollValue.Numeric right) {
                comparedNode = node.id();
                comparison = left.number() + " " + List.of("=", "≠", ">", "<", "≥", "≤").get(COMPARISONS.indexOf(op)) + " " + right.number();
            }
            // Numeric normalizes decimal scale, including inside positions and sequences.
            if (op.equals("eq") || op.equals("ne")) return new DollValue.Bool(a.equals(b) == op.equals("eq"));
            int order = ((DollValue.Numeric) a).number().compareTo(((DollValue.Numeric) b).number());
            return new DollValue.Bool(switch (op) {
                case "gt" -> order > 0;
                case "lt" -> order < 0;
                case "ge" -> order >= 0;
                case "le" -> order <= 0;
                default -> throw located("graph_fields", node.id(), "op");
            });
        }

        private DollValue arithmetic(DollTaskGraph.Node node) {
            var a = number(node, "a").number();
            var b = number(node, "b").number();
            try {
                return new DollValue.Numeric(switch (string(node, "op")) {
                    case "add" -> a.add(b);
                    case "sub" -> a.subtract(b);
                    case "mul" -> a.multiply(b);
                    case "div" -> {
                        if (b.signum() == 0) throw located("expr_divide_by_zero", node.id(), "");
                        yield a.divide(b, DIVISION);
                    }
                    default -> throw located("graph_fields", node.id(), "op");
                });
            } catch (ArithmeticException error) { throw located("expr_overflow", node.id(), ""); }
            catch (IllegalArgumentException error) {
                if (error.getMessage() != null && error.getMessage().startsWith("expr_")) throw error;
                throw located("expr_overflow", node.id(), "");
            }
        }

        private DollValue position(DollTaskGraph.Node node) {
            var x = number(node, "x");
            var y = number(node, "y");
            var z = number(node, "z");
            var connected = wires.containsKey(node.id() + ":base");
            var manual = node.values().get("base");
            DollValue base = connected || manual != null ? input(node, "base") : null;
            ResourceLocation dimension;
            if (base instanceof DollValue.Position position) dimension = position.dimension();
            else {
                dimension = ResourceLocation.tryParse(string(node, "dimension"));
                if (dimension == null) throw located("target_dimension", node.id(), "");
            }
            return new DollValue.Position(dimension, x, y, z);
        }

        private DollValue.Position positionValue(DollTaskGraph.Node node, String key) {
            var value = input(node, key);
            if (!(value instanceof DollValue.Position position)) throw located("value_type", node.id(), "");
            return position;
        }

        private DollValue.Sequence sequence(DollTaskGraph.Node node, String key) {
            var value = input(node, key);
            if (!(value instanceof DollValue.Sequence list)) throw located("value_type", node.id(), "");
            return list;
        }

        private DollValue.Numeric number(DollTaskGraph.Node node, String key) {
            var value = input(node, key);
            if (!(value instanceof DollValue.Numeric numeric)) throw located("value_type", node.id(), "");
            return numeric;
        }

        private String text(DollTaskGraph.Node node, String key) {
            var value = input(node, key);
            if (!(value instanceof DollValue.Text text)) throw located("value_type", node.id(), "");
            return text.text();
        }
    }

    private static IllegalArgumentException located(String code, String node, String detail) {
        return new IllegalArgumentException(code + ":" + node + (detail == null || detail.isEmpty() ? "" : ":" + detail));
    }

    private static IllegalArgumentException relocate(IllegalArgumentException error, String node) {
        String message = error.getMessage() == null ? "graph_format" : error.getMessage();
        String[] parts = message.split(":", 3);
        return new IllegalArgumentException(parts[0] + ":" + node + (parts.length > 1 ? ":" + parts[1]
                + (parts.length > 2 ? ":" + parts[2] : "") : ""));
    }
}
