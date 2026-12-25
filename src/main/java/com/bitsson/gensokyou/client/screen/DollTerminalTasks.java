package com.bitsson.gensokyou.client.screen;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Screen view of one authoritative summary. Rehearsal exists only behind the explicit preview flag. */
final class DollTerminalTasks {
    record Event(String key, List<String> arguments) { }
    record Task(int id, UUID serverId, int version, String name, boolean translatedName, boolean shift,
                String source, String state, String detailKey, int core, int step, int total, long spent,
                boolean legacy, List<Event> events, boolean manageable, int runVersion, long revision) {
        boolean sameDefinition(Task other) {
            return other != null && serverId.equals(other.serverId) && version == other.version;
        }
        boolean sameRevision(Task other) { return sameDefinition(other) && revision == other.revision; }
        List<String> rowActions() {
            if (serverId == null) return List.of(primaryAction());
            if (legacy) return List.of("graph");
            if (manageable) return List.of("edit", "delete");
            return switch (state) {
                case "running", "waiting", "queued" -> List.of("pause", "stop");
                case "attention" -> List.of("retry", "stop");
                case "paused" -> List.of("continue", "stop");
                default -> List.of();
            };
        }
        boolean occupiesCore() { return core > 0 && List.of("running", "waiting", "attention", "paused").contains(state); }
        boolean canStart() { return List.of("stopped", "completed", "cancelled").contains(state); }
        String primaryAction() {
            if (!translatedName && serverId != null) return "select";
            return switch (state) { case "running", "waiting" -> "pause"; case "paused" -> "continue";
                case "stopped", "completed", "cancelled" -> "start"; default -> "select"; };
        }
        List<String> actions() {
            if (serverId != null) {
                if (legacy) return List.of("graph", "log");
                if (manageable) return List.of("graph", "log", "start");
                var actions = new ArrayList<>(List.of("graph", "log"));
                actions.addAll(rowActions());
                return actions;
            }
            return switch (state) {
                case "running", "waiting", "attention" -> List.of("pause", "stop", "graph", "log");
                case "paused" -> List.of("continue", "stop", "graph", "log");
                case "queued" -> List.of("graph", "log", "stop");
                case "stopped", "cancelled" -> List.of("start", "edit", "graph", "log");
                case "completed" -> List.of("graph", "log", "start");
                default -> List.of("graph", "log");
            };
        }
    }
    private final DollLocalTasks rehearsal;
    private final Map<UUID, Integer> handles = new HashMap<>();
    private int nextHandle;
    private final Map<Integer, String> graphs = new HashMap<>();
    private List<Task> tasks = List.of();
    private JsonObject summary = new JsonObject();

    DollTerminalTasks(boolean preview, String source) { rehearsal = preview ? new DollLocalTasks(source) : null; }
    void apply(JsonObject summary) {
        this.summary = summary.deepCopy(); List<Task> next = new ArrayList<>();
        for (var value : summary.getAsJsonArray("tasks")) {
            var t = value.getAsJsonObject(); UUID id = UUID.fromString(t.get("id").getAsString());
            int handle = handles.computeIfAbsent(id, ignored -> nextHandle++);
            Task previous = find(handle);
            if (previous != null && previous.version() != t.get("version").getAsInt()) graphs.remove(handle);
            int core = 0;
            if (t.has("doll")) for (var standValue : summary.getAsJsonArray("stands")) {
                var stand = standValue.getAsJsonObject();
                if (stand.has("id") && stand.get("id").getAsString().equals(t.get("doll").getAsString())) core = stand.get("slot").getAsInt() + 1;
            }
            String status = switch (t.get("status").getAsString()) {
                case "RUNNING" -> "running"; case "WAITING", "WAITING_POWER", "LOADING", "WAITING_QUOTA", "WAITING_READING", "BACKOFF" -> "waiting";
                case "QUEUED" -> "queued"; case "PAUSED" -> "paused";
                case "WAITING_OWNER", "FAILED", "TIMEOUT", "PAUSED_RECOVERY" -> "attention";
                case "COMPLETED" -> "completed"; case "STOPPED", "CANCELLED", "INTERRUPTED" -> "cancelled"; default -> "stopped";
            };
            boolean legacy = t.get("legacy").getAsBoolean();
            next.add(new Task(handle, id, t.get("version").getAsInt(), t.get("name").getAsString(), false,
                    t.get("mode").getAsString().equals("shift"), graphs.getOrDefault(handle, ""), status,
                    "gui.gensokyou.doll_terminal.live." + (legacy ? "legacy" : "run." + t.get("status").getAsString().toLowerCase(java.util.Locale.ROOT)), core,
                    t.get("step").getAsInt(), t.get("total").getAsInt(), t.get("spent").getAsLong(), legacy, List.of(),
                    t.has("manageable") && t.get("manageable").getAsBoolean(), t.has("runVersion") ? t.get("runVersion").getAsInt() : 0,
                    t.has("rev") ? t.get("rev").getAsLong() : 0));
        }
        tasks = List.copyOf(next);
        handles.values().removeIf(h -> find(h) == null);
        graphs.keySet().retainAll(handles.values());
    }
    void graph(UUID id, String source) { Integer handle = handles.get(id); if (handle != null) graphs.put(handle, source); }
    String graph(int handle) { return rehearsal != null ? find(handle).source() : graphs.getOrDefault(handle, ""); }
    JsonObject stand(int number) {
        if (!summary.has("stands") || number < 1 || number > summary.getAsJsonArray("stands").size()) return null;
        return summary.getAsJsonArray("stands").get(number - 1).getAsJsonObject();
    }
    List<Task> all() { return rehearsal == null ? tasks : rehearsal.all().stream().map(DollTerminalTasks::view).toList(); }
    Task find(int id) { return all().stream().filter(t -> t.id() == id).findFirst().orElse(null); }
    Task onCore(int number) { return all().stream().filter(t -> t.occupiesCore() && t.core() == number).findFirst().orElse(null); }
    boolean deployed(int number) { return rehearsal != null ? rehearsal.deployed(number) : stand(number) != null && stand(number).has("id"); }
    int coreCount() { return rehearsal != null ? rehearsal.coreCount() : !summary.has("stands") ? 0 : (int) summary.getAsJsonArray("stands").asList().stream().filter(s -> s.getAsJsonObject().has("id")).count(); }
    int busyCount() { return rehearsal != null ? rehearsal.busyCount() : !summary.has("stands") ? 0 : (int) summary.getAsJsonArray("stands").asList().stream().filter(s -> s.getAsJsonObject().has("busy") && s.getAsJsonObject().get("busy").getAsBoolean()).count(); }
    int idleCount() { return Math.max(0, coreCount() - busyCount()); }
    int count(String filter) { return (int) all().stream().filter(t -> DollLocalTasks.matches(t.state(), filter)).count(); }
    void setDeployment(long mask) { if (rehearsal != null) rehearsal.setDeployment(mask); }
    boolean canPauseAll() { return rehearsal != null ? rehearsal.canPauseAll() : tasks.stream().anyMatch(t -> t.actions().contains("pause")); }
    JsonObject run(Task task) {
        return summary.getAsJsonArray("tasks").asList().stream().map(e -> e.getAsJsonObject())
                .filter(t -> t.get("id").getAsString().equals(task.serverId().toString())).findFirst().orElseThrow();
    }
    int pauseAll() { return rehearsal == null ? 0 : rehearsal.pauseAll(); }
    Task create(String name, boolean shift, String source, int steps) {
        if (rehearsal == null) throw new IllegalStateException("Server acknowledgement required");
        return view(rehearsal.create(name, shift, source, steps));
    }
    boolean act(Task task, String action) { return rehearsal != null && rehearsal.act(rehearsal.find(task.id()), action); }
    private static Task view(DollLocalTasks.Task t) {
        return new Task(t.id(), null, 1, t.name(), t.translatedName(), t.shift(), t.source(), t.state(), t.detailKey(),
                t.core(), t.step(), t.total(), t.spent(), false, t.events().stream().map(e -> new Event(e.key(), e.arguments())).toList(), false, 0, 0);
    }
}
