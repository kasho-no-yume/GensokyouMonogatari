package com.bitsson.gensokyou.ritual.doll;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** One invocation with a bounded, resumable call stack. Only the control revision changes on user commands. */
final class DollExecution {
    enum Status {
        QUEUED, WAITING_POWER, RUNNING, WAITING_QUOTA, WAITING_READING, LOADING, BACKOFF, TIMEOUT, PAUSED, FAILED,
        COMPLETED, STOPPED, INTERRUPTED;

        boolean terminal() { return this == COMPLETED || this == STOPPED || this == INTERRUPTED; }
        boolean pausable() { return !terminal() && this != PAUSED && this != FAILED && this != TIMEOUT; }
    }

    /** No work started, a value or target is prepared, or a charged move is in flight. */
    static final int IDLE = 0, PREPARED = 1, MOVING = 2;
    static final int ENTERED = 0, CONTINUED = 1, FINISHED = 2;

    static final class Frame {
        String def = "", call = "", mode = "root";
        long occurrence;
        int limit = 1, iteration = 1, total = 1, step;
        boolean boundary, returnsDone;
        List<DollOperations.Step> steps = List.of();
        List<DollOperations.Decision> decisions = new ArrayList<>();
        Map<String, Boolean> choices = new LinkedHashMap<>();
        Map<String, DollValue> locals = new LinkedHashMap<>();
        Map<String, Map<String, DollValue>> calls = new LinkedHashMap<>();
        List<DollValue> items = new ArrayList<>();
        Map<String, DollValue> frozen = new LinkedHashMap<>();
        Map<String, DollValue> startInputs = new LinkedHashMap<>();
        Map<String, List<DollValue>> returns = new LinkedHashMap<>();
    }

    final UUID id, task, dispatcher;
    final int version;
    final String graph, inputs;
    final DollTaskGraph document;
    // The active frame mirrors these fields; suspended parents live on the stack.
    List<DollOperations.Step> steps;
    final List<DollOperations.Decision> decisions = new ArrayList<>();
    private final Map<String, Boolean> choices = new LinkedHashMap<>();
    final Map<String, DollValue> initial;
    final boolean shift;
    Status status = Status.QUEUED;
    UUID doll;
    long revision, spent, rounds, order;
    int step, reserved, loadingTicks, retries, delay, attempt = 1;
    boolean paid;
    int phase;
    String reason = "";
    Map<String, DollValue> vars;
    @Nullable DollWorldTarget locked;
    @Nullable DollValue pending;
    final List<DollOperations.Observation> observations = new ArrayList<>();
    final DollReadings readings = new DollReadings();

    private Map<String, DollValue> taskVars = new LinkedHashMap<>();
    private String frameDef = "", frameCall = "", frameMode = "root";
    private long frameOccurrence, nextOccurrence;
    private int frameLimit = 1, frameIteration = 1, frameTotal = 1;
    private boolean frameBoundary, frameReturnsDone;
    private List<DollValue> frameItems = new ArrayList<>();
    private Map<String, DollValue> frameFrozen = new LinkedHashMap<>();
    private Map<String, DollValue> frameStartInputs = new LinkedHashMap<>();
    private Map<String, List<DollValue>> frameReturns = new LinkedHashMap<>();
    private Map<String, Map<String, DollValue>> frameCalls = new LinkedHashMap<>();
    private Map<String, DollValue> frameLocals = new LinkedHashMap<>();
    private final List<Frame> stack = new ArrayList<>();
    private final List<JsonObject> callLog = new ArrayList<>();
    private transient DollOperations evalProgram;
    private transient String evalCallNode = "", evalPhase = "";
    private transient String queryScopeOverride;

    DollExecution(UUID id, UUID task, UUID dispatcher, int version, String graph) {
        this(id, task, dispatcher, version, graph, "", false);
    }

    DollExecution(UUID id, UUID task, UUID dispatcher, int version, String graph, String inputs, boolean restoring) {
        this.id = id;
        this.task = task;
        this.dispatcher = dispatcher;
        this.version = version;
        this.graph = graph;
        this.inputs = inputs;
        this.document = restoring ? DollTaskGraph.stored(graph, true) : DollTaskGraph.read(graph, true, dim -> true);
        var changes = inputs.isEmpty() ? Map.<String, DollValue>of() : document.variables().overrides(inputs, !restoring);
        if (inputs.isEmpty() && !document.variables().parameters().isEmpty())
            throw new IllegalArgumentException("input_format");
        this.initial = document.initial(changes);
        this.taskVars = new LinkedHashMap<>(initial);
        this.vars = taskVars;
        this.steps = document.steps();
        this.shift = document.mode().equals("shift");
        if (DollTaskGraph.bytes(DollVariables.encodeValues(initial)) > DollOperations.MAX_STATE_BYTES)
            throw new IllegalArgumentException("value_limit");
    }

    DollTaskGraph.Subgraph activeGraph() {
        return frameDef.isEmpty() ? document.root() : document.subroutine(frameDef);
    }
    DollOperations activeProgram() { return activeGraph().program(); }
    DollVariables activeVariables() { return activeGraph().variables(); }
    boolean rootFrame() { return frameDef.isEmpty(); }
    boolean hasCallStack() { return !stack.isEmpty() || !frameDef.isEmpty(); }
    int depth() { return stack.size() + (frameDef.isEmpty() ? 0 : 1); }

    String currentNode() { return steps.get(step).node(); }
    boolean assignment() { return steps.get(step).assignment(); }
    boolean condition() { return activeProgram() != null && activeProgram().flow().condition(currentNode()); }
    boolean call() { return activeProgram() != null && activeProgram().isCall(currentNode()); }
    boolean boundary() { return frameBoundary; }
    String callDefinition() { return frameDef; }
    String callMode() { return frameMode; }
    int callIteration() { return frameIteration; }
    int callTotal() { return frameTotal; }
    int callLimit() { return frameLimit; }
    long callOccurrence() { return frameOccurrence; }
    int callDepth() { return depth(); }
    DollTaskGraph.Node activeNode(String id) {
        var graph = activeGraph();
        return graph.nodes().stream().filter(node -> node.id().equals(id)).findFirst().orElse(null);
    }
    int total() {
        if (!document.operations()) return steps.size();
        if (!document.hasSubroutines() && frameDef.isEmpty())
            return document.conditional() ? document.program().flow().bound(choices, id -> 1) : steps.size();
        return activeProgram().flow().bound(choices, id -> 1);
    }

    private DollOperations.Context context() {
        return new DollOperations.Context(vars, frameDef.isEmpty() ? Map.of() : frameStartInputs,
                frameDef.isEmpty() ? 0 : frameIteration, frameCalls);
    }

    private void rebuildVars() {
        if (frameLocals.isEmpty()) vars = taskVars;
        else {
            var merged = new LinkedHashMap<>(taskVars);
            merged.putAll(frameLocals);
            vars = merged;
        }
    }

    private Map<String, DollValue> varsFor(Frame frame) {
        if (frame.locals.isEmpty()) return taskVars;
        var merged = new LinkedHashMap<>(taskVars);
        merged.putAll(frame.locals);
        return merged;
    }

    private Frame captureActive() {
        var frame = new Frame();
        frame.def = frameDef; frame.call = frameCall; frame.mode = frameMode; frame.occurrence = frameOccurrence;
        frame.limit = frameLimit; frame.iteration = frameIteration; frame.total = frameTotal; frame.step = step;
        frame.boundary = frameBoundary; frame.returnsDone = frameReturnsDone;
        frame.steps = List.copyOf(steps); frame.decisions = new ArrayList<>(decisions);
        frame.choices = new LinkedHashMap<>(choices); frame.locals = new LinkedHashMap<>(frameLocals);
        frame.calls = copyCalls(frameCalls); frame.items = new ArrayList<>(frameItems);
        frame.frozen = new LinkedHashMap<>(frameFrozen);
        frame.startInputs = new LinkedHashMap<>(frameStartInputs);
        frame.returns = copyReturns(frameReturns);
        return frame;
    }

    private void loadFrame(Frame frame) {
        frameDef = frame.def; frameCall = frame.call; frameMode = frame.mode; frameOccurrence = frame.occurrence;
        frameLimit = frame.limit; frameIteration = frame.iteration; frameTotal = frame.total; step = frame.step;
        frameBoundary = frame.boundary; frameReturnsDone = frame.returnsDone;
        steps = frame.steps;
        decisions.clear(); decisions.addAll(frame.decisions);
        choices.clear(); choices.putAll(frame.choices);
        frameLocals = new LinkedHashMap<>(frame.locals);
        frameCalls = copyCalls(frame.calls);
        frameItems = new ArrayList<>(frame.items);
        frameFrozen = new LinkedHashMap<>(frame.frozen);
        frameStartInputs = new LinkedHashMap<>(frame.startInputs);
        frameReturns = copyReturns(frame.returns);
        paid = false; locked = null; pending = null; phase = IDLE;
        rebuildVars();
    }

    private static Map<String, Map<String, DollValue>> copyCalls(Map<String, Map<String, DollValue>> source) {
        var result = new LinkedHashMap<String, Map<String, DollValue>>();
        source.forEach((key, value) -> result.put(key, new LinkedHashMap<>(value)));
        return result;
    }
    private static Map<String, List<DollValue>> copyReturns(Map<String, List<DollValue>> source) {
        var result = new LinkedHashMap<String, List<DollValue>>();
        source.forEach((key, value) -> result.put(key, new ArrayList<>(value)));
        return result;
    }

    private String activeScope() {
        if (frameDef.isEmpty()) return "s" + step;
        return "f" + frameOccurrence + "." + frameIteration + ".s" + step;
    }

    String readingScope() {
        return queryScopeOverride != null ? queryScopeOverride : activeScope();
    }

    int queryBound(String sensor) {
        try {
            if (evalProgram != null) {
                if (evalPhase.equals("condition"))
                    return evalProgram.conditionQueries(evalCallNode).getOrDefault(sensor, 0);
                return evalProgram.queries(evalCallNode).getOrDefault(sensor, 0);
            }
            return activeProgram().queries(currentNode()).getOrDefault(sensor, 0);
        } catch (RuntimeException invalid) { return 0; }
    }

    boolean hasNode(String id) {
        if (document.root().nodes().stream().anyMatch(node -> node.id().equals(id))) return true;
        for (var sub : document.subroutines().values())
            if (sub.nodes().stream().anyMatch(node -> node.id().equals(id))) return true;
        return false;
    }

    boolean hasNodeKind(String id, String kind) {
        if (document.root().nodes().stream().anyMatch(node -> node.id().equals(id) && node.kind().equals(kind))) return true;
        for (var sub : document.subroutines().values())
            if (sub.nodes().stream().anyMatch(node -> node.id().equals(id) && node.kind().equals(kind))) return true;
        return false;
    }

    int remainingPrice() {
        if (!document.operations()) return steps.size() - step - (paid ? 1 : 0);
        int remaining = activeLevelRemaining();
        for (int index = stack.size() - 1; index >= 0; index--) {
            var parent = stack.get(index);
            String thisParentDef = index == 0 ? "" : stack.get(index - 1).def;
            String childCall = index == stack.size() - 1 ? frameCall : stack.get(index + 1).call;
            remaining = levelRemaining(parent.def, parent.mode, parent.call, parent.occurrence, parent.limit,
                    parent.iteration, parent.total, parent.steps, parent.choices, parent.step, parent.boundary,
                    false, false, thisParentDef, childCall, remaining);
            if (remaining < 0) throw new IllegalArgumentException("expr_overflow");
        }
        return remaining;
    }

    private int activeLevelRemaining() {
        String parentDef = stack.isEmpty() ? "" : stack.get(stack.size() - 1).def;
        return levelRemaining(frameDef, frameMode, frameCall, frameOccurrence, frameLimit, frameIteration, frameTotal,
                steps, choices, step, frameBoundary, true, paid, parentDef, null, 0);
    }

    /**
     * Remaining reservation for one frame level. Ancestor levels replace their active call step with the child's
     * remaining work; each subroutine level adds its future iterations or condition checks.
     */
    private int levelRemaining(String def, String mode, String callNode, long occurrence, int limit, int iteration,
                               int total, List<DollOperations.Step> route, Map<String, Boolean> levelChoices,
                               int position, boolean boundary, boolean active, boolean paidActive, String parentDef,
                               @Nullable String childCallNode, int childRemaining) {
        var graph = def.isEmpty() ? document.root() : document.subroutine(def);
        var program = graph.program();
        if (program == null) return Math.max(0, route.size() - position - (paidActive ? 1 : 0));
        var weights = new HashMap<String, Integer>();
        String updateScope = active ? activeScope() : null;
        for (int index = 0; index < route.size(); index++) {
            String node = route.get(index).node();
            int cost;
            if (index < position) cost = 0;
            else if (index == position && active) {
                if (boundary) cost = 0;
                else if (program.isCall(node)) {
                    cost = program.nodeCost(node);
                    String scope = updateScope + ".c1";
                    for (var entry : program.queries(node).entrySet())
                        if (readings.getScope(updateScope, entry.getKey()) != null) cost -= entry.getValue();
                    for (var entry : program.conditionQueries(node).entrySet())
                        if (readings.getScope(scope, entry.getKey()) != null) cost -= entry.getValue();
                } else {
                    cost = program.nodeCost(node);
                    if (paidActive) cost -= 1;
                    for (var entry : program.queries(node).entrySet())
                        if (readings.getScope(updateScope, entry.getKey()) != null) cost -= entry.getValue();
                }
            } else if (index == position && !active && childCallNode != null && node.equals(childCallNode)) {
                cost = childRemaining;
            } else cost = program.nodeCost(node);
            weights.merge(node, Math.max(0, cost), Integer::sum);
        }
        int graphPart;
        try { graphPart = program.flow().bound(levelChoices, id -> weights.getOrDefault(id, 0)); }
        catch (IllegalArgumentException overflow) { throw new IllegalArgumentException("expr_overflow"); }
        if (def.isEmpty() || mode.equals("once") || mode.equals("root")) return graphPart;
        int nested = program.price();
        if (mode.equals(DollSubroutines.COUNT) || mode.equals(DollSubroutines.EACH)) {
            int future = Math.max(0, total - iteration);
            try { return Math.addExact(graphPart, Math.multiplyExact(future, Math.addExact(1, nested))); }
            catch (ArithmeticException overflow) { throw new IllegalArgumentException("expr_overflow"); }
        }
        if (mode.equals(DollSubroutines.WHILE)) {
            int futureChecks = Math.max(0, limit - iteration);
            if (futureChecks == 0) return graphPart;
            var parentGraph = parentDef.isEmpty() ? document.root() : document.subroutine(parentDef);
            var parentProgram = parentGraph.program();
            Map<String, Integer> cond = parentProgram == null ? Map.of() : parentProgram.conditionQueries(callNode);
            int condCost = cond.values().stream().reduce(0, Math::addExact);
            int partial = 0;
            if (boundary) {
                String scope = "f" + occurrence + ".c" + (iteration + 1);
                for (var entry : cond.entrySet())
                    if (readings.getScope(scope, entry.getKey()) != null) partial += entry.getValue();
            }
            int perCheck = Math.addExact(2, Math.addExact(nested, condCost));
            try { return Math.addExact(graphPart, Math.subtractExact(Math.multiplyExact(futureChecks, perCheck), partial)); }
            catch (ArithmeticException overflow) { throw new IllegalArgumentException("expr_overflow"); }
        }
        return graphPart;
    }

    /** The target of the current move, whether locked or still resolvable from this round's table. */
    @Nullable DollWorldTarget currentTarget() {
        if (locked != null) return locked;
        if (boundary() || assignment() || condition() || call()) return null;
        try {
            return document.operations() ? activeProgram().target(steps.get(step), context(), DollSensors.OFFLINE)
                    : document.targetAt(step, vars);
        } catch (RuntimeException unavailable) { return null; }
    }

    long targetChunk() {
        var target = locked != null ? locked : document.operations()
                ? activeProgram().target(steps.get(step), context(), DollSensors.OFFLINE)
                : document.targetAt(step, vars);
        return new ChunkPos(target.pos()).toLong();
    }

    /** The launch-value movement plan, kept for the phase-1 recovery checks and record display. */
    List<DollTaskGraph.Move> plan() { return document.movement(initial); }

    void prepare() { prepare(DollSensors.OFFLINE); }

    boolean decide(DollSensors.Resolver resolver) {
        var decision = activeProgram().decide(step + 1, steps.get(step), context(), resolver);
        charge();
        select(decision);
        return advanceStep();
    }

    private void select(DollOperations.Decision decision) {
        decisions.add(decision);
        choices.put(decision.node(), decision.result());
        steps = activeProgram().route(choices);
    }

    JsonArray decisionsJson() { return decisionsToJson(decisions); }
    private static JsonArray decisionsToJson(List<DollOperations.Decision> list) {
        var json = new JsonArray();
        list.forEach(d -> json.add(d.json()));
        return json;
    }

    void prepare(DollSensors.Resolver resolver) {
        if (phase != IDLE) return;
        if (assignment()) {
            pending = activeProgram().value(steps.get(step), context(), resolver);
            phase = PREPARED;
        } else {
            locked = document.operations() ? activeProgram().target(steps.get(step), context(), resolver)
                    : document.targetAt(step, vars);
            phase = PREPARED;
        }
    }

    /** Charge, commit the prepared value and advance. A pure assignment never owns a ticket. */
    boolean commitAssignment() {
        if (phase != PREPARED || !assignment() || pending == null) throw new IllegalStateException("Not prepared");
        var current = steps.get(step);
        charge();
        var declaration = activeVariables().declaration(current.ref());
        var before = vars.get(current.ref());
        if (declaration != null && declaration.local()) {
            var nextLocals = new LinkedHashMap<>(frameLocals);
            nextLocals.put(current.ref(), pending);
            var check = new LinkedHashMap<>(taskVars);
            check.putAll(nextLocals);
            if (DollTaskGraph.bytes(DollVariables.encodeValues(check)) > DollOperations.MAX_STATE_BYTES)
                throw new IllegalArgumentException("value_limit:" + current.node());
            frameLocals = nextLocals;
        } else {
            var next = new LinkedHashMap<>(vars);
            next.put(current.ref(), pending);
            if (DollTaskGraph.bytes(DollVariables.encodeValues(next)) > DollOperations.MAX_STATE_BYTES)
                throw new IllegalArgumentException("value_limit:" + current.node());
            taskVars.put(current.ref(), pending);
        }
        rebuildVars();
        if (observations.size() >= DollOperations.MAX_OBSERVATIONS) observations.removeFirst();
        observations.add(new DollOperations.Observation(step + 1, current.node(), current.ref(),
                declaration == null ? current.ref() : declaration.name(), before, pending));
        while (observations.size() > 1 && observationBytes() > 32 * 1024) observations.removeFirst();
        return advanceStep();
    }

    private int observationBytes() {
        var list = new JsonArray();
        observations.forEach(observation -> list.add(observation.json()));
        return list.toString().length();
    }

    void markMoving() { phase = MOVING; }

    /** Release the locked target and move to the next step or finish the active subroutine iteration. */
    boolean advanceStep() {
        paid = false; locked = null; pending = null; phase = IDLE;
        if (step + 1 < steps.size()) { step++; return true; }
        if (!frameDef.isEmpty()) {
            frameBoundary = true;
            frameReturnsDone = false;
            return true;
        }
        return false;
    }

    /** Start, enter or finish a call card at the current parent step. */
    int stepCall(DollSensors.Resolver resolver) {
        if (!call()) throw new IllegalStateException("Not a call");
        String node = currentNode();
        var program = activeProgram();
        var spec = program.callSpec(node);
        var context = context();
        String mode = spec.mode();
        var definition = document.definitions().get(spec.defId());
        Map<String, DollValue> inputs = new LinkedHashMap<>();
        for (var port : definition.inputs()) {
            String key = DollSubroutines.inputKey(port.id());
            inputs.put(key, program.callInput(node, key, context, resolver));
        }
        int total = 1;
        List<DollValue> items = List.of();
        if (mode.equals(DollSubroutines.COUNT)) {
            var countValue = program.callInput(node, "count", context, resolver);
            if (!(countValue instanceof DollValue.Numeric numeric))
                throw new IllegalArgumentException("call_count:" + node);
            int count;
            try { count = numeric.number().intValueExact(); }
            catch (ArithmeticException error) { throw new IllegalArgumentException("call_count:" + node + ":" + numeric.number().toPlainString()); }
            if (count < 0) throw new IllegalArgumentException("call_count:" + node + ":" + count);
            if (count > spec.limit()) throw new IllegalArgumentException("call_count_limit:" + node + ":" + count + ":" + spec.limit());
            total = count;
        } else if (mode.equals(DollSubroutines.EACH)) {
            String key = DollSubroutines.inputKey(spec.element());
            if (!(inputs.get(key) instanceof DollValue.Sequence sequence))
                throw new IllegalArgumentException("value_type:" + node + ":" + key);
            if (sequence.items().size() > spec.limit())
                throw new IllegalArgumentException("call_list_limit:" + node + ":" + sequence.items().size() + ":" + spec.limit());
            items = sequence.items();
            total = items.size();
        }
        boolean whileMode = mode.equals(DollSubroutines.WHILE);
        if (whileMode) {
            boolean enter = evaluateWhileCondition(node, program, context, activeScope() + ".c1", resolver);
            if (!enter) {
                chargeUnits(2);
                finishZeroCall(node, spec, "until_false");
                return advanceAfterCall();
            }
        }
        chargeUnits(1);
        if (total == 0) {
            finishZeroCall(node, spec, mode.equals(DollSubroutines.COUNT) ? "zero_count" : "empty_list");
            return advanceAfterCall();
        }
        if (mode.equals(DollSubroutines.ONCE)) {
            pushCall(node, spec, inputs, List.of(), 1, 1);
            return ENTERED;
        }
        if (whileMode) chargeUnits(2); else chargeUnits(1);
        pushCall(node, spec, inputs, items, 1, whileMode ? -1 : total);
        return ENTERED;
    }

    private boolean evaluateWhileCondition(String callNode, DollOperations parentProgram,
                                           DollOperations.Context parentContext, String scope,
                                           DollSensors.Resolver resolver) {
        evalProgram = parentProgram; evalCallNode = callNode; evalPhase = "condition";
        queryScopeOverride = scope;
        try { return parentProgram.callCondition(callNode, parentContext, resolver); }
        finally { evalProgram = null; evalCallNode = ""; evalPhase = ""; queryScopeOverride = null; }
    }

    private void finishZeroCall(String node, DollSubroutines.CallSpec spec, String exitReason) {
        var outputs = new LinkedHashMap<String, DollValue>();
        var definition = document.definitions().get(spec.defId());
        for (var port : definition.outputs()) {
            String key = DollSubroutines.outputKey(port.id());
            outputs.put(key, new DollValue.Sequence(port.type(), List.of()));
        }
        putCallResults(node, outputs);
        recordCall(node, spec.defId(), spec.mode(), ++nextOccurrence, 0, exitReason);
    }

    private void pushCall(String callNode, DollSubroutines.CallSpec spec, Map<String, DollValue> inputs,
                          List<DollValue> items, int iteration, int total) {
        if (stack.size() + 1 >= DollSubroutines.MAX_FRAMES)
            throw new IllegalArgumentException("call_depth:" + callNode);
        var parent = captureActive();
        stack.add(parent);
        var definition = document.definitions().get(spec.defId());
        var graph = document.subroutine(spec.defId());
        frameDef = spec.defId(); frameCall = callNode; frameMode = spec.mode(); frameOccurrence = ++nextOccurrence;
        frameLimit = spec.limit(); frameIteration = iteration; frameTotal = total; frameBoundary = false;
        frameReturnsDone = false; frameItems = new ArrayList<>(items); frameReturns = emptyReturns(definition);
        frameFrozen = new LinkedHashMap<>();
        for (var port : definition.inputs()) {
            String key = DollSubroutines.inputKey(port.id());
            if (spec.mode().equals(DollSubroutines.EACH) && port.id().equals(spec.element())) continue;
            frameFrozen.put(key, inputs.get(key));
        }
        frameStartInputs = currentStartInputs(definition, spec, frameFrozen, items, iteration);
        frameLocals = new LinkedHashMap<>(graph.variables().localInitial());
        frameCalls = new LinkedHashMap<>();
        choices.clear(); decisions.clear();
        steps = graph.program().route(choices); step = 0;
        paid = false; locked = null; pending = null; phase = IDLE;
        rebuildVars();
    }

    private static Map<String, List<DollValue>> emptyReturns(DollSubroutines.Definition definition) {
        var result = new LinkedHashMap<String, List<DollValue>>();
        for (var port : definition.outputs()) result.put(DollSubroutines.outputKey(port.id()), new ArrayList<>());
        return result;
    }

    private Map<String, DollValue> currentStartInputs(DollSubroutines.Definition definition,
                                                      DollSubroutines.CallSpec spec,
                                                      Map<String, DollValue> frozen, List<DollValue> items,
                                                      int iteration) {
        var result = new LinkedHashMap<String, DollValue>();
        for (var port : definition.inputs()) {
            String key = DollSubroutines.inputKey(port.id());
            if (spec.mode().equals(DollSubroutines.EACH) && port.id().equals(spec.element()))
                result.put(key, items.get(iteration - 1));
            else result.put(key, frozen.get(key));
        }
        return result;
    }

    private void putCallResults(String callNode, Map<String, DollValue> outputs) {
        var next = copyCalls(frameCalls);
        next.put(callNode, new LinkedHashMap<>(outputs));
        frameCalls = next;
    }

    /** Resolve returns at a completed subroutine iteration, then advance the loop or return to the parent. */
    int resolveBoundary(DollSensors.Resolver resolver) {
        if (!frameBoundary) return CONTINUED;
        var graph = activeGraph();
        var definition = graph.definition();
        if (!frameReturnsDone) {
            var context = context();
            var values = new LinkedHashMap<String, DollValue>();
            for (var port : definition.outputs()) {
                String key = DollSubroutines.outputKey(port.id());
                DollValue value = graph.program().endValue(graph.end(), key, context, resolver);
                if (!port.type().equals(value.type()))
                    throw new IllegalArgumentException("value_type:" + graph.end() + ":" + key);
                values.put(key, value);
            }
            for (var port : definition.outputs()) {
                String key = DollSubroutines.outputKey(port.id());
                frameReturns.computeIfAbsent(key, ignored -> new ArrayList<>()).add(values.get(key));
            }
            frameReturnsDone = true;
        }
        if (!frameMode.equals(DollSubroutines.ONCE)) {
            if (frameMode.equals(DollSubroutines.WHILE)) {
                if (frameIteration >= frameLimit) return finishCall("limit");
                var parent = stack.get(stack.size() - 1);
                var parentGraph = parent.def.isEmpty() ? document.root() : document.subroutine(parent.def);
                var parentContext = new DollOperations.Context(varsFor(parent),
                        parent.def.isEmpty() ? Map.of() : parent.startInputs,
                        parent.def.isEmpty() ? 0 : parent.iteration, parent.calls);
                String scope = "f" + frameOccurrence + ".c" + (frameIteration + 1);
                boolean again = evaluateWhileCondition(frameCall, parentGraph.program(), parentContext, scope, resolver);
                if (!again) {
                    chargeUnits(1);
                    return finishCall("until_false");
                }
                chargeUnits(2);
            } else {
                if (frameIteration >= frameTotal) return finishCall("completed");
                chargeUnits(1);
            }
            startNextIteration();
            return CONTINUED;
        }
        return finishCall("completed");
    }

    private void startNextIteration() {
        frameIteration++;
        frameBoundary = false;
        frameReturnsDone = false;
        var definition = document.definitions().get(frameDef);
        var parent = stack.get(stack.size() - 1);
        var parentGraph = parent.def.isEmpty() ? document.root() : document.subroutine(parent.def);
        var spec = parentGraph.program().callSpec(frameCall);
        frameStartInputs = currentStartInputs(definition, spec, frameFrozen, frameItems, frameIteration);
        var graph = activeGraph();
        frameLocals = new LinkedHashMap<>(graph.variables().localInitial());
        frameCalls = new LinkedHashMap<>();
        choices.clear(); decisions.clear();
        steps = graph.program().route(choices); step = 0;
        paid = false; locked = null; pending = null; phase = IDLE;
        rebuildVars();
    }

    private int finishCall(String exitReason) {
        if (stack.isEmpty()) throw new IllegalStateException("Missing call frame");
        var graph = activeGraph();
        var definition = graph.definition();
        String parentDef = stack.get(stack.size() - 1).def;
        var parentGraph = parentDef.isEmpty() ? document.root() : document.subroutine(parentDef);
        var spec = parentGraph.program().callSpec(frameCall);
        recordCall(frameCall, frameDef, frameMode, frameOccurrence, frameIteration, exitReason);
        var outputs = new LinkedHashMap<String, DollValue>();
        for (var port : definition.outputs()) {
            String key = DollSubroutines.outputKey(port.id());
            var collected = frameReturns.getOrDefault(key, List.of());
            if (spec.mode().equals(DollSubroutines.ONCE)) {
                if (collected.size() != 1) throw new IllegalArgumentException("Invalid return count");
                outputs.put(key, collected.getFirst());
            } else outputs.put(key, new DollValue.Sequence(port.type(), collected));
        }
        String finishedNode = frameCall;
        var parent = stack.remove(stack.size() - 1);
        loadFrame(parent);
        putCallResults(finishedNode, outputs);
        return advanceAfterCall();
    }

    private void recordCall(String node, String def, String mode, long occurrence, int iterations, String reason) {
        if (callLog.size() >= 64) callLog.removeFirst();
        var entry = new JsonObject();
        entry.addProperty("node", node); entry.addProperty("def", def); entry.addProperty("mode", mode);
        entry.addProperty("occ", occurrence); entry.addProperty("iterations", iterations);
        entry.addProperty("reason", reason); entry.addProperty("depth", stack.size());
        callLog.add(entry);
    }

    JsonArray callLogJson() {
        var result = new JsonArray(); callLog.forEach(entry -> result.add(entry.deepCopy())); return result;
    }

    JsonArray framesJson() {
        var result = new JsonArray();
        for (int i = 0; i < stack.size(); i++) result.add(frameInfo(stack.get(i), i, false,
                i == 0 ? null : stack.get(i - 1)));
        var active = new Frame();
        active.def = frameDef; active.call = frameCall; active.mode = frameMode; active.occurrence = frameOccurrence;
        active.limit = frameLimit; active.iteration = frameIteration; active.total = frameTotal; active.step = step;
        active.steps = steps; active.boundary = frameBoundary; active.startInputs = new LinkedHashMap<>(frameStartInputs);
        result.add(frameInfo(active, stack.size(), true, stack.isEmpty() ? null : stack.get(stack.size() - 1)));
        return result;
    }

    private JsonObject frameInfo(Frame frame, int depth, boolean active, @Nullable Frame parent) {
        var info = new JsonObject();
        info.addProperty("depth", depth); info.addProperty("def", frame.def);
        if (!frame.def.isEmpty()) {
            var definition = document.definitions().get(frame.def);
            info.addProperty("name", definition == null ? frame.def : definition.name());
        } else info.addProperty("name", document.name());
        info.addProperty("call", frame.call); info.addProperty("mode", frame.mode);
        info.addProperty("occ", frame.occurrence); info.addProperty("iteration", frame.iteration);
        info.addProperty("limit", frame.limit);
        if (frame.total >= 0) info.addProperty("total", frame.total);
        info.addProperty("step", frame.step + 1); info.addProperty("steps", frame.steps.size());
        info.addProperty("node", frame.steps.isEmpty() ? "" : frame.steps.get(frame.step).node());
        info.addProperty("active", active); info.addProperty("boundary", frame.boundary);
        if (!frame.def.isEmpty() && parent != null) {
            var graph = parent.def.isEmpty() ? document.root() : document.subroutine(parent.def);
            var spec = graph.program() == null ? null : graph.program().callSpec(frame.call);
            if (spec != null && spec.mode().equals(DollSubroutines.EACH)) {
                var key = DollSubroutines.inputKey(spec.element());
                var value = frame.startInputs.get(key);
                if (value != null) info.addProperty("element", value.json().toString());
            }
        }
        return info;
    }

    private int advanceAfterCall() {
        paid = false; locked = null; pending = null; phase = IDLE;
        if (step + 1 < steps.size()) { step++; return CONTINUED; }
        if (!frameDef.isEmpty()) {
            frameBoundary = true;
            frameReturnsDone = false;
            return CONTINUED;
        }
        return FINISHED;
    }

    void resetRound() {
        stack.clear(); decisions.clear(); choices.clear();
        frameDef = ""; frameCall = ""; frameMode = "root"; frameOccurrence = 0; nextOccurrence = 0;
        frameLimit = 1; frameIteration = 1; frameTotal = 1; frameBoundary = false; frameReturnsDone = false;
        frameItems = new ArrayList<>(); frameFrozen = new LinkedHashMap<>();
        frameStartInputs = new LinkedHashMap<>(); frameReturns = new LinkedHashMap<>();
        frameCalls = new LinkedHashMap<>(); frameLocals = new LinkedHashMap<>(); callLog.clear();
        taskVars.clear(); taskVars.putAll(initial); rebuildVars();
        steps = document.steps();
        observations.clear(); readings.clear();
        paid = false; locked = null; pending = null; phase = IDLE; step = 0;
        clearWait();
    }

    void charge() {
        if (paid) return;
        if (reserved <= 0) throw new IllegalStateException("Missing reservation");
        reserved--; spent++; paid = true;
    }

    void chargeUnits(int units) {
        if (units <= 0) return;
        if (reserved < units) throw new IllegalStateException("Missing reservation");
        reserved -= units; spent += units;
    }

    void clearWait() { loadingTicks = retries = delay = 0; reason = ""; }

    List<DollTaskGraph.Move> preflight() { return plan(); }

    boolean needsFrameData() {
        return !stack.isEmpty() || !frameDef.isEmpty() || !frameCalls.isEmpty();
    }

    CompoundTag save() {
        CompoundTag n = new CompoundTag();
        n.putUUID("Id", id);
        n.putUUID("Task", task);
        n.putUUID("Dispatcher", dispatcher);
        n.putInt("DefinitionVersion", version);
        n.putString("Graph", graph);
        if (!inputs.isEmpty()) n.putString("Inputs", inputs);
        n.putString("Status", status.name());
        if (doll != null) n.putUUID("Doll", doll);
        n.putLong("Revision", revision);
        n.putLong("Spent", spent);
        n.putLong("Rounds", rounds);
        n.putLong("Order", order);
        n.putInt("Step", step);
        n.putInt("Steps", total());
        n.putString("Node", currentNode());
        n.putInt("Reserved", reserved);
        n.putBoolean("Paid", paid);
        n.putInt("Attempt", attempt);
        n.putInt("LoadingTicks", loadingTicks);
        n.putInt("Retries", retries);
        n.putInt("Delay", delay);
        n.putString("Reason", reason);
        var runtime = runtime().toString();
        if (runtime.length() > 20_000) n.putByteArray("RuntimeData", runtime.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        else n.putString("Runtime", runtime);
        readings.save(n);
        return n;
    }

    private JsonObject runtime() {
        var root = new JsonObject();
        root.addProperty("vars", DollVariables.encodeValues(taskVars));
        if (locked != null) root.add("locked", locked.json());
        root.addProperty("phase", phase);
        if (!decisions.isEmpty()) root.add("decisions", decisionsJson());
        if (!observations.isEmpty()) {
            var list = new JsonArray();
            observations.forEach(observation -> list.add(observation.json()));
            root.add("observations", list);
        }
        if (!callLog.isEmpty()) root.add("callLog", callLogJson());
        if (needsFrameData()) {
            root.add("frame", frameJson(captureActive(), false));
            var frames = new JsonArray();
            for (var frame : stack) frames.add(frameJson(frame, true));
            root.add("stack", frames);
        }
        return root;
    }

    private static JsonObject frameJson(Frame frame, boolean fullState) {
        var json = new JsonObject();
        json.addProperty("def", frame.def); json.addProperty("call", frame.call);
        json.addProperty("mode", frame.mode); json.addProperty("occ", frame.occurrence);
        json.addProperty("limit", frame.limit); json.addProperty("iter", frame.iteration);
        json.addProperty("total", frame.total); json.addProperty("boundary", frame.boundary);
        json.addProperty("returnsDone", frame.returnsDone);
        if (fullState) json.addProperty("step", frame.step);
        json.add("locals", encodeMap(frame.locals));
        json.add("frozen", encodeMap(frame.frozen));
        json.add("startInputs", encodeMap(frame.startInputs));
        json.add("calls", encodeCalls(frame.calls));
        json.add("items", encodeList(frame.items));
        json.add("returns", encodeReturns(frame.returns));
        if (fullState) json.add("decisions", decisionsToJson(frame.decisions));
        return json;
    }

    private static JsonObject encodeMap(Map<String, DollValue> values) {
        var object = new JsonObject();
        values.forEach((key, value) -> object.add(key, value.json()));
        return object;
    }
    private static JsonArray encodeList(List<DollValue> values) {
        var array = new JsonArray(); values.forEach(value -> array.add(value.json())); return array;
    }
    private static JsonObject encodeCalls(Map<String, Map<String, DollValue>> calls) {
        var object = new JsonObject();
        calls.forEach((key, value) -> object.add(key, encodeMap(value)));
        return object;
    }
    private static JsonObject encodeReturns(Map<String, List<DollValue>> returns) {
        var object = new JsonObject();
        returns.forEach((key, value) -> object.add(key, encodeList(value)));
        return object;
    }

    String interruptedRuntime() {
        var root = new JsonObject();
        root.addProperty("vars", DollVariables.encodeValues(initial));
        root.addProperty("phase", IDLE);
        return root.toString();
    }

    static DollExecution load(CompoundTag n) {
        DollExecution e = new DollExecution(n.getUUID("Id"), n.getUUID("Task"), n.getUUID("Dispatcher"),
                n.getInt("DefinitionVersion"), n.getString("Graph"), n.getString("Inputs"), true);
        e.status = Status.valueOf(n.getString("Status"));
        if (n.hasUUID("Doll")) e.doll = n.getUUID("Doll");
        e.revision = n.getLong("Revision");
        e.spent = n.getLong("Spent");
        e.rounds = n.getLong("Rounds");
        e.order = n.getLong("Order");
        e.step = n.getInt("Step");
        e.reserved = n.getInt("Reserved");
        e.paid = n.getBoolean("Paid");
        e.attempt = n.getInt("Attempt");
        e.loadingTicks = n.getInt("LoadingTicks");
        e.retries = n.getInt("Retries");
        e.delay = n.getInt("Delay");
        e.reason = n.getString("Reason");
        e.readRuntime(n.contains("RuntimeData") ? new String(n.getByteArray("RuntimeData"), java.nio.charset.StandardCharsets.UTF_8)
                : n.getString("Runtime"));
        if (n.contains("Steps") && n.getInt("Steps") != e.total()) throw new IllegalArgumentException("Invalid execution");
        if (e.step < 0 || e.step >= e.steps.size() || e.step + 1 > e.total()) throw new IllegalArgumentException("Invalid execution");
        e.readings.load(n, e);
        if (e.phase == PREPARED && e.assignment())
            e.pending = e.activeProgram().value(e.steps.get(e.step), e.context(), e::readRecorded);
        if (!e.currentNode().equals(n.getString("Node")) || e.revision <= 0 || e.attempt <= 0
                || e.spent < 0 || e.reserved < 0 || e.reserved > e.document.price()
                || e.doll == null && (e.reserved > 0 || e.paid) || e.doll != null && (e.status.terminal()
                || e.reserved != (e.status == Status.FAILED ? 0 : e.remainingPrice())
                || e.phase == PREPARED && e.paid || e.phase == MOVING && !e.paid)
                || e.phase == PREPARED && !e.assignment() && e.locked == null)
            throw new IllegalArgumentException("Invalid execution");
        return e;
    }

    private DollValue readRecorded(DollTaskGraph.Node node, java.util.function.Function<String, DollValue> input) {
        var reading = readings.getScope(activeScope(), node.id());
        if (reading == null) throw new IllegalArgumentException("sensor_pending:" + node.id());
        return reading.value();
    }

    private void readRuntime(String source) {
        if (source.isEmpty()) {
            if (document.conditional()) throw new IllegalArgumentException("Invalid execution");
            taskVars.clear(); taskVars.putAll(initial); rebuildVars();
            phase = IDLE;
            if (paid && !assignment() && !call()) {
                locked = document.targetAt(step, vars);
                phase = MOVING;
            }
            return;
        }
        JsonObject root;
        try { root = DollSource.snapshot(source, 256 * 1024); }
        catch (RuntimeException invalid) { throw new IllegalArgumentException("Invalid execution"); }
        if (!root.has("vars") || !root.get("vars").isJsonPrimitive() || !root.getAsJsonPrimitive("vars").isString())
            throw new IllegalArgumentException("Invalid execution");
        var stored = document.variables().readValues(root.get("vars").getAsString(), false);
        taskVars = new LinkedHashMap<>(initial);
        for (var d : document.variables().declarations()) if (stored.containsKey(d.id())) taskVars.put(d.id(), stored.get(d.id()));
        if (DollTaskGraph.bytes(DollVariables.encodeValues(taskVars)) > DollOperations.MAX_STATE_BYTES)
            throw new IllegalArgumentException("Invalid execution");
        boolean frameData = root.has("frame") || root.has("stack");
        if (frameData) readFrames(root);
        else {
            frameDef = ""; frameCall = ""; frameMode = "root"; frameOccurrence = 0;
            frameLimit = 1; frameIteration = 1; frameTotal = 1; frameBoundary = false; frameReturnsDone = false;
            frameItems = new ArrayList<>(); frameFrozen = new LinkedHashMap<>();
            frameStartInputs = new LinkedHashMap<>(); frameReturns = new LinkedHashMap<>();
            frameCalls = new LinkedHashMap<>(); frameLocals = new LinkedHashMap<>(); stack.clear();
            choices.clear(); decisions.clear();
            steps = document.steps();
            if (step < 0 || step >= steps.size()) throw new IllegalArgumentException("Invalid execution");
            if (document.conditional()) readDecisions(root, "", step + (status == Status.COMPLETED ? 1 : 0));
            rebuildVars();
        }
        if (root.has("locked")) {
            if (!root.get("locked").isJsonObject()) throw new IllegalArgumentException("Invalid execution");
            locked = DollWorldTarget.read(root.getAsJsonObject("locked"));
        }
        phase = root.has("phase") ? root.get("phase").getAsInt() : IDLE;
        if (phase < IDLE || phase > MOVING) throw new IllegalArgumentException("Invalid execution");
        callLog.clear();
        if (root.has("callLog")) {
            var logged = root.getAsJsonArray("callLog");
            if (logged.size() > 64) throw new IllegalArgumentException("Invalid execution");
            for (var entry : logged) {
                if (!(entry instanceof JsonObject object) || !(object.get("node") instanceof JsonPrimitive node) || !node.isString()
                        || !(object.get("def") instanceof JsonPrimitive def) || !def.isString()
                        || document.subroutine(def.getAsString()) == null) throw new IllegalArgumentException("Invalid execution");
                callLog.add(object.deepCopy());
            }
        }
        observations.clear();
        if (root.has("observations")) {
            var list = root.getAsJsonArray("observations");
            if (list.size() > DollOperations.MAX_OBSERVATIONS) throw new IllegalArgumentException("Invalid execution");
            for (var raw : list) {
                if (!(raw instanceof JsonObject entry)) throw new IllegalArgumentException("Invalid execution");
                String ref = entry.get("ref").getAsString();
                var declaration = findDeclaration(ref);
                if (declaration == null) throw new IllegalArgumentException("Invalid execution");
                var before = DollValue.read(declaration.type(), entry.get("before"), false, dim -> true);
                var after = DollValue.read(declaration.type(), entry.get("after"), false, dim -> true);
                observations.add(new DollOperations.Observation(entry.get("step").getAsInt(), entry.get("node").getAsString(),
                        ref, declaration.name(), before, after));
            }
        }
    }

    private DollVariables.Declaration findDeclaration(String ref) {
        var found = document.root().variables().declaration(ref);
        if (found != null) return found;
        for (var sub : document.subroutines().values()) {
            found = sub.variables().declaration(ref);
            if (found != null) return found;
        }
        return null;
    }

    private void readFrames(JsonObject root) {
        var framesRaw = root.has("stack") ? root.getAsJsonArray("stack") : new JsonArray();
        if (framesRaw.size() > DollSubroutines.MAX_FRAMES - 1) throw new IllegalArgumentException("Invalid execution");
        stack.clear();
        for (var raw : framesRaw) {
            if (!(raw instanceof JsonObject object)) throw new IllegalArgumentException("Invalid execution");
            String parentDef = stack.isEmpty() ? "" : stack.get(stack.size() - 1).def;
            var frame = readFrame(object, true, parentDef);
            stack.add(frame);
        }
        if (!root.has("frame") || !(root.get("frame") instanceof JsonObject activeObj))
            throw new IllegalArgumentException("Invalid execution");
        String activeParentDef = stack.isEmpty() ? "" : stack.get(stack.size() - 1).def;
        var active = readFrame(activeObj, false, activeParentDef);
        active.step = step;
        frameDef = active.def; frameCall = active.call; frameMode = active.mode; frameOccurrence = active.occurrence;
        frameLimit = active.limit; frameIteration = active.iteration; frameTotal = active.total;
        frameBoundary = active.boundary; frameReturnsDone = active.returnsDone;
        frameLocals = active.locals; frameCalls = active.calls; frameItems = active.items;
        frameFrozen = active.frozen; frameStartInputs = active.startInputs; frameReturns = active.returns;
        choices.clear(); decisions.clear();
        if (!frameDef.isEmpty()) {
            if (stack.isEmpty()) throw new IllegalArgumentException("Invalid execution");
            var parent = stack.get(stack.size() - 1);
            var parentProgram = (parent.def.isEmpty() ? document.root() : document.subroutine(parent.def)).program();
            var parentStep = parent.steps.get(parent.step);
            if (!parentStep.node().equals(frameCall) || !parentProgram.isCall(parentStep.node())
                    || !parentProgram.callSpec(frameCall).defId().equals(frameDef))
                throw new IllegalArgumentException("Invalid execution");
        }
        for (int i = 1; i < stack.size(); i++) {
            var parent = stack.get(i - 1);
            var child = stack.get(i);
            var parentProgram = (parent.def.isEmpty() ? document.root() : document.subroutine(parent.def)).program();
            var parentStep = parent.steps.get(parent.step);
            if (!parentStep.node().equals(child.call) || !parentProgram.isCall(parentStep.node())
                    || !parentProgram.callSpec(child.call).defId().equals(child.def))
                throw new IllegalArgumentException("Invalid execution");
        }
        var graph = activeGraph();
        var program = graph.program();
        if (program == null) throw new IllegalArgumentException("Invalid execution");
        steps = program.route(choices);
        int consumed = active.boundary ? steps.size() : Math.min(steps.size(), step);
        readDecisions(root, frameDef, consumed);
        if (step < 0 || step >= steps.size()) throw new IllegalArgumentException("Invalid execution");
        if (active.boundary && step != steps.size() - 1) throw new IllegalArgumentException("Invalid execution");
        rebuildVars();
    }

    private Frame readFrame(JsonObject object, boolean full, String parentDef) {
        var frame = new Frame();
        frame.def = string(object, "def"); frame.call = string(object, "call"); frame.mode = string(object, "mode");
        if (frame.def.isEmpty()) {
            if (!frame.mode.equals("root")) throw new IllegalArgumentException("Invalid execution");
        } else if (document.subroutine(frame.def) == null || !DollSubroutines.MODES.contains(frame.mode))
            throw new IllegalArgumentException("Invalid execution");
        frame.occurrence = object.get("occ").getAsLong();
        if (!frame.def.isEmpty() && frame.occurrence <= 0) throw new IllegalArgumentException("Invalid execution");
        if (frame.def.isEmpty() && frame.occurrence != 0) throw new IllegalArgumentException("Invalid execution");
        frame.limit = object.get("limit").getAsInt();
        frame.iteration = object.get("iter").getAsInt();
        frame.total = object.get("total").getAsInt();
        frame.boundary = object.get("boundary").getAsBoolean();
        frame.returnsDone = object.get("returnsDone").getAsBoolean();
        if (frame.limit < 1 || frame.limit > DollSubroutines.MAX_ITERATIONS || frame.iteration < 1
                || frame.iteration > frame.limit || frame.total < -1 || frame.total > DollSubroutines.MAX_ITERATIONS)
            throw new IllegalArgumentException("Invalid execution");
        if (frame.returnsDone && !frame.boundary) throw new IllegalArgumentException("Invalid execution");
        var graph = frame.def.isEmpty() ? document.root() : document.subroutine(frame.def);
        var definition = graph.definition();
        var program = graph.program();
        if (program == null) throw new IllegalArgumentException("Invalid execution");
        var parentGraph = parentDef.isEmpty() ? document.root() : document.subroutine(parentDef);
        DollSubroutines.CallSpec spec = null;
        if (!frame.def.isEmpty()) {
            if (parentGraph.program() == null || !parentGraph.program().isCall(frame.call))
                throw new IllegalArgumentException("Invalid execution");
            spec = parentGraph.program().callSpec(frame.call);
            if (!spec.defId().equals(frame.def)) throw new IllegalArgumentException("Invalid execution");
        }
        frame.locals = decodeLocals(object.get("locals"), graph);
        frame.frozen = decodeFrozen(object.get("frozen"), definition, spec, frame.def.isEmpty());
        frame.startInputs = decodeStartInputs(object.get("startInputs"), graph, definition, frame.def.isEmpty());
        frame.calls = decodeCalls(object.get("calls"), graph);
        frame.items = decodeItems(object.get("items"), definition, spec);
        frame.returns = decodeReturns(object.get("returns"), definition);
        int collected = frame.boundary && frame.returnsDone ? frame.iteration : frame.iteration - 1;
        if (!frame.def.isEmpty()) {
            if (frame.mode.equals(DollSubroutines.COUNT) && (frame.total < 0 || frame.iteration > frame.total))
                throw new IllegalArgumentException("Invalid execution");
            if (frame.mode.equals(DollSubroutines.EACH)) {
                if (frame.total < 0 || frame.items.size() != frame.total || frame.iteration > Math.max(1, frame.total))
                    throw new IllegalArgumentException("Invalid execution");
            }
            if (frame.mode.equals(DollSubroutines.WHILE) && frame.total != -1) throw new IllegalArgumentException("Invalid execution");
            if (frame.mode.equals(DollSubroutines.ONCE) && (frame.total != 1 || frame.iteration != 1))
                throw new IllegalArgumentException("Invalid execution");
        }
        if (definition != null && !definition.outputs().isEmpty() && !frame.returns.isEmpty()) {
            for (var values : frame.returns.values())
                if (values.size() != collected) throw new IllegalArgumentException("Invalid execution");
        }
        if (full) {
            frame.step = object.get("step").getAsInt();
            var list = object.get("decisions");
            if (!(list instanceof JsonArray array)) throw new IllegalArgumentException("Invalid execution");
            frame.decisions = parseDecisions(array, program, frame.boundary ? Integer.MAX_VALUE : frame.step, frame.choices);
            frame.steps = program.route(frame.choices);
            if (frame.step < 0 || frame.step >= frame.steps.size()) throw new IllegalArgumentException("Invalid execution");
            if (frame.boundary && frame.step != frame.steps.size() - 1) throw new IllegalArgumentException("Invalid execution");
            var node = frame.steps.get(frame.step).node();
            if (!program.isCall(node)) throw new IllegalArgumentException("Invalid execution");
        }
        return frame;
    }

    private Map<String, DollValue> decodeLocals(JsonElement raw, DollTaskGraph.Subgraph graph) {
        if (!(raw instanceof JsonObject object)) throw new IllegalArgumentException("Invalid execution");
        var result = new LinkedHashMap<String, DollValue>();
        var declarations = new HashMap<String, DollVariables.Declaration>();
        for (var d : graph.variables().localDeclarations()) declarations.put(d.id(), d);
        for (var entry : object.entrySet()) {
            var d = declarations.get(entry.getKey());
            if (d == null) throw new IllegalArgumentException("Invalid execution");
            try { result.put(d.id(), DollValue.read(d.type(), entry.getValue(), false, dim -> true)); }
            catch (IllegalArgumentException error) { throw new IllegalArgumentException("Invalid execution"); }
        }
        if (result.size() != declarations.size()) throw new IllegalArgumentException("Invalid execution");
        return result;
    }

    private Map<String, DollValue> decodeFrozen(JsonElement raw, DollSubroutines.Definition definition,
                                                @Nullable DollSubroutines.CallSpec spec, boolean root) {
        if (!(raw instanceof JsonObject object)) throw new IllegalArgumentException("Invalid execution");
        if (root || definition == null) {
            if (!object.keySet().isEmpty()) throw new IllegalArgumentException("Invalid execution");
            return new LinkedHashMap<>();
        }
        var expected = new HashMap<String, String>();
        for (var port : definition.inputs()) {
            if (spec != null && spec.mode().equals(DollSubroutines.EACH) && port.id().equals(spec.element())) continue;
            expected.put(DollSubroutines.inputKey(port.id()), port.type());
        }
        if (!object.keySet().equals(expected.keySet())) throw new IllegalArgumentException("Invalid execution");
        var result = new LinkedHashMap<String, DollValue>();
        for (var entry : expected.entrySet()) {
            try { result.put(entry.getKey(), DollValue.read(entry.getValue(), object.get(entry.getKey()), false, dim -> true)); }
            catch (IllegalArgumentException error) { throw new IllegalArgumentException("Invalid execution"); }
        }
        return result;
    }

    private Map<String, DollValue> decodeStartInputs(JsonElement raw, DollTaskGraph.Subgraph graph,
                                                     DollSubroutines.Definition definition, boolean root) {
        if (!(raw instanceof JsonObject object)) throw new IllegalArgumentException("Invalid execution");
        if (root) {
            if (!object.keySet().isEmpty()) throw new IllegalArgumentException("Invalid execution");
            return new LinkedHashMap<>();
        }
        var result = new LinkedHashMap<String, DollValue>();
        var expected = new HashMap<String, String>();
        for (var port : definition.inputs()) expected.put(DollSubroutines.inputKey(port.id()), port.type());
        if (!object.keySet().equals(expected.keySet())) throw new IllegalArgumentException("Invalid execution");
        for (var entry : expected.entrySet()) {
            try { result.put(entry.getKey(), DollValue.read(entry.getValue(), object.get(entry.getKey()), false, dim -> true)); }
            catch (IllegalArgumentException error) { throw new IllegalArgumentException("Invalid execution"); }
        }
        return result;
    }

    private Map<String, Map<String, DollValue>> decodeCalls(JsonElement raw, DollTaskGraph.Subgraph graph) {
        if (!(raw instanceof JsonObject object)) throw new IllegalArgumentException("Invalid execution");
        var result = new LinkedHashMap<String, Map<String, DollValue>>();
        for (var entry : object.entrySet()) {
            DollTaskGraph.Node node = null;
            for (var candidate : graph.nodes()) if (candidate.id().equals(entry.getKey())) { node = candidate; break; }
            if (node == null || !node.kind().equals(DollSubroutines.CALL)
                    || !(entry.getValue() instanceof JsonObject values))
                throw new IllegalArgumentException("Invalid execution");
            var spec = graph.program().callSpec(node.id());
            if (!values.keySet().equals(spec.outputTypes().keySet())) throw new IllegalArgumentException("Invalid execution");
            var decoded = new LinkedHashMap<String, DollValue>();
            for (var value : values.entrySet()) {
                try { decoded.put(value.getKey(), DollValue.read(spec.outputType(value.getKey()), value.getValue(), false, dim -> true)); }
                catch (IllegalArgumentException error) { throw new IllegalArgumentException("Invalid execution"); }
            }
            result.put(node.id(), decoded);
        }
        return result;
    }

    private List<DollValue> decodeItems(JsonElement raw, @Nullable DollSubroutines.Definition definition,
                                        @Nullable DollSubroutines.CallSpec spec) {
        if (!(raw instanceof JsonArray array)) throw new IllegalArgumentException("Invalid execution");
        if (spec == null || !spec.mode().equals(DollSubroutines.EACH)) {
            if (!array.isEmpty()) throw new IllegalArgumentException("Invalid execution");
            return new ArrayList<>();
        }
        var port = definition.input(spec.element());
        if (port == null || array.size() > DollSubroutines.MAX_ITERATIONS)
            throw new IllegalArgumentException("Invalid execution");
        var result = new ArrayList<DollValue>();
        for (var item : array) {
            try { result.add(DollValue.read(port.type(), item, false, dim -> true)); }
            catch (IllegalArgumentException error) { throw new IllegalArgumentException("Invalid execution"); }
        }
        return result;
    }

    private Map<String, List<DollValue>> decodeReturns(JsonElement raw, @Nullable DollSubroutines.Definition definition) {
        if (!(raw instanceof JsonObject object)) throw new IllegalArgumentException("Invalid execution");
        var result = new LinkedHashMap<String, List<DollValue>>();
        var expected = new HashMap<String, String>();
        if (definition != null) for (var port : definition.outputs())
            expected.put(DollSubroutines.outputKey(port.id()), port.type());
        if (!object.keySet().equals(expected.keySet())) throw new IllegalArgumentException("Invalid execution");
        for (var entry : expected.entrySet()) {
            if (!(object.get(entry.getKey()) instanceof JsonArray array) || array.size() > DollSubroutines.MAX_ITERATIONS)
                throw new IllegalArgumentException("Invalid execution");
            var values = new ArrayList<DollValue>();
            for (var item : array) {
                try { values.add(DollValue.read(entry.getValue(), item, false, dim -> true)); }
                catch (IllegalArgumentException error) { throw new IllegalArgumentException("Invalid execution"); }
            }
            result.put(entry.getKey(), values);
        }
        return result;
    }

    private static String string(JsonObject object, String key) {
        var raw = object.get(key);
        if (!(raw instanceof JsonPrimitive p) || !p.isString()) throw new IllegalArgumentException("Invalid execution");
        return p.getAsString();
    }

    private void readDecisions(JsonObject root, String def, int consumed) {
        var list = root.has("decisions") ? root.getAsJsonArray("decisions") : new JsonArray();
        var graph = def.isEmpty() ? document.root() : document.subroutine(def);
        var program = graph.program();
        if (program == null) throw new IllegalArgumentException("Invalid path");
        var parsed = parseDecisions(list, program, consumed, choices);
        decisions.clear(); decisions.addAll(parsed);
        steps = program.route(choices);
    }

    private List<DollOperations.Decision> parseDecisions(JsonArray list, DollOperations program,
                                                         int consumed, Map<String, Boolean> outChoices) {
        var result = new ArrayList<DollOperations.Decision>();
        var localChoices = new LinkedHashMap<String, Boolean>();
        for (var raw : list) {
            if (!(raw instanceof JsonObject entry)) throw new IllegalArgumentException("Invalid decision");
            int index = entry.get("step").getAsInt();
            String id = DollValue.string(entry.get("node"));
            if (!(entry.get("result") instanceof JsonPrimitive flag) || !flag.isBoolean())
                throw new IllegalArgumentException("Invalid decision");
            boolean outcome = flag.getAsBoolean();
            if (!(outcome ? "yes" : "no").equals(DollValue.string(entry.get("exit"))))
                throw new IllegalArgumentException("Invalid decision");
            if (!program.flow().condition(id)) throw new IllegalArgumentException("Invalid decision");
            var routeBefore = program.route(localChoices);
            if (index < 1 || index > routeBefore.size() || !routeBefore.get(index - 1).node().equals(id))
                throw new IllegalArgumentException("Invalid decision");
            var skipped = entry.getAsJsonArray("shortCircuits").asList().stream().map(DollValue::string).toList();
            localChoices.put(id, outcome);
            result.add(new DollOperations.Decision(index, id, outcome, DollValue.string(entry.get("comparison")), skipped));
        }
        var route = program.route(localChoices);
        int completed = Math.min(consumed, route.size());
        long needed = route.subList(0, completed).stream().filter(step -> program.flow().condition(step.node())).count();
        if (result.size() != needed) throw new IllegalArgumentException("Invalid path");
        if (outChoices != null) outChoices.putAll(localChoices);
        return result;
    }
}
