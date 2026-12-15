package com.bitsson.gensokyou.ritual.doll;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

import static com.bitsson.gensokyou.ritual.doll.DollTaskGraph.Edge;
import static com.bitsson.gensokyou.ritual.doll.DollTaskGraph.Node;

/** Structured flow. A lane contains work IDs only. Its continuation belongs to the enclosing lane. */
public final class DollFlow {
    public static final String CONDITION = "condition", MERGE = "merge";
    public static final List<String> SIDES = List.of("yes", "no");
    private static final Set<String> WORK = Set.of("move", DollOperations.SET, CONDITION, DollSubroutines.CALL);
    public static final Set<String> WORK_KINDS = WORK;

    private record Fork(List<String> yes, List<String> no) {
        List<String> side(boolean choice) { return choice ? yes : no; }
    }

    private final Map<String, Fork> forks = new HashMap<>();
    private final List<String> main;

    DollFlow(Map<String, Node> nodes, List<Edge> edges, String start, boolean publish) {
        var builder = new Builder(nodes, publish);
        for (var edge : edges) if (edge.type().equals("flow")) builder.connect(edge);
        for (var node : nodes.values()) {
            builder.checkCycle(node.id(), new HashSet<>());
            if (node.kind().equals(CONDITION) || node.kind().equals(MERGE)) {
                var partner = nodes.get(pair(node));
                if (partner == null || !partner.kind().equals(node.kind().equals(CONDITION) ? MERGE : CONDITION)
                        || !node.id().equals(pair(partner))) throw error("flow_pair", node.id(), pair(node));
            }
        }
        main = builder.lane(start, "next", "");
        if (publish) for (var node : nodes.values()) {
            if ((WORK.contains(node.kind()) || node.kind().equals(MERGE) || node.kind().equals("end"))
                    && !builder.seen.contains(node.id())) throw error("graph_unreachable", node.id(), "");
        }
    }

    private static String pair(Node node) {
        var raw = node.values().get("pair");
        return raw instanceof com.google.gson.JsonPrimitive value && value.isString() ? value.getAsString() : "";
    }

    private static IllegalArgumentException error(String code, String node, String detail) {
        return new IllegalArgumentException(code + ":" + node + (detail.isEmpty() ? "" : ":" + detail));
    }

    private final class Builder {
        final Map<String, Node> nodes;
        final boolean publish;
        final Map<String, Map<String, Edge>> exits = new HashMap<>();
        final Set<String> inputs = new HashSet<>(), seen = new HashSet<>(), checked = new HashSet<>();

        Builder(Map<String, Node> nodes, boolean publish) { this.nodes = nodes; this.publish = publish; }

        void connect(Edge edge) {
            String from = nodes.get(edge.from()).kind(), to = nodes.get(edge.to()).kind();
            boolean out = from.equals(CONDITION) ? SIDES.contains(edge.output())
                    : (WORK.contains(from) || from.equals("start") || from.equals(MERGE)) && edge.output().equals("next");
            boolean in = to.equals(MERGE) ? SIDES.contains(edge.input())
                    : (WORK.contains(to) || to.equals("end")) && edge.input().equals("in");
            if (!out || !in) throw error("graph_port", edge.id(), "");
            if (!inputs.add(edge.to() + ":" + edge.input())
                    || exits.computeIfAbsent(edge.from(), k -> new HashMap<>()).put(edge.output(), edge) != null)
                throw error("graph_duplicate", edge.id(), "");
        }

        void checkCycle(String id, Set<String> active) {
            if (checked.contains(id)) return;
            if (!active.add(id)) throw error("graph_cycle", id, "");
            for (var edge : exits.getOrDefault(id, Map.of()).values()) checkCycle(edge.to(), active);
            active.remove(id);
            checked.add(id);
        }

        List<String> lane(String owner, String side, String join) {
            var result = new ArrayList<String>();
            String from = owner, port = side;
            while (true) {
                var edge = exits.getOrDefault(from, Map.of()).get(port);
                if (edge == null) {
                    if (publish) throw error("flow_open", from, port + ":" + join);
                    break;
                }
                var node = nodes.get(edge.to());
                if (node.kind().equals(MERGE)) {
                    if (!node.id().equals(join) || !edge.input().equals(side))
                        throw error("flow_cross", owner, side + ":" + join);
                    break;
                }
                if (!seen.add(node.id())) throw error("graph_duplicate", node.id(), "");
                if (node.kind().equals("end")) {
                    if (!join.isEmpty()) throw error("flow_cross", owner, side + ":" + join);
                    break;
                }
                result.add(node.id());
                from = node.id(); port = "next";
                if (node.kind().equals(CONDITION)) {
                    String merge = pair(node);
                    if (!seen.add(merge)) throw error("graph_duplicate", merge, "");
                    forks.put(from, new Fork(lane(from, "yes", merge), lane(from, "no", merge)));
                    from = merge;
                }
            }
            return List.copyOf(result);
        }
    }

    public boolean conditional() { return !forks.isEmpty(); }
    public List<String> allSteps() { return route(Map.of()); }
    public boolean condition(String id) { return forks.containsKey(id); }

    /** Unresolved forks show both alternatives for editing. A committed fork has one successor. */
    public List<String> route(Map<String, Boolean> choices) {
        var result = new ArrayList<String>();
        append(main, choices, result);
        return List.copyOf(result);
    }

    private void append(List<String> lane, Map<String, Boolean> choices, List<String> result) {
        for (var id : lane) {
            result.add(id);
            var fork = forks.get(id);
            if (fork == null) continue;
            var choice = choices.get(id);
            if (choice == null || choice) append(fork.yes, choices, result);
            if (choice == null || !choice) append(fork.no, choices, result);
        }
    }

    int bound(Map<String, Boolean> choices, ToIntFunction<String> weight) {
        return sum(main, choices, weight);
    }

    int side(String condition, boolean yes, ToIntFunction<String> weight) {
        return sum(forks.get(condition).side(yes), Map.of(), weight);
    }

    private int sum(List<String> lane, Map<String, Boolean> choices, ToIntFunction<String> weight) {
        int total = 0;
        try {
            for (var id : lane) {
                total = Math.addExact(total, weight.applyAsInt(id));
                var fork = forks.get(id);
                if (fork == null) continue;
                var choice = choices.get(id);
                int cost = choice == null ? Math.max(sum(fork.yes, choices, weight), sum(fork.no, choices, weight))
                        : sum(fork.side(choice), choices, weight);
                total = Math.addExact(total, cost);
            }
            return total;
        } catch (ArithmeticException overflow) { throw new IllegalArgumentException("expr_overflow"); }
    }
}
