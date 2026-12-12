package com.bitsson.gensokyou.client.screen;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/** Window-local rehearsal. It deliberately has no world, entity, or network dependency. */
final class DollLocalTasks {
    private static final String PREFIX = "gui.gensokyou.doll_terminal.local.";

    record Event(String key, List<String> arguments) { }

    static final class Task {
        private final int id;
        private final String name;
        private final boolean translatedName;
        private final boolean shift;
        private final String source;
        private String state;
        private String detail;
        private int core;
        private int step;
        private final int total;
        private int spent;
        private final List<Event> events = new ArrayList<>();

        private Task(int id, String name, boolean translatedName, boolean shift, String state,
                     String detail, int core, int step, int total, int spent, String source) {
            this.id = id;
            this.name = name;
            this.translatedName = translatedName;
            this.shift = shift;
            this.state = state;
            this.detail = detail;
            this.core = core;
            this.step = step;
            this.total = total;
            this.spent = spent;
            this.source = source;
            log("created");
        }

        int id() { return id; }
        String name() { return name; }
        boolean translatedName() { return translatedName; }
        boolean shift() { return shift; }
        String source() { return source; }
        String state() { return state; }
        String detailKey() { return detail; }
        int core() { return core; }
        int step() { return step; }
        int total() { return total; }
        int spent() { return spent; }
        List<Event> events() { return List.copyOf(events); }
        boolean occupiesCore() { return core > 0 && List.of("running", "waiting", "attention").contains(state); }
        boolean canStart() { return List.of("stopped", "completed", "cancelled").contains(state); }

        String primaryAction() {
            return switch (state) {
                case "running", "waiting" -> "pause";
                case "paused" -> "continue";
                case "stopped", "completed", "cancelled" -> "start";
                default -> "select";
            };
        }

        List<String> actions() {
            if (List.of("running", "waiting", "attention").contains(state)) return List.of("pause", "stop", "log");
            return switch (state) {
                case "paused" -> List.of("continue", "stop", "log");
                case "queued" -> List.of("stop", "log");
                case "stopped", "cancelled" -> List.of("start", "edit", "log");
                case "completed" -> List.of("start", "log");
                default -> List.of("log");
            };
        }

        private void log(String action, String... arguments) {
            if (events.size() == 64) events.removeFirst();
            events.add(new Event(PREFIX + "log." + action, List.of(arguments)));
        }
    }

    private final List<Task> tasks = new ArrayList<>();
    private final Deque<Task> queue = new ArrayDeque<>();
    private int serial;
    private long deployed = 0xffffL;
    boolean deployed(int number) { return number >= 1 && number <= 64 && (deployed & (1L << (number - 1))) != 0; }

    DollLocalTasks(String exampleSource) {
        sample("restock", false, "running", "demo.step.put", 1, 2, 3, 38, exampleSource);
        sample("patrol", true, "running", "demo.step.move", 2, 3, 4, 124, exampleSource);
        sample("deliver", false, "attention", "demo.step.check", 5, 2, 3, 16, exampleSource);
        sample("waiting", true, "waiting", "demo.step.wait", 6, 1, 2, 64, exampleSource);
        sample("paused", false, "stopped", "local.detail.ready", 0, 0, 3, 0, exampleSource);
        sample("clean", false, "paused", "local.detail.paused", 0, 2, 4, 26, exampleSource);
        sample("unstarted", true, "stopped", "local.detail.ready", 0, 0, 5, 0, exampleSource);
        sample("completed", false, "completed", "demo.step.done", 0, 3, 3, 32, exampleSource);
        sample("backup", false, "running", "demo.step.move", 9, 1, 3, 12, exampleSource);
    }

    private void sample(String name, boolean shift, String state, String detail, int core, int step,
                        int total, int spent, String source) {
        Task task = new Task(serial++, "gui.gensokyou.doll_terminal.demo." + name, true, shift, state,
                "gui.gensokyou.doll_terminal." + detail, core, step, total, spent, source);
        if (!state.equals("stopped")) task.log("sample");
        tasks.add(task);
    }

    List<Task> all() { return List.copyOf(tasks); }
    Task find(int id) { return tasks.stream().filter(task -> task.id == id).findFirst().orElse(null); }
    int coreCount() { return Long.bitCount(deployed); }
    int busyCount() { return (int) tasks.stream().filter(Task::occupiesCore).count(); }
    int idleCount() { return coreCount() - busyCount(); }
    int count(String filter) { return (int) tasks.stream().filter(task -> matches(task.state, filter)).count(); }
    Task onCore(int number) {
        return tasks.stream().filter(task -> task.occupiesCore() && task.core == number).findFirst().orElse(null);
    }

    void setCoreCount(int count) {
        setDeployment(count >= 64 ? -1L : (1L << Math.max(0, count)) - 1);
    }

    void setDeployment(long mask) {
        if (deployed == mask) return;
        deployed = mask;
        for (Task task : tasks) if (task.occupiesCore() && !deployed(task.core)) {
            task.core = 0;
            task.state = "queued";
            task.detail = PREFIX + "detail.queued";
            task.log("queued");
            if (!queue.contains(task)) queue.addLast(task);
        }
        dispatchQueued();
    }

    Task create(String name, boolean shift, String source, int steps) {
        Task task = new Task(serial++, name, false, shift, "stopped", PREFIX + "detail.ready",
                0, 0, Math.max(1, steps), 0, source);
        tasks.addFirst(task);
        return task;
    }

    boolean act(Task task, String action) {
        if (task == null || !tasks.contains(task)) return false;
        switch (action) {
            case "start" -> {
                if (!task.canStart()) return false;
                task.step = 1;
                task.spent = 0;
                task.events.clear();
                task.log("created");
                assign(task, "started");
            }
            case "continue", "retry" -> {
                if (!(action.equals("retry") ? task.state.equals("attention") : task.state.equals("paused"))) return false;
                assign(task, action.equals("retry") ? "retry" : "continued");
            }
            case "pause" -> {
                if (!List.of("running", "waiting", "attention", "queued").contains(task.state)) return false;
                pause(task);
                dispatchQueued();
            }
            case "stop" -> {
                if (!List.of("running", "waiting", "attention", "queued", "paused").contains(task.state)) return false;
                task.state = "cancelled";
                task.core = 0;
                queue.remove(task);
                task.detail = PREFIX + "detail.cancelled";
                task.log("stopped");
                dispatchQueued();
            }
            default -> { return false; }
        }
        return true;
    }

    int pauseAll() {
        int changed = 0;
        for (Task task : tasks) if (List.of("running", "waiting", "queued").contains(task.state)) {
            pause(task);
            changed++;
        }
        return changed;
    }

    boolean canPauseAll() {
        return tasks.stream().anyMatch(task -> List.of("running", "waiting", "queued").contains(task.state));
    }

    private void pause(Task task) {
        queue.remove(task);
        task.state = "paused";
        task.core = 0;
        task.detail = PREFIX + "detail.paused";
        task.log("paused");
    }

    private void assign(Task task, String action) {
        int idle = task.occupiesCore() ? task.core : firstIdle();
        task.core = idle;
        task.state = idle > 0 ? "running" : "queued";
        if (idle > 0) queue.remove(task);
        else if (!queue.contains(task)) queue.addLast(task);
        task.detail = PREFIX + "detail." + (idle > 0 ? action : "queued");
        task.log(idle > 0 ? action : "queued", Integer.toString(idle));
    }

    private int firstIdle() {
        for (int core = 1; core <= 64; core++) if (deployed(core) && onCore(core) == null) return core;
        return 0;
    }

    private void dispatchQueued() {
        while (!queue.isEmpty() && firstIdle() > 0) {
            Task task = queue.removeFirst();
            if (!task.state.equals("queued")) continue;
            assign(task, "dispatched");
        }
    }

    static boolean matches(String state, String filter) {
        return switch (filter) {
            case "running" -> state.equals("running") || state.equals("waiting");
            case "stopped" -> state.equals("stopped") || state.equals("cancelled");
            case "all" -> true;
            default -> state.equals(filter);
        };
    }
}
