package com.bitsson.gensokyou.client.screen;

import com.bitsson.gensokyou.ritual.doll.DollTaskGraph;
import com.bitsson.gensokyou.Gensokyou;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/** Native two-page terminal for the existing v1 doll score. */
public final class DollEditorScreen extends Screen {
    private static final int INK = 0xff503c29;
    private static final int MUTED = 0xff735d46;
    private static final int PAPER = 0xfff7f0df;
    private static final int SURFACE = 0xfffffaee;
    private static final int GOLD = 0xffbb9453;
    private static final int VIOLET = 0xff78568b;
    private static final int GREEN = 0xff396c43;
    private static final String[] FILTERS = {"all", "attention", "running", "queued", "paused", "stopped", "completed"};
    private static final String[] AVATARS = {"red", "blue", "green", "gold", "pink", "violet"};

    private enum Page { TASKS, EDITOR }
    private enum Overlay { NONE, LIBRARY, SETTINGS, DIRECTORY, DETAIL }
    private enum ButtonStyle { NORMAL, PRIMARY, TAB, TASK }
    private record Box(int x, int y, int w, int h) {
        boolean contains(double px, double py) { return px >= x && px < x + w && py >= y && py < y + h; }
    }

    private static final Map<String, int[]> ART_SIZE = Map.ofEntries(
            Map.entry("identity", new int[]{136, 42}), Map.entry("global-state", new int[]{138, 46}),
            Map.entry("tab-task", new int[]{62, 32}), Map.entry("tab-editor", new int[]{66, 32}),
            Map.entry("stained-glass", new int[]{162, 45}), Map.entry("header-cloth", new int[]{64, 12}),
            Map.entry("header-drapery", new int[]{148, 40}), Map.entry("rainbow-valance", new int[]{166, 53}),
            Map.entry("frame-library", new int[]{129, 88}), Map.entry("frame-directory", new int[]{130, 88}),
            Map.entry("frame-settings", new int[]{156, 86}), Map.entry("frame-detail", new int[]{155, 88}),
            Map.entry("stage", new int[]{264, 172}), Map.entry("canvas-paper", new int[]{114, 64}),
            Map.entry("star-chart", new int[]{110, 137}), Map.entry("paper", new int[]{85, 29}),
            Map.entry("button", new int[]{58, 28}), Map.entry("button-primary", new int[]{124, 39}),
            Map.entry("button-new", new int[]{102, 32}), Map.entry("button-stop", new int[]{76, 26}),
            Map.entry("task-button", new int[]{96, 24}), Map.entry("task-button-pause", new int[]{96, 24}),
            Map.entry("task-button-start", new int[]{96, 24}), Map.entry("task-button-stop", new int[]{96, 24}),
            Map.entry("task-button-selected", new int[]{96, 24}), Map.entry("card-action", new int[]{130, 120}),
            Map.entry("card-storage", new int[]{132, 120}), Map.entry("card-value", new int[]{114, 80}),
            Map.entry("start", new int[]{112, 84}), Map.entry("end", new int[]{88, 32}),
            Map.entry("summary-running", new int[]{132, 54}), Map.entry("summary-idle", new int[]{128, 54}),
            Map.entry("summary-attention", new int[]{132, 52}), Map.entry("task-stand-idle", new int[]{36, 36}),
            Map.entry("task-stand-busy", new int[]{36, 36}), Map.entry("portrait-frame", new int[]{28, 29}),
            Map.entry("core-tray", new int[]{202, 57}), Map.entry("badge-running", new int[]{52, 28}),
            Map.entry("badge-waiting", new int[]{57, 28}), Map.entry("badge-attention", new int[]{60, 28}),
            Map.entry("badge-paused", new int[]{56, 26}), Map.entry("badge-completed", new int[]{56, 26}),
            Map.entry("badge-stopped", new int[]{57, 26}), Map.entry("medal-gold", new int[]{23, 31}),
            Map.entry("medal-green", new int[]{23, 31}), Map.entry("medal-red", new int[]{23, 31}),
            Map.entry("medal-blue", new int[]{23, 31}), Map.entry("medal-violet", new int[]{23, 31}),
            Map.entry("avatar-doll-red", new int[]{18, 32}), Map.entry("avatar-doll-blue", new int[]{18, 32}),
            Map.entry("avatar-doll-green", new int[]{18, 32}), Map.entry("avatar-doll-gold", new int[]{18, 32}),
            Map.entry("avatar-doll-pink", new int[]{18, 32}), Map.entry("avatar-doll-violet", new int[]{18, 32}),
            Map.entry("search", new int[]{151, 26}), Map.entry("spool", new int[]{37, 31}),
            Map.entry("glyph-take", new int[]{14, 16}), Map.entry("glyph-put", new int[]{15, 15}),
            Map.entry("glyph-move", new int[]{15, 16}), Map.entry("glyph-wait", new int[]{15, 16}),
            Map.entry("glyph-notify", new int[]{15, 16}), Map.entry("avatar-red", new int[]{18, 32}),
            Map.entry("avatar-blue", new int[]{18, 32}), Map.entry("avatar-green", new int[]{18, 32}),
            Map.entry("avatar-gold", new int[]{18, 32}), Map.entry("avatar-pink", new int[]{18, 32}),
            Map.entry("avatar-violet", new int[]{18, 32})
    );

    private final boolean preview;
    private final DollTerminalTasks localTasks;
    private DollTerminalConnection connection;
    private final Map<Integer, ItemStack> dollDetails = new HashMap<>();
    private int selectedDoll;
    private record Detail(DollTerminalTasks.Task task, UUID request, String action) {
        boolean matches(DollTerminalTasks.Task current) {
            return action.equals("graph") ? task.sameDefinition(current) : task.sameRevision(current);
        }
    }
    private Detail requestedGraph, pendingGraph;
    private Detail routeRequest;
    private List<DollTaskGraph.Move> actualRoute;
    private DollGraph routeGraph;
    private long routeRounds;
    private DollVariableDialog launch;
    private DollTerminalTasks.Task launching;
    private UUID startRequest;
    private DollFlowPreview flowPreview;
    private DollTerminalTasks.Task editing, deleting, viewingRecord;
    private UUID submitting, committedTask;
    private long committedRevision;
    private int deleteIndex;
    private boolean creatingAfterSave;
    private String commitCode = "", editError = "";
    private enum Prompt { DELETE, DISCARD, CLOSE, COPY, RELOAD }
    private Prompt prompt;
    private boolean confirmFocused;
    private EditBox copyName;
    private boolean childScreen;
    private boolean closing;
    private record TaskHit(Box box, Box region, int taskId, String action) { }
    private record CoreHit(Box box, int number) { }
    private final List<TaskHit> taskHits = new ArrayList<>();
    private final List<CoreHit> coreHits = new ArrayList<>();
    private Box taskDetailScrollBox;
    private Box allCoresHit;
    private Box previousCores, nextCores;
    private int pointerX, pointerY;
    private boolean searchChanged;
    private int taskDetailContentHeight;
    private int taskDirectoryScroll;
    private Box taskDirectoryScrollBox;
    private long taskNoticeUntil;
    private record InputSurface(Box box, Box clip) { }
    private final Map<AbstractWidget, Box> widgetClips = new HashMap<>();
    private final List<InputSurface> inputBoxes = new ArrayList<>();
    private Box buildingClip;

    private Page page = Page.EDITOR;
    private Overlay overlay = Overlay.NONE;
    private int outerX, outerY, outerW, outerH, headerH, bodyTop, bodyBottom, footerY;
    private Box libraryBox, canvasBox, settingsBox, taskDirectoryBox, taskCenterBox, taskDetailBox, taskStandBox, taskListBox;
    private EditBox taskSearch;
    private int taskScroll, dollScroll, detailScroll;
    private int selectedTask = 2;
    private int taskFilter;
    private int previewDollCount = 16, standCount = 64;
    private final BlockPos terminalPos;
    private List<BlockPos> stands = List.of();
    private String hint = "";
    private String currentTaskQuery = "";
    private boolean fullLayout;
    private boolean desktopLayout;
    private DollTerminalArt desktopArt;
    private final Map<Page, Overlay> pagePanels = new java.util.EnumMap<>(Page.class);
    private final DollGraphEditor graphEditor;
    private final Map<Integer, String> taskGraphs = new HashMap<>();

    public DollEditorScreen(BlockPos core, int revision, String program) {
        this(core, revision, program, (ignoredProgram, ignoredDispatch) -> {}, false);
    }

    public DollEditorScreen(BlockPos core, int revision, String program, BiConsumer<String, Boolean> submit) {
        this(core, revision, program, submit, false);
    }

    public DollEditorScreen(BlockPos core, int revision, String program, BiConsumer<String, Boolean> submit, boolean preview) {
        super(Component.translatable("gui.gensokyou.doll_terminal.title"));
        this.preview = preview;
        terminalPos = core.immutable();
        this.localTasks = new DollTerminalTasks(preview, preview ? new DollScore(program).doc.toString() : "");
        this.graphEditor = new DollGraphEditor(core, program, preview, this::createGraphTask, () -> {
            overlay = Overlay.NONE;
            pagePanels.put(Page.EDITOR, Overlay.NONE);
        });
    }

    public DollEditorScreen(com.bitsson.gensokyou.network.DollWorkshopStatePayload opened) {
        this(opened.pos(), 0, com.bitsson.gensokyou.ritual.doll.DollTaskGraph.blank());
        connection = new DollTerminalConnection(opened);
        localTasks.apply(connection.summary);
        standCount = connection.summary.getAsJsonArray("stands").size();
        selectedTask = -1;
        graphEditor.live(opened.dimension(), this::editorStatus, this::editorAction);
        graphEditor.capabilities(connection.summary);
    }

    public void receive(com.bitsson.gensokyou.network.DollWorkshopStatePayload payload) {
        if (connection == null || !connection.valid || !connection.matches(payload)) return;
        var command = connection.pending(payload.request());
        if (payload.kind().equals("ack") && command == null
                || !payload.code().isBlank() && (payload.kind().equals("task") || payload.kind().equals("record"))) {
            // Read failures and duplicate receipts can arrive after a new selection or definition.
            if (requestedGraph != null && requestedGraph.request.equals(payload.request())) requestedGraph = null;
            if (routeRequest != null && routeRequest.request.equals(payload.request())) setTaskNotice(liveText("detail_size"));
            if (pendingGraph != null && pendingGraph.request.equals(payload.request())) {
                pendingGraph = null;
                setTaskNotice(liveText(payload.code().equals("detail_size") ? "detail_size" : "run_conflict"));
            }
            return;
        }
        JsonObject data = JsonParser.parseString(payload.json()).getAsJsonObject();
        if (payload.kind().equals("update") && !connection.applySummary(payload.sequence(), data)) return;
        connection.receive(payload);
        if (!payload.code().isBlank() && !payload.kind().equals("ack")) { connection.notice = payload.code(); setTaskNotice(connection.statusText()); }
        if (payload.kind().equals("invalid")) {
            launch = graphEditor.variables = null; startRequest = null;
            committedTask = submitting = null; creatingAfterSave = false; prompt = null; flowPreview = null; pendingGraph = requestedGraph = null;
            graphEditor.access(false); setTaskNotice(connection.statusText()); return;
        }
        if (payload.kind().equals("update")) {
            localTasks.apply(data); standCount = data.getAsJsonArray("stands").size();
            if (launch != null && startRequest == null && !launching.sameRevision(localTasks.find(launching.id()))) {
                launch = null; setTaskNotice(liveText("run_conflict"));
            }
            dollDetails.entrySet().removeIf(entry -> {
                var stand = localTasks.stand(entry.getKey());
                var identity = entry.getValue().get(com.bitsson.gensokyou.registry.ModDataComponents.DOLL_IDENTITY.get());
                return stand == null || !stand.has("id") || identity == null
                        || !identity.id().toString().equals(stand.get("id").getAsString());
            });
            if (selectedDoll > 0) requestDoll(selectedDoll);
            graphEditor.capabilities(data);
            if (requestedGraph != null && !requestedGraph.matches(localTasks.find(selectedTask))) requestedGraph = null;
            if (flowPreview != null && !flowPreview.current(localTasks)) closeFlowPreview();
            if (viewingRecord != null && !viewingRecord.sameRevision(localTasks.find(viewingRecord.id()))) exitEditor();
            if (pendingGraph != null && !pendingGraph.matches(localTasks.find(pendingGraph.task.id()))) {
                pendingGraph = null;
                setTaskNotice(liveText("run_conflict"));
            }
            if (editing != null && !busy()) graphEditor.stale(!editing.sameRevision(localTasks.find(editing.id())));
            if (deleting != null && !busy() && !deleting.sameRevision(localTasks.find(deleting.id()))) {
                prompt = null; deleting = null; setTaskNotice(liveText("run_conflict"));
            }
            if (data.get("draftRevision").getAsLong() > connection.draftRevision && !connection.conflict && !connection.saving())
                connection.send("draft", com.bitsson.gensokyou.network.DollWorkshopSubmitPayload.NONE, 0, "");
            updateTaskWidgets();
            finishCommit();
        } else if (payload.kind().equals("draft") && data.has("graph")) {
            String graph = data.get("graph").getAsString(); long revision = data.get("revision").getAsLong();
            if (revision < connection.draftRevision || connection.saving() || connection.draftLoaded && revision == connection.draftRevision) return;
            boolean clean = !connection.draftLoaded || (graphEditor.detached() || !graphEditor.inputActive()) && graphEditor.draftSnapshot().equals(connection.confirmed);
            if (!supported(graph, false)) {
                connection.conflict = true; connection.notice = "graph_version";
            } else if (clean && !connection.conflict) {
                graphEditor.remoteDraft(graph); connection.confirmed = graphEditor.draftSnapshot(); connection.observed = connection.confirmed;
                connection.draftRevision = revision; connection.notice = "saved";
            } else if (revision > connection.draftRevision && connection.draftLoaded) {
                connection.conflict = true; connection.notice = "conflict";
            }
            connection.draftLoaded = true;
            if (data.has("reason") && !data.get("reason").getAsString().isBlank()) connection.notice = data.get("reason").getAsString();
        } else if ((payload.kind().equals("task") || payload.kind().equals("record")) && data.has("id")) {
            var task = localTasks.find(selectedTask);
            if (task == null || !task.serverId().toString().equals(data.get("id").getAsString())) return;
            boolean record = payload.kind().equals("record");
            boolean route = record && routeRequest != null && routeRequest.request.equals(payload.request());
            Detail request = route ? routeRequest : record ? pendingGraph : requestedGraph;
            if (request == null || !request.request.equals(payload.request()) || !request.matches(task)
                    || record != request.action.equals("record")
                    || data.get("version").getAsInt() != (record ? task.runVersion() : task.version())
                    || record && (data.get("rev").getAsLong() != task.revision()
                    || !java.util.Objects.equals(data.get("execution"), localTasks.run(task).get("execution")))) return;
            String graph = data.get("graph").getAsString();
            if (route) {
                var document = DollTaskGraph.stored(graph, true);
                String inputs = data.has("inputs") ? data.get("inputs").getAsString() : "";
                var overrides = inputs.isEmpty() ? Map.<String, com.bitsson.gensokyou.ritual.doll.DollValue>of() : document.variables().overrides(inputs, false);
                if (!document.conditional()) actualRoute = document.movement(overrides);
                else {
                    routeGraph = DollGraph.read(graph);
                    routeGraph.overrides = overrides;
                    routeGraph.readObservations(data.getAsJsonArray("observations"));
                    routeGraph.readSensors(data);
                    var moves = new ArrayList<DollTaskGraph.Move>();
                    for (var id : routeGraph.steps()) {
                        var node = routeGraph.node(id);
                        if (!node.kind.equals("move")) continue;
                        var target = routeGraph.targetAtStep(node);
                        if (target != null) moves.add(new DollTaskGraph.Move(id, target));
                    }
                    actualRoute = List.copyOf(moves);
                }
                return;
            }
            if (!record) { requestedGraph = null; localTasks.graph(task.serverId(), graph); }
            if (pendingGraph == null || !pendingGraph.request.equals(payload.request()) || !pendingGraph.matches(task)) return;
            String action = pendingGraph.action; pendingGraph = null;
            if (graph.isBlank()) { setTaskNotice(liveText("legacy")); return; }
            if (record) {
                viewingRecord = task;
                graphEditor.open(graph, task.name(), true);
                if (data.has("inputs") && !data.get("inputs").getAsString().isEmpty())
                    graphEditor.actualValues(DollTaskGraph.stored(graph, true).variables().overrides(data.get("inputs").getAsString(), false));
                if (data.has("observations")) graphEditor.observations(data.getAsJsonArray("observations"));
                graphEditor.readings(data);
                graphEditor.executionStep(data.get("step").getAsInt());
                if (data.has("readings")) graphEditor.sensorSummary(() -> sensorSummary(data) + "\n" + recordSummary(data));
                else {
                    String observations = graphEditor.observationText();
                    graphEditor.recordSummary(observations.isBlank() ? recordSummary(data) : observations + "\n" + recordSummary(data));
                }
                page = Page.EDITOR; overlay = Overlay.NONE; refreshWidgets();
            } else if (action.equals("start")) start(task);
            else openTaskGraph(selectedTask, task.name(), action.equals("edit"));
        } else if (payload.kind().equals("doll") && data.has("slot")) {
            int number = data.get("slot").getAsInt() + 1;
            var stand = localTasks.stand(number);
            if (stand != null && stand.has("id") && stand.get("id").getAsString().equals(data.get("id").getAsString())) dollDetails.put(number, payload.doll());
        } else if (payload.kind().equals("ack")) {
            String notice = connection.statusText();
            int separator = payload.code().indexOf(':');
            if (separator > 0) {
                String[] parts = payload.code().split(":");
                String node = parts.length > 1 ? parts[1] : "";
                String source = switch (command.operation()) {
                    case "save", "create", "update" -> command.data();
                    case "start", "start_inputs", "retry" -> {
                        var task = localTasks.find(selectedTask);
                        yield task != null && command.task().equals(task.serverId()) ? localTasks.graph(selectedTask) : "";
                    }
                    default -> "";
                };
                String code = parts[0];
                if (code.equals("expr_index") && parts.length >= 4)
                    notice = liveText(code, parts[parts.length - 2], parts[parts.length - 1]);
                else if (code.equals("value_list") && parts.length >= 3) notice = "#" + parts[2] + " · " + liveText(code);
                else notice = liveText(code);
                if (!source.isBlank()) {
                    int index = DollGraph.read(source).steps().indexOf(node);
                    if (index >= 0) notice = liveText("step_error", index + 1, notice);
                }
            }
            setTaskNotice(notice);
            if (payload.request().equals(startRequest)) {
                startRequest = null;
                if (payload.code().equals("accepted") || !launching.sameRevision(localTasks.find(launching.id()))) launch = null;
                else if (launch != null) launch.rejected(notice);
            }
            if (payload.request().equals(submitting)) {
                submitting = null;
                if (List.of("created", "updated", "deleted").contains(payload.code())) {
                    committedTask = UUID.fromString(data.get("task").getAsString());
                    committedRevision = data.get("stateRevision").getAsLong(); commitCode = payload.code();
                    finishCommit();
                } else {
                    prompt = null; deleting = null; editError = notice;
                    if (editing != null) graphEditor.stale(!editing.sameRevision(localTasks.find(editing.id())));
                }
            }
        }
    }

    private boolean busy() { return submitting != null || committedTask != null || creatingAfterSave; }

    private String editorStatus() {
        if (!connection.valid) return liveText("access_expired");
        if (busy()) return liveText("saving");
        if (editing == null) return connection.draftLoaded && !connection.saving() && !connection.conflict
                && graphEditor.draftSnapshot().equals(connection.confirmed) && !connection.notice.equals("library_full")
                ? liveText("saved") : connection.statusText();
        if (!editing.sameRevision(localTasks.find(editing.id()))) return liveText("run_conflict");
        if (!editError.isEmpty()) return editError;
        return graphEditor.changedOriginal() ? liveText("modified") : "";
    }

    private void finishCommit() {
        if (committedTask == null || connection.summary.get("revision").getAsLong() < committedRevision) return;
        var selected = localTasks.all().stream().filter(t -> committedTask.equals(t.serverId())).findFirst().orElse(null);
        if (commitCode.equals("deleted")) {
            var rows = filteredTasks();
            selectedTask = rows.isEmpty() ? -1 : Integer.parseInt(rows.get(Math.clamp(deleteIndex, 0, rows.size() - 1)));
        } else if (selected != null) {
            selectedTask = selected.id();
            if (!DollLocalTasks.matches(selected.state(), FILTERS[taskFilter])) taskFilter = 0;
            if (!selected.name().toLowerCase(Locale.ROOT).contains(currentTaskQuery.strip().toLowerCase(Locale.ROOT))) currentTaskQuery = "";
        }
        selectedDoll = detailScroll = 0;
        prompt = null; deleting = null; committedTask = null;
        exitEditor();
        setTaskNotice(commitCode.equals("updated") && selected != null ? liveText("saved_name", selected.name()) : liveText(commitCode));
    }

    private void exitEditor() {
        graphEditor.leave();
        if (graphEditor.detached()) graphEditor.returnDraft();
        editing = viewingRecord = null; editError = ""; pendingGraph = null;
        page = Page.TASKS; overlay = Overlay.NONE; refreshWidgets();
    }

    private Detail requestGraph(DollTerminalTasks.Task task) {
        if (requestedGraph == null || !requestedGraph.matches(task)) {
            requestedGraph = new Detail(task, connection.send("task", task.serverId(), 0, "", task.version()), "graph");
        }
        return requestedGraph;
    }

    private void closeFlowPreview() {
        if (flowPreview == null) return;
        flowPreview = null;
        setFocused(null);
        setDragging(false);
    }

    private void updateTaskWidgets() {
        if (page != Page.TASKS || taskListBox == null) return;
        int previousSelection = selectedTask, previousScroll = taskScroll;
        syncSelection();
        if (selectedTask == previousSelection) {
            int shown = Math.max(1, (taskListBox.h() - 4) / taskRowHeight());
            taskScroll = Math.clamp(previousScroll, 0, Math.max(0, filteredTasks().size() - shown));
        }
        for (var child : children()) if (child instanceof net.minecraft.client.gui.components.AbstractWidget widget
                && widget.getMessage().getString().equals(tr("gui.gensokyou.doll_terminal.pause_all", "全部暂停")))
            widget.active = connection.valid && localTasks.canPauseAll();
        for (var child : List.copyOf(children())) if (child instanceof TaskDetailButton) removeWidget(child);
        buildTaskDetailWidgets(true);
    }

    private static String liveText(String code, Object... args) {
        return Component.translatable("gui.gensokyou.doll_terminal.live." + code, args).getString();
    }

    private static String runLabel(String status) { return liveText("run." + status.toLowerCase(Locale.ROOT)); }

    private static String recordSummary(JsonObject data) {
        String base = liveText("record_summary", runLabel(data.get("status").getAsString()), data.get("step").getAsInt(),
                data.get("total").getAsInt(), data.get("spent").getAsLong(), data.get("rounds").getAsLong());
        if (!data.has("frames")) return base;
        var lines = new ArrayList<String>(); lines.add(base);
        for (var raw : data.getAsJsonArray("frames")) {
            var frame = raw.getAsJsonObject();
            if (!frame.get("active").getAsBoolean() && frame.get("call").getAsString().isEmpty()) continue;
            String name = frame.get("name").getAsString();
            String mode = frame.get("mode").getAsString();
            StringBuilder line = new StringBuilder(name);
            if (frame.has("total")) line.append(" · ").append(frame.get("iteration").getAsInt()).append("/").append(frame.get("total").getAsInt());
            else if (mode.equals("while")) line.append(" · ").append(frame.get("iteration").getAsInt()).append("/").append(frame.get("limit").getAsInt());
            if (frame.has("element")) line.append(" · ").append(frame.get("element").getAsString());
            line.append(" › #").append(frame.get("step").getAsInt()).append("/").append(frame.get("steps").getAsInt());
            if (!frame.get("node").getAsString().isEmpty()) line.append(" ").append(frame.get("node").getAsString());
            lines.add(line.toString());
        }
        if (data.has("callLog") && data.getAsJsonArray("callLog").size() > 0) {
            var logs = data.getAsJsonArray("callLog");
            var last = logs.get(logs.size() - 1).getAsJsonObject();
            lines.add(liveText("call_exit", last.get("def").getAsString(), last.get("iterations").getAsInt(), last.get("reason").getAsString()));
        }
        return String.join("\n", lines);
    }

    private static String sensorSummary(JsonObject data) {
        var reason = data.get("reason").getAsString().split(":");
        if (reason.length >= 3) {
            String problem = reason[0].equals("expr_index") && reason.length >= 5
                    ? liveText("expr_index", reason[3], reason[4]) : liveText(reason[0]);
            if (data.has("sensorKind")) problem = DollGraphEditor.title(data.get("sensorKind").getAsString()) + " · " + problem;
            return liveText("step_error", data.get("step").getAsInt(), problem);
        }
        return data.has("readings") ? liveText("sensor_record", data.getAsJsonArray("readings").size(), data.get("readingCount").getAsInt()) : "";
    }

    private void editorAction(String action) {
        if (busy()) return;
        switch (action) {
            case "copy" -> {
                copyName = new DollTerminalEditBox(font, 315, 266, 330, 20, Component.literal(liveText("copy")), 1.1f);
                copyName.setBordered(false); copyName.setTextColor(INK); copyName.setTextShadow(false);
                copyName.setMaxLength(32); copyName.setValue(graphEditor.taskName()); copyName.setFocused(true);
                copyName.setHighlightPos(0); ask(Prompt.COPY);
            }
            case "reload" -> ask(Prompt.RELOAD);
            case "return" -> changePage(Page.TASKS);
            case "create" -> {
                if (!connection.valid || !connection.draftLoaded || connection.conflict) return;
                creatingAfterSave = true;
                advanceDraft();
            }
        }
    }

    private void advanceDraft() {
        if (!creatingAfterSave || connection.saving()) return;
        var source = graphEditor.draftSnapshot();
        if (!source.equals(connection.confirmed)) {
            connection.save(source);
            if (!connection.saving()) creatingAfterSave = false;
            return;
        }
        if (connection.summary.get("draftRevision").getAsLong() < connection.draftRevision) return;
        creatingAfterSave = false;
        submitNew(source);
    }

    private void submitNew(String source) {
        if (DollTaskGraph.bytes(source) > DollTaskGraph.MAX_BYTES) {
            editError = liveText("graph_size"); setTaskNotice(editError);
            if (editing != null) prompt = Prompt.COPY;
            return;
        }
        submitting = connection.send("create", com.bitsson.gensokyou.network.DollWorkshopSubmitPayload.NONE,
                connection.summary.get("revision").getAsLong(), source);
    }

    private void ask(Prompt kind) { prompt = kind; confirmFocused = false; }

    private void answer(boolean confirm) {
        if (busy()) return;
        var kind = prompt;
        if (confirm && kind == Prompt.COPY && copyName.getValue().isBlank()) return;
        prompt = null;
        if (!confirm) { deleting = null; return; }
        switch (kind) {
            case DELETE -> {
                if (connection.valid && deleting.sameRevision(localTasks.find(deleting.id()))) {
                    prompt = kind;
                    submitting = connection.send("delete", deleting.serverId(), deleting.revision(), "", deleting.version());
                } else { deleting = null; setTaskNotice(liveText("run_conflict")); }
            }
            case DISCARD -> exitEditor();
            case CLOSE -> { exitEditor(); onClose(); }
            case RELOAD -> {
                var latest = localTasks.find(editing.id());
                exitEditor();
                if (latest != null) openTaskGraph(latest.id(), latest.name(), latest.manageable());
            }
            case COPY -> {
                var source = JsonParser.parseString(graphEditor.snapshot()).getAsJsonObject();
                source.addProperty("name", copyName.getValue().strip());
                editError = "";
                if (connection.valid) submitNew(source.toString());
            }
        }
    }

    private static final Box CANCEL = new Box(330, 325, 143, 32), CONFIRM = new Box(487, 325, 143, 32);
    private void drawPrompt(GuiGraphics g, int mouseX, int mouseY, float tick) {
        g.pose().pushPose(); g.pose().translate(0, 0, 450);
        g.fill(0, 0, outerW, outerH, 0x91302430);
        g.fill(274, 157, 686, 382, SURFACE); g.renderOutline(274, 157, 412, 225, GOLD);
        g.renderOutline(279, 162, 402, 215, GOLD);
        g.fill(305, 209, 655, 210, 0xffddc9a5); g.fill(305, 308, 655, 309, 0xffddc9a5);
        String title, secondary = "cancel", primary;
        if (prompt == Prompt.DELETE) {
            title = liveText("remove_name", deleting.name()); primary = "remove_confirm";
            centered(g, liveText("remove_shared"), 292, 240, 376, INK, false, 1.2f);
            centered(g, liveText(deleting.runVersion() > 0 ? "remove_record" : "remove_only"), 292, 270, 376, 0xffaa3322, false, 1.12f);
        } else if (prompt == Prompt.COPY) {
            title = liveText("copy"); primary = "create_copy";
            centered(g, liveText("copy_name"), 300, 233, 360, MUTED, false, 1.1f);
            g.renderOutline(309, 260, 342, 28, GOLD); copyName.render(g, mouseX, mouseY, tick);
            if (!editError.isBlank()) centered(g, editError, 305, 299, 350, 0xffaa3322, false, 1.0f);
        } else {
            boolean reload = prompt == Prompt.RELOAD;
            title = liveText(reload ? "run_conflict" : "modified"); secondary = "continue_edit";
            primary = reload ? "reload" : "discard";
            centered(g, liveText(reload ? "reload_hint" : "discard_hint"), 294, 252, 372, INK, false, 1.1f);
        }
        centered(g, title, 290, 181, 380, INK, true, 1.35f);
        drawTaskAction(g, CANCEL, liveText(secondary), "task-button");
        drawTaskAction(g, CONFIRM, liveText(busy() ? "saving" : primary), prompt == Prompt.COPY ? "task-button-start" : "task-button-stop");
        var focus = confirmFocused ? CONFIRM : CANCEL;
        g.renderOutline(focus.x() - 3, focus.y() - 3, focus.w() + 6, focus.h() + 6, VIOLET);
        g.pose().popPose();
    }

    private void createGraphTask(String name, boolean shift) {
        if (connection != null) {
            if (busy() || !connection.valid) return;
            if (editing != null) {
                if (!editing.sameRevision(localTasks.find(editing.id()))) { editorAction("reload"); return; }
                submitting = connection.send("update", editing.serverId(), editing.revision(), graphEditor.snapshot(), editing.version());
            } else editorAction("create");
            return;
        }
        String snapshot = graphEditor.snapshot();
        int id = createLocalTask(name, shift);
        taskGraphs.put(id, snapshot);
    }

    /** Immutable serialized snapshot, suitable for a local task's execution version. */
    public String graphSnapshot() { return graphEditor.snapshot(); }

    /** The live definition opens over the list for viewing, or in the editor for updates. */
    public void openTaskGraph(int id, String name, boolean edit) {
        if (connection != null) {
            var task = localTasks.find(id); if (task == null) return;
            if (edit && !task.manageable()) { setTaskNotice(liveText("run_conflict")); return; }
            selectedTask = id; selectedDoll = 0;
            String source = localTasks.graph(id);
            if (source.isBlank()) {
                pendingGraph = new Detail(task, requestGraph(task).request, edit ? "edit" : "graph");
                setTaskNotice(liveText("loading")); return;
            }
            pendingGraph = null;
            if (!task.legacy() && !supported(source, true)) { setTaskNotice(liveText("graph_version")); return; }
            if (!edit) {
                flowPreview = new DollFlowPreview(task, source);
                setFocused(null);
                setDragging(false);
                return;
            }
            editing = task; editError = "";
            graphEditor.open(source, name, false);
            page = Page.EDITOR; overlay = Overlay.NONE; refreshWidgets(); return;
        }
        String snapshot = taskGraphs.computeIfAbsent(id, ignored -> {
            String source = localTaskSource(id);
            try {
                if (JsonParser.parseString(source).getAsJsonObject().has("nodes")) return source;
            } catch (RuntimeException ignoredSource) { }
            return DollGraph.example().json();
        });
        graphEditor.open(snapshot, name, !edit);
        if (!edit) graphEditor.executionStep(localTaskStep(id));
        page = Page.EDITOR;
        overlay = Overlay.NONE;
        pagePanels.put(Page.EDITOR, Overlay.NONE);
        refreshWidgets();
    }

    public void newGraphDraft() {
        if (connection == null) graphEditor.newDraft();
        pendingGraph = null;
        page = Page.EDITOR;
        overlay = Overlay.NONE;
        pagePanels.put(Page.EDITOR, Overlay.NONE);
        refreshWidgets();
    }

    /** Used only by the opt-in client preview to inspect each task-pool size. */
    public void previewSetDollCount(int count) {
        if (!preview) return;
        previewDollCount = Math.clamp(count, 0, 64);
        long mask = previewDollCount == 64 ? -1L : (1L << previewDollCount) - 1;
        // Exercise holes between occupied stands in the local preview.
        if (previewDollCount == 16) mask ^= (1L<<2) | (1L<<7) | (1L<<17) | (1L<<23);
        localTasks.setDeployment(mask);
    }

    /** Selects a preview step without altering its v1 structure. */
    public void previewSelectFirstStep() {
        if (!preview) return;
        graphEditor.selectFirst();
    }

    /** Used only by the opt-in client preview to select the task-manager page. */
    public void previewSelectTasks() {
        if (!preview) return;
        page = Page.TASKS;
        selectedTask = 2;
        overlay = Overlay.NONE;
        if (minecraft != null && minecraft.screen == this) refreshWidgets();
    }

    public void previewOpenLibrary() {
        if (!preview) return;
        page = Page.EDITOR;
        overlay = Overlay.LIBRARY;
        if (minecraft != null && minecraft.screen == this) refreshWidgets();
    }

    public void previewOpenTaskDetail() {
        if (!preview) return;
        page = Page.TASKS;
        if (localTasks.find(selectedTask) == null) selectedTask = 2;
        overlay = Overlay.DETAIL;
        if (minecraft != null && minecraft.screen == this) refreshWidgets();
    }

    public void previewOpenTaskDirectory() {
        if (!preview) return;
        page = Page.TASKS;
        overlay = Overlay.DIRECTORY;
        if (minecraft != null && minecraft.screen == this) refreshWidgets();
    }

    /** Exercises the real widget handlers in the opt-in client acceptance run. */
    public boolean previewClickHeader(String key) {
        if (!preview) return false;
        if (width < 384 && key.startsWith("open_")) key += "_compact";
        String expected = tr("gui.gensokyou.doll_terminal." + key, key);
        return previewClickButtonText(expected);
    }

    public boolean previewClickEditorGroup(int index) {
        if (!preview || index < 0 || index > 1) return false;
        graphEditor.setCategory(index);
        return true;
    }

    public boolean previewSearchPalette(String query) {
        if (!preview) return false;
        graphEditor.setSearch(query);
        return true;
    }

    public boolean previewClickPaletteCard(String operation) {
        return preview && graphEditor.clickPalette(operation);
    }

    public boolean previewClickUndo() {
        if (!preview) return false;
        graphEditor.undo();
        return true;
    }

    public boolean previewSearchTasks(String query) {
        if (!preview) return false;
        currentTaskQuery = query;
        if (taskSearch != null) taskSearch.setValue(query);
        else refreshWidgets();
        return true;
    }

    public boolean previewClickTaskRow(int visibleIndex) {
        if (!preview || taskListBox == null || visibleIndex < 0) return false;
        int x = taskListBox.x() + Math.min(20, taskListBox.w() / 2);
        int y = taskListBox.y() + 4 + visibleIndex * taskRowHeight() + 12;
        return clickAt(x, y);
    }

    public boolean previewClickTaskFilter(String filter) {
        if (!preview) return false;
        int index = java.util.Arrays.asList(FILTERS).indexOf(filter);
        if (index < 0) return false;
        return previewClickButtonText(taskFilterLabel(index));
    }

    public boolean previewClickComposeNewTask() {
        if (!preview) return false;
        return previewClickButtonText(tr("gui.gensokyou.doll_terminal.new_task", "＋ 编排新任务"));
    }

    public int previewVisibleTaskCount() { return preview ? filteredTasks().size() : 0; }
    public int previewVisibleCardCount() {
        return preview ? graphEditor.paletteCount() : 0;
    }
    public int previewStepCount() {
        return preview ? graphEditor.cardCount() : 0;
    }
    public int previewSelectedTask() { return preview ? selectedTask : -1; }
    public String previewDraftJson() { return preview ? graphEditor.snapshot() : ""; }

    public record PreviewPoint(double x, double y) { }
    public record PreviewGraphView(double zoom, String search, Map<String, PreviewPoint> controls,
                                   Map<String, PreviewPoint> cards, Map<String, PreviewPoint> ports,
                                   Map<String, List<PreviewPoint>> wires) { }

    /** Read-only hit coordinates and last rendered wire paths for the opt-in input probe. */
    public PreviewGraphView previewGraphView() {
        if (!preview || page != Page.EDITOR) throw new IllegalStateException("Graph preview is not active");
        return graphEditor.previewView();
    }

    private boolean previewClickButtonText(String expected) {
        if (page == Page.EDITOR && graphEditor.clickText(expected)) return true;
        for (var renderable : renderables) {
            if (renderable instanceof TerminalButton button && button.visible
                    && button.getMessage().getString().equals(expected)) return click(button);
        }
        return false;
    }

    private boolean click(TerminalButton button) {
        if (!button.active) {
            clickAt(button.getX() + button.getWidth() / 2.0, button.getY() + button.getHeight() / 2.0);
            return false;
        }
        return clickAt(button.getX() + button.getWidth() / 2.0, button.getY() + button.getHeight() / 2.0);
    }

    public PreviewPoint previewMousePoint(PreviewPoint designPoint) {
        return new PreviewPoint(viewport.mouseX(designPoint.x()), viewport.mouseY(designPoint.y()));
    }

    private boolean clickAt(double x, double y) {
        x = viewport.mouseX(x);
        y = viewport.mouseY(y);
        boolean handled = mouseClicked(x, y, 0);
        mouseReleased(x, y, 0);
        return handled;
    }

    private static String tr(String key, String fallback) {
        return Component.translatableWithFallback(key, fallback).getString();
    }

    private static ResourceLocation art(String name) {
        return Gensokyou.id("textures/gui/doll_terminal/" + name + ".png");
    }

    private static int[] artSize(String name) {
        return ART_SIZE.getOrDefault(name, new int[]{32, 32});
    }

    @Override
    protected void init() {
        childScreen = false;
        if (!preview && connection == null && minecraft.level != null) {
            var link = com.bitsson.gensokyou.block.ModelRitualAssembly.link(minecraft.level, terminalPos);
            stands = link == null ? List.of() : link.layout().pedestalPositions(terminalPos);
            standCount = Math.min(64, stands.size());
            updateStands();
        }
        computeLayout();
        refreshWidgets();
    }

    @Override public void tick() {
        if (connection != null) {
            connection.tick(graphEditor.draftSnapshot(), graphEditor.stable());
            advanceDraft();
            graphEditor.access(connection.valid);
            if (closing) {
                connection.save(graphEditor.draftSnapshot());
                if (connection.canClose(graphEditor.draftSnapshot())) { connection.close(); super.onClose(); }
            }
        } else if (!preview && minecraft.level != null && minecraft.level.getGameTime() % 10 == 0 && updateStands()) {
            if (page == Page.TASKS) refreshWidgets();
        }
    }

    private long standMask;
    private boolean updateStands() {
        long mask = 0;
        for (int i = 0; i < standCount; i++) {
            if (minecraft.level.getBlockEntity(stands.get(i)) instanceof com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity pedestal
                    && pedestal.getHeld().getItem() instanceof com.bitsson.gensokyou.item.DollItem) mask |= 1L << i;
        }
        boolean changed = standMask != mask;
        standMask = mask;
        localTasks.setDeployment(mask);
        return changed;
    }

    private DollTerminalViewport viewport;

    private void computeLayout() {
        viewport = new DollTerminalViewport(minecraft.getWindow());
        desktopLayout = fullLayout = true;
        outerX = outerY = 0;
        outerW = DollTerminalViewport.WIDTH;
        outerH = DollTerminalViewport.HEIGHT;
        headerH = 78;
        bodyTop = outerY + headerH;
        bodyBottom = outerY + outerH - 5;
        footerY = bodyBottom;
        int leftW = 158;
        int editorRight = 216;
        int taskRight = editorRight + 16;
        int left = outerX + 5;
        int centerX = left + leftW + 5;
        int bodyH = bodyBottom - bodyTop;
        libraryBox = new Box(left, bodyTop, 176, bodyH);
        canvasBox = new Box(left + libraryBox.w() + 5, bodyTop, outerW - libraryBox.w() - editorRight - 20, bodyH);
        settingsBox = new Box(canvasBox.x() + canvasBox.w() + 5, bodyTop, editorRight, bodyH);
        taskDirectoryBox = new Box(left, bodyTop, leftW, bodyH);
        taskCenterBox = new Box(centerX, bodyTop, outerW - leftW - taskRight - 20, bodyH);
        taskDetailBox = new Box(taskCenterBox.x() + taskCenterBox.w() + 5, bodyTop, taskRight, bodyH);
    }

    private int identityWidth() {
        return fullLayout ? 136 : width < 384 ? 78 : Math.min(112, outerW / 3);
    }

    private int tabWidth() {
        return fullLayout ? 66 : width < 384 ? 50 : Math.max(48, Math.min(60, (outerW - identityWidth() - 28) / 2));
    }

    private int panelButtonWidth() {
        return width < 384 ? 34 : 43;
    }

    private int panelButtonGap() {
        return width < 384 ? 3 : 2;
    }

    private void refreshWidgets() {
        setFocused(null);
        clearWidgets();
        widgetClips.clear();
        inputBoxes.clear();
        if (taskSearch != null) currentTaskQuery = taskSearch.getValue();
        taskSearch = null;
        if (page == Page.EDITOR) {
            if (desktopArt == null) desktopArt = new DollTerminalArt(minecraft);
            if (desktopLayout) {
                buildTabs();
            } else addHeaderWidgets();
            graphEditor.configure(graphRect(libraryBox), graphRect(canvasBox), graphRect(settingsBox), desktopLayout, fullLayout,
                    overlay == Overlay.LIBRARY, overlay == Overlay.SETTINGS);
            graphEditor.init(minecraft, outerW, outerH);
            return;
        }
        if (desktopLayout) {
            if (desktopArt == null) desktopArt = new DollTerminalArt(minecraft);
            buildDesktopWidgets();
            return;
        }
        addHeaderWidgets();
        buildTaskWidgets();
        for (var entry : widgetClips.entrySet()) {
            var widget = entry.getKey();
            var bounds = entry.getValue();
            widget.visible = widget.getY() + widget.getHeight() > bounds.y()
                    && widget.getY() < bounds.y() + bounds.h();
        }
    }

    private void buildDesktopWidgets() {
        clearWidgets();
        widgetClips.clear();
        inputBoxes.clear();
        taskSearch = null;

        buildTabs();
        buildDesktopTaskWidgets();
    }

    private void buildTabs() {
        int tasksH = page == Page.TASKS ? 45 : 36;
        int editorH = page == Page.EDITOR ? 45 : 36;
        addButton(tr("gui.gensokyou.doll_terminal.tab.tasks", "任务"), outerX + 6, bodyTop - tasksH, 120, tasksH,
                ButtonStyle.TAB, "tab-task", () -> changePage(Page.TASKS), true, null);
        addButton(tr("gui.gensokyou.doll_terminal.tab.editor", "操形"), outerX + 128, bodyTop - editorH, 120, editorH,
                ButtonStyle.TAB, "tab-editor", () -> changePage(Page.EDITOR), true, null);
    }

    private void buildDesktopTaskWidgets() {
        configureTaskRegions();
        buildTaskDirectoryWidgets(true);
        buildTaskToolbarWidgets(true);
        buildTaskDetailWidgets(true);
    }

    private int taskRowHeight() { return desktopLayout ? 40 : 38; }

    private void addHeaderWidgets() {
        int identityW = identityWidth();
        int identityH = fullLayout ? 42 : width < 384 ? 24 : 35;
        int navX = outerX + identityW + 10;
        int navW = tabWidth();
        int navH = fullLayout ? 30 : 26;
        addButton(tr("gui.gensokyou.doll_terminal.tab.tasks", "任务"), navX, outerY + 10, navW, navH,
                ButtonStyle.TAB, "tab-task", () -> changePage(Page.TASKS), true, null);
        addButton(tr("gui.gensokyou.doll_terminal.tab.editor", "操形"), navX + navW + 2, outerY + 10, navW, navH,
                ButtonStyle.TAB, "tab-editor", () -> changePage(Page.EDITOR), true, null);
        if (!fullLayout) {
            int toolX = navX + 2 * navW + 8;
            int toolW = panelButtonWidth();
            int toolGap = panelButtonGap();
            if (page == Page.EDITOR) {
                addButton(tr(width < 384 ? "gui.gensokyou.doll_terminal.open_library_compact" : "gui.gensokyou.doll_terminal.open_library",
                                width < 384 ? "卡" : "卡片"), toolX, outerY + 10, toolW, navH,
                        ButtonStyle.NORMAL, "button", () -> toggleOverlay(Overlay.LIBRARY), true, null);
                addButton(tr(width < 384 ? "gui.gensokyou.doll_terminal.open_settings_compact" : "gui.gensokyou.doll_terminal.open_settings",
                                width < 384 ? "设" : "设置"), toolX + toolW + toolGap, outerY + 10, toolW, navH,
                        ButtonStyle.NORMAL, "button", () -> toggleOverlay(Overlay.SETTINGS), true, null);
            } else {
                addButton(tr(width < 384 ? "gui.gensokyou.doll_terminal.open_directory_compact" : "gui.gensokyou.doll_terminal.open_directory",
                                width < 384 ? "目" : "目录"), toolX, outerY + 10, toolW, navH,
                        ButtonStyle.NORMAL, "button", () -> toggleOverlay(Overlay.DIRECTORY), true, null);
                addButton(tr(width < 384 ? "gui.gensokyou.doll_terminal.open_detail_compact" : "gui.gensokyou.doll_terminal.open_detail",
                                width < 384 ? "详" : "详情"), toolX + toolW + toolGap, outerY + 10, toolW, navH,
                        ButtonStyle.NORMAL, "button", () -> toggleOverlay(Overlay.DETAIL), true, null);
            }
        }
    }

    private void buildTaskWidgets() {
        configureTaskRegions();
        if (fullLayout || overlay == Overlay.DIRECTORY) buildTaskDirectoryWidgets(false);
        if (fullLayout || overlay == Overlay.NONE) buildTaskToolbarWidgets(false);
        if (fullLayout || overlay == Overlay.DETAIL) buildTaskDetailWidgets(false);
    }

    private int directoryStride(boolean desktop) {
        return desktop ? Math.clamp(taskDirectoryScrollBox.h() / FILTERS.length, 28, 48) : 23;
    }

    private void buildTaskDirectoryWidgets(boolean desktop) {
        Box box = directoryBounds();
        int pad = desktop ? 24 : 12, x = box.x() + pad, w = box.w() - pad * 2;
        addButton(tr("gui.gensokyou.doll_terminal.new_task", "＋ 编排新任务"), x, box.y() + (desktop ? 53 : 31),
                w, desktop ? 42 : 23, ButtonStyle.PRIMARY, "task-button-start", this::composeLocalTask, true, null);
        int top = box.y() + (desktop ? 106 : 62);
        int listEnd = desktop ? taskNoticeBox().y() - 6 : box.y() + box.h() - 8;
        taskDirectoryScrollBox = new Box(x, top, w, Math.max(1, listEnd - top));
        int stride = directoryStride(desktop);
        int rows = fullLayout ? FILTERS.length : (FILTERS.length + 1) / 2;
        taskDirectoryScroll = Math.clamp(taskDirectoryScroll, 0, Math.max(0, rows * stride - taskDirectoryScrollBox.h()));
        buildingClip = taskDirectoryScrollBox;
        for (int i = 0; i < FILTERS.length; i++) {
            final int index = i;
            int colW = fullLayout ? w : (w - 4) / 2;
            int bx = fullLayout ? x : x + (i % 2) * (colW + 4);
            int by = top - taskDirectoryScroll + (fullLayout ? i : i / 2) * stride;
            addButton(taskFilterLabel(i), bx, by, colW, desktop ? stride - 5 : 21, ButtonStyle.TASK,
                    taskFilter == i ? "task-button-selected" : "task-button", () -> {
                        taskFilter = index;
                        taskScroll = 0;
                        if (!fullLayout) overlay = Overlay.NONE;
                        refreshWidgets();
                    }, true, null).filterIndex = index;
        }
        buildingClip = null;
        if (!fullLayout) buildOverlayClose(box);
    }

    private String taskFilterLabel(int index) {
        return tr("gui.gensokyou.doll_terminal.filter." + FILTERS[index], FILTERS[index])
                + "  " + localTasks.count(FILTERS[index]);
    }

    private void buildTaskToolbarWidgets(boolean desktop) {
        Box center = taskCenterBounds();
        int pad = desktop ? 14 : 7, pauseW = desktop ? Math.min(74, center.w() / 3) : 63;
        int y = center.y() + (desktop ? 55 : fullLayout ? 50 : 25);
        int searchW = desktop ? Math.min(190, Math.max(96, center.w() / 4))
                : Math.max(42, center.w() - pad * 3 - pauseW);
        int searchX = desktop ? center.x() + center.w() - pad * 2 - pauseW - searchW : center.x() + pad;
        taskSearch = addSearch(searchX, y, searchW, desktop ? 28 : 18,
                tr("gui.gensokyou.doll_terminal.search_tasks", "搜索任务"), currentTaskQuery,
                value -> { currentTaskQuery = value; taskScroll = 0; searchChanged = true; });
        addButton(tr("gui.gensokyou.doll_terminal.pause_all", "全部暂停"), center.x() + center.w() - pad - pauseW,
                y, pauseW, desktop ? 28 : 20, ButtonStyle.TASK, "task-button-pause", () -> {
                    if (connection != null) {
                        connection.send("pause_all", com.bitsson.gensokyou.network.DollWorkshopSubmitPayload.NONE,
                                connection.summary.get("runRevision").getAsLong(), "1");
                        return;
                    }
                    localTasks.pauseAll();
                    setTaskNotice(localText("paused_all"));
                    refreshWidgets();
                }, localTasks.canPauseAll(), null);
    }

    private void buildTaskDetailWidgets(boolean desktop) {
        Box box = detailBounds();
        DollTerminalTasks.Task task = localTasks.find(selectedTask);
        if (desktop && selectedDoll > 0) {
            addRenderableWidget(new TaskDetailButton(new Box(box.x() + 24, box.y() + box.h() - 51, box.w() - 48, 26),
                    task == null ? liveText("return") : localText("back_to_task"), "task-button", () -> {
                        selectedDoll = detailScroll = 0;
                        updateTaskWidgets();
                    }));
        }
        if (task != null && selectedDoll == 0) {
            List<String> actions = task.actions();
            int pad = desktop ? 24 : 12, gap = desktop ? 10 : 4;
            int h = desktop ? 32 : 21;
            int top = taskActionsTop(box, task);
            for (int i = 0; i < actions.size(); i++) {
                String action = actions.get(i);
                boolean paired = i / 2 < actions.size() / 2;
                int w = paired ? (box.w() - 2 * pad - gap) / 2 : box.w() - 2 * pad;
                int x = box.x() + pad + (paired && i % 2 == 1 ? w + gap : 0);
                int y = top + i / 2 * (h + gap);
                if (desktop) {
                    var button = addRenderableWidget(new TaskDetailButton(new Box(x, y, w, h),
                            taskActionLabel(task, action, true), taskActionArt(action),
                            () -> actionOnLocalTask(task.id(), action)));
                    button.active = connection == null || connection.valid && connection.summary.get("executionAvailable").getAsBoolean()
                            && (!action.equals("log") || task.legacy() || task.runVersion() > 0);
                }
                else addButton(taskActionLabel(task, action, true), x, y, w, h, ButtonStyle.TASK,
                            taskActionArt(action), () -> actionOnLocalTask(task.id(), action), true, null);
            }
        }
        if (!fullLayout) buildOverlayClose(box);
    }

    private int taskActionsTop(Box box, DollTerminalTasks.Task task) {
        int count = task == null ? 0 : task.actions().size();
        int rows = (count + 1) / 2;
        int height = desktopLayout ? 32 : 21, gap = desktopLayout ? 10 : 4;
        return box.y() + box.h() - (desktopLayout ? 26 : 8)
                - rows * height - Math.max(0, rows - 1) * gap;
    }

    private void configureTaskRegions() {
        Box center = taskCenterBounds();
        int pad = desktopLayout ? 14 : 8;
        int listTop = center.y() + (desktopLayout ? 106 : fullLayout ? 92 : 50);
        int rows = Math.max(1, (bodyBottom - listTop - 4 - 106) / taskRowHeight());
        taskListBox = new Box(center.x() + pad, listTop, center.w() - pad * 2, 4 + rows * taskRowHeight());
        int poolTop = listTop + taskListBox.h() + 5;
        taskStandBox = new Box(taskListBox.x(), poolTop, taskListBox.w(), bodyBottom - poolTop - 6);
        taskHits.clear();
        coreHits.clear();
        allCoresHit = null;
        previousCores = nextCores = null;
        syncSelection();
    }

    private void syncSelection() {
        List<String> results = filteredTasks();
        if (!results.contains(Integer.toString(selectedTask))) {
            selectedTask = results.isEmpty() ? -1 : Integer.parseInt(results.getFirst());
            detailScroll = 0;
        }
        int index = results.indexOf(Integer.toString(selectedTask));
        if (connection != null) {
            if (pendingGraph != null && pendingGraph.task.id() != selectedTask) pendingGraph = null;
            if (requestedGraph != null && requestedGraph.task.id() != selectedTask) requestedGraph = null;
            var selected = localTasks.find(selectedTask);
            if (selected != null && localTasks.graph(selectedTask).isBlank()) requestGraph(selected);
            var run = selected == null ? null : localTasks.run(selected);
            boolean conditional = run != null && run.has("condition");
            long rounds = conditional ? run.get("rounds").getAsLong() : 0;
            if (routeRequest != null && (!routeRequest.matches(selected) || conditional &&
                    (routeRequest.task.step() != selected.step() || routeRounds != rounds))) {
                routeRequest = null; actualRoute = null; routeGraph = null;
            }
            if (selected != null && !selected.manageable() && selected.runVersion() > 0 && routeRequest == null) {
                routeRounds = rounds;
                routeRequest = new Detail(selected, connection.send("record", selected.serverId(), selected.revision(), "", selected.runVersion()), "record");
            }
        }
        int shown = Math.max(1, (taskListBox.h() - 4) / taskRowHeight());
        taskScroll = Math.clamp(taskScroll, Math.max(0, index - shown + 1), Math.max(0, index));
    }

    private void buildOverlayClose(Box box) {
        addButton("×", box.x() + box.w() - 25, box.y() + 6, 18, 17, ButtonStyle.NORMAL, "button", () -> {
            overlay = Overlay.NONE;
            refreshWidgets();
        }, true, null);
    }

    private TerminalButton addButton(String text, int x, int y, int w, int h, ButtonStyle style,
                                     String art, Runnable action, boolean enabled, String tooltipKey) {
        TerminalButton button = new TerminalButton(x, y, Math.max(1, w), Math.max(1, h), text, style, art, action);
        if (buildingClip != null) widgetClips.put(button, buildingClip);
        button.active = enabled;
        button.tooltipKey = tooltipKey;
        addRenderableWidget(button);
        return button;
    }

    private EditBox addSearch(int x, int y, int w, int h, String hint, String value, java.util.function.Consumer<String> changed) {
        Box box = new Box(x, y, Math.max(42, w), h);
        inputBoxes.add(new InputSurface(box, buildingClip));
        EditBox edit = desktopLayout
                ? new DollTerminalEditBox(font, x + 8, y + 8, Math.max(32, w - 16), Math.max(12, h - 14), Component.literal(hint), 1.35f)
                : new EditBox(font, x + 5, y + 4, Math.max(32, w - 10), Math.max(9, h - 7), Component.literal(hint));
        edit.setMaxLength(96);
        edit.setBordered(false);
        edit.setTextShadow(false);
        edit.setTextColor(INK);
        edit.setTextColorUneditable(MUTED);
        edit.setHint(Component.literal(hint));
        edit.setValue(value == null ? "" : value);
        edit.setResponder(changed);
        addRenderableWidget(edit);
        if (buildingClip != null) widgetClips.put(edit, buildingClip);
        return edit;
    }


    private void changePage(Page next) {
        if (page == next || busy()) return;
        pendingGraph = null;
        if (connection != null && page == Page.EDITOR && graphEditor.detached()) {
            if (graphEditor.changedOriginal()) ask(Prompt.DISCARD); else exitEditor();
            return;
        }
        if (connection != null && page == Page.EDITOR) connection.save(graphEditor.draftSnapshot());
        if (page == Page.EDITOR) graphEditor.leave();
        pagePanels.put(page, overlay);
        page = next;
        overlay = pagePanels.getOrDefault(next, Overlay.NONE);
        refreshWidgets();
    }

    private void toggleOverlay(Overlay next) {
        overlay = overlay == next ? Overlay.NONE : next;
        pagePanels.put(page, overlay);
        refreshWidgets();
    }

    private Box directoryBounds() { return taskDirectoryBox; }
    private Box taskCenterBounds() { return taskCenterBox; }
    private Box detailBounds() { return taskDetailBox; }
    private static DollGraphEditor.Rect graphRect(Box box) { return new DollGraphEditor.Rect(box.x(), box.y(), box.w(), box.h()); }

    private List<String> filteredTasks() {
        List<String> result = new ArrayList<>();
        String query = taskSearch == null ? currentTaskQuery : taskSearch.getValue();
        query = query.trim().toLowerCase(Locale.ROOT);
        for (DollTerminalTasks.Task task : localTasks.all()) {
            if (!DollLocalTasks.matches(task.state(), FILTERS[taskFilter])) continue;
            String name = taskName(task).toLowerCase(Locale.ROOT);
            if (!query.isBlank() && !name.contains(query)) continue;
            result.add(Integer.toString(task.id()));
        }
        return result;
    }

    private String taskName(DollTerminalTasks.Task task) {
        return task.translatedName() ? tr(task.name(), task.name()) : task.name();
    }

    private static String localText(String key, Object... arguments) {
        String text = tr("gui.gensokyou.doll_terminal.local." + key, key);
        return arguments.length == 0 ? text : text.formatted(arguments);
    }

    private String stateLabel(String state) {
        return tr("gui.gensokyou.doll_terminal.state." + state, state);
    }

    /** Creates a window-local, unstarted rehearsal and selects it on Tasks. */
    public int createLocalTask(String name, boolean shift) {
        String title = name == null || name.isBlank() ? localText("unnamed") : name.trim();
        String source = graphSnapshot();
        JsonObject graph = JsonParser.parseString(source).getAsJsonObject();
        int steps = graph.has("nodes") ? Math.max(1, graph.getAsJsonArray("nodes").size() - 2) : 1;
        DollTerminalTasks.Task task = localTasks.create(title, shift, source, steps);
        selectedTask = task.id();
        taskFilter = 0;
        taskScroll = detailScroll = 0;
        currentTaskQuery = "";
        if (taskSearch != null) taskSearch.setValue("");
        page = Page.TASKS;
        overlay = fullLayout ? Overlay.NONE : Overlay.DETAIL;
        pagePanels.put(Page.TASKS, overlay);
        setTaskNotice(localText("created", title));
        if (minecraft != null && minecraft.screen == this) refreshWidgets();
        return task.id();
    }

    public String localTaskSource(int id) {
        DollTerminalTasks.Task task = localTasks.find(id);
        return task == null ? "{}" : task.source();
    }

    public int localTaskStep(int id) {
        DollTerminalTasks.Task task = localTasks.find(id);
        return task == null ? 0 : task.step();
    }

    private void composeLocalTask() {
        newGraphDraft();
        hint = localText("new_draft");
    }

    private String taskActionLabel(DollTerminalTasks.Task task, String action, boolean detail) {
        if (connection != null && List.of("edit", "delete", "log", "graph", "start").contains(action)) return liveText(action);
        if (action.equals("select")) return localText(task.state().equals("attention") ? "action.handle" : "action.view");
        if (action.equals("log")) return tr("gui.gensokyou.doll_terminal.run_log", "查看本轮记录");
        if (action.equals("stop")) return tr("gui.gensokyou.doll_terminal.stop", "停止");
        if (action.equals("pause") && detail && connection == null) return tr("gui.gensokyou.doll_terminal.let_wait", "让他先等等");
        if (action.equals("retry") && connection != null && localTasks.run(task).get("status").getAsString().equals("TIMEOUT")) return liveText("retry_load");
        return localText("action." + action);
    }

    private static String taskActionArt(String action) {
        return switch (action) {
            case "start" -> "button-primary";
            case "pause", "retry" -> "task-button-pause";
            case "stop", "delete" -> "task-button-stop";
            case "edit" -> "task-button-selected";
            case "continue" -> "task-button-selected";
            default -> "task-button";
        };
    }

    private boolean supported(String source, boolean publish) {
        try { DollTaskGraph.stored(source, publish); return true; }
        catch (IllegalArgumentException invalid) { return false; }
    }

    private void start(DollTerminalTasks.Task task) {
        if (!task.manageable() || startRequest != null || launch != null) return;
        String source = localTasks.graph(task.id());
        if (source.isBlank()) {
            pendingGraph = new Detail(task, requestGraph(task).request, "start"); setTaskNotice(liveText("loading")); return;
        }
        if (!supported(source, true)) { setTaskNotice(liveText("graph_version")); return; }
        var graph = DollTaskGraph.stored(source, true);
        launching = task;
        if (graph.variables().parameters().isEmpty()) {
            startRequest = connection.send("start", task.serverId(), task.revision(), Integer.toString(task.version()));
            return;
        }
        launch = new DollVariableDialog(connection.opened.dimension(), () -> launch = null);
        launch.launch(graph, inputs -> {
            if (!connection.valid || !task.sameRevision(localTasks.find(selectedTask))) throw new IllegalArgumentException("run_conflict");
            startRequest = connection.send("start_inputs", task.serverId(), task.revision(), inputs, task.version());
        });
    }

    private void actionOnLocalTask(int id, String action) {
        DollTerminalTasks.Task task = localTasks.find(id);
        if (task == null || busy() || connection != null && !connection.valid) return;
        pendingGraph = null;
        selectedTask = id;
        selectedDoll = 0;
        if (action.equals("delete") && task.manageable()) {
            deleting = task; deleteIndex = filteredTasks().indexOf(Integer.toString(id));
            updateTaskWidgets(); ask(Prompt.DELETE); return;
        }
        if (action.equals("edit") || action.equals("graph")) {
            openTaskGraph(task.id(), taskName(task), action.equals("edit"));
            return;
        } else if (action.equals("log")) {
            List<String> lines = new ArrayList<>();
            lines.add(localText("scope"));
            lines.add(taskName(task) + " · #" + String.format(Locale.ROOT, "%03d", id + 1));
            int index = 0;
            for (DollTerminalTasks.Event event : task.events()) {
                String text = tr(event.key(), event.key());
                if (!event.arguments().isEmpty()) text = text.formatted(event.arguments().toArray());
                lines.add(String.format(Locale.ROOT, "%02d", ++index) + "  " + text);
            }
            lines.add(stateLabel(task.state()) + " · " + tr(task.detailKey(), task.detailKey()));
            if (connection != null) {
                lines.clear(); lines.add(taskName(task)); lines.add(tr(task.detailKey(), task.detailKey()));
                lines.add(localText("spirit_spent", task.spent()));
                if (!task.legacy()) {
                    if (task.runVersion() > 0) pendingGraph = new Detail(task, connection.send("record", task.serverId(),
                            task.revision(), "", task.runVersion()), "record");
                    return;
                }
            }
            showDialog(new DollLocalTaskDialog(this, localText("log_title"), lines));
            return;
        } else {
            if (connection != null) {
                if (action.equals("start")) start(task);
                else if (task.actions().contains(action)) connection.send(action, task.serverId(),
                        localTasks.run(task).get("rev").getAsLong(), Integer.toString(task.version()));
                return;
            }
            if (localTasks.act(task, action)) setTaskNotice(localText("updated", taskName(task), stateLabel(task.state())));
            detailScroll = 0;
            if (!fullLayout) overlay = Overlay.DETAIL;
        }
        refreshWidgets();
    }

    /** Call after widget dispatch, before the legacy task-row input branch. */
    public boolean taskMouseClicked(double mouseX, double mouseY, int button) {
        if (page != Page.TASKS || button != 0) return false;
        if (!fullLayout && overlay != Overlay.NONE && overlay != Overlay.DETAIL) return false;
        for (TaskHit hit : taskHits) if (hit.box().contains(mouseX, mouseY)) {
            if (!fullLayout && overlay == Overlay.DETAIL && hit.region() != taskDetailScrollBox) continue;
            if (hit.action().equals("select")) {
                pendingGraph = null;
                selectedDoll = 0;
                selectedTask = hit.taskId();
                detailScroll = 0;
                if (!fullLayout) overlay = Overlay.DETAIL;
                refreshWidgets();
            } else actionOnLocalTask(hit.taskId(), hit.action());
            return true;
        }
        if (!fullLayout && overlay != Overlay.NONE) return false;
        if (previousCores != null && previousCores.contains(mouseX, mouseY)) { dollScroll--; return true; }
        if (nextCores != null && nextCores.contains(mouseX, mouseY)) { dollScroll++; return true; }
        for (CoreHit hit : coreHits) if (hit.box().contains(mouseX, mouseY)) {
            if (!localTasks.deployed(hit.number())) return true;
            if (connection != null) { selectDoll(hit.number()); return true; }
            DollTerminalTasks.Task task = localTasks.onCore(hit.number());
            if (task != null) {
                if (!filteredTasks().contains(Integer.toString(task.id()))) {
                    taskFilter = 0;
                    if (taskSearch != null) taskSearch.setValue("");
                }
                selectedTask = task.id();
                detailScroll = 0;
                if (!fullLayout) overlay = Overlay.DETAIL;
                refreshWidgets();
            } else showDialog(new DollLocalTaskDialog(this,
                    tr("gui.gensokyou.doll_terminal.core_number", "核心 %s").formatted(hit.number()),
                    List.of(localText("scope"), localText("idle_core"), localText("core_allocation"))));
            return true;
        }
        if (allCoresHit != null && allCoresHit.contains(mouseX, mouseY)) {
            List<String> lines = new ArrayList<>();
            lines.add(headerStatus());
            lines.add(localText("pool_count", localTasks.busyCount(), localTasks.idleCount()));
            for (int number = 1; number <= standCount; number++) {
                DollTerminalTasks.Task task = localTasks.onCore(number);
                var stand = localTasks.stand(number);
                String state = !localTasks.deployed(number) ? stand != null && !stand.get("loaded").getAsBoolean() ? liveText("loading") : localText("empty_slot")
                        : task != null ? taskName(task) + " · " + stateLabel(task.state()) : stand == null ? localText("idle")
                        : liveText("location." + stand.get("location").getAsString().toLowerCase(Locale.ROOT));
                lines.add(String.format(Locale.ROOT, "%02d", number) + "  " + state);
            }
            showDialog(new DollLocalTaskDialog(this,
                    tr("gui.gensokyou.doll_terminal.doll_pool", "人形运行核心"), lines));
            return true;
        }
        return false;
    }

    /** Call before the legacy task scroll branches. */
    public boolean taskMouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (page != Page.TASKS) return false;
        if ((fullLayout || overlay == Overlay.DETAIL) && detailBounds().contains(mouseX, mouseY)) {
            int viewportHeight = taskDetailScrollBox == null ? 0 : taskDetailScrollBox.h();
            detailScroll = Math.clamp(detailScroll - (int) (deltaY * (desktopLayout ? 24 : 18)),
                    0, Math.max(0, taskDetailContentHeight - viewportHeight));
            return true;
        }
        if ((fullLayout || overlay == Overlay.DIRECTORY) && taskDirectoryScrollBox != null
                && directoryBounds().contains(mouseX, mouseY)) {
            int rows = fullLayout ? FILTERS.length : (FILTERS.length + 1) / 2;
            int stride = directoryStride(desktopLayout);
            if (rows * stride <= taskDirectoryScrollBox.h()) return true;
            taskDirectoryScroll = Math.clamp(taskDirectoryScroll - (int) (deltaY * 22),
                    0, Math.max(0, rows * stride - taskDirectoryScrollBox.h()));
            refreshWidgets();
            return true;
        }
        if (!fullLayout && overlay != Overlay.NONE) return false;
        if (taskListBox.contains(mouseX, mouseY)) {
            int visible = Math.max(1, (taskListBox.h() - 4) / taskRowHeight());
            taskScroll = Math.clamp(taskScroll - (int) Math.signum(deltaY), 0, Math.max(0, filteredTasks().size() - visible));
            return true;
        }
        if (taskStandBox.contains(mouseX, mouseY)) {
            dollScroll = Math.max(0, dollScroll - (int) Math.signum(deltaY));
            return true;
        }
        return (fullLayout || overlay == Overlay.DIRECTORY) && directoryBounds().contains(mouseX, mouseY);
    }

    /** Task-row keyboard selection; focused search and buttons keep their own handlers. */
    public boolean taskKeyPressed(int keyCode, int scanCode, int modifiers) {
        if (page != Page.TASKS || getFocused() instanceof AbstractWidget) return false;
        if (!fullLayout && overlay != Overlay.NONE && overlay != Overlay.DETAIL) return false;
        List<String> visible = filteredTasks();
        if (visible.isEmpty()) return false;
        int index = visible.indexOf(Integer.toString(selectedTask));
        if (keyCode == GLFW.GLFW_KEY_DOWN || keyCode == GLFW.GLFW_KEY_UP) {
            int next = Math.clamp(index + (keyCode == GLFW.GLFW_KEY_DOWN ? 1 : -1), 0, visible.size() - 1);
            selectedDoll = 0;
            selectedTask = Integer.parseInt(visible.get(next));
            int shown = Math.max(1, (taskListBox.h() - 4) / taskRowHeight());
            if (next < taskScroll) taskScroll = next;
            if (next >= taskScroll + shown) taskScroll = next - shown + 1;
            detailScroll = 0;
            refreshWidgets();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_SPACE) {
            selectedDoll = 0;
            if (index < 0) selectedTask = Integer.parseInt(visible.getFirst());
            if (!fullLayout) overlay = Overlay.DETAIL;
            detailScroll = 0;
            refreshWidgets();
            return true;
        }
        return false;
    }

    private void drawNine(GuiGraphics g, String name, int x, int y, int w, int h, int capX, int capY) {
        drawSliced(g, name, x, y, w, h, capX, capY, capX, capY);
    }

    private void drawSliced(GuiGraphics g, String name, int x, int y, int w, int h,
                            int leftCap, int topCap, int rightCap, int bottomCap) {
        int[] size = artSize(name);
        int left = Math.min(leftCap, w / 2), right = Math.min(rightCap, w - left);
        int bottom = Math.min(bottomCap, h / 2), top = Math.min(topCap, h - bottom);
        int[] dx = {x, x + left, x + w - right};
        int[] dy = {y, y + top, y + h - bottom};
        int[] dw = {left, Math.max(0, w - left - right), right};
        int[] dh = {top, Math.max(0, h - top - bottom), bottom};
        int[] sxs = {0, leftCap, size[0] - rightCap};
        int[] sys = {0, topCap, size[1] - bottomCap};
        int[] sw = {leftCap, size[0] - leftCap - rightCap, rightCap};
        int[] sh = {topCap, size[1] - topCap - bottomCap, bottomCap};
        DollTerminalArt.blend();
        for (int row = 0; row < 3; row++) for (int col = 0; col < 3; col++) {
            if (dw[col] <= 0 || dh[row] <= 0 || sw[col] <= 0 || sh[row] <= 0) continue;
            g.blit(art(name), dx[col], dy[row], dw[col], dh[row], sxs[col], sys[row], sw[col], sh[row], size[0], size[1]);
        }
        RenderSystem.disableBlend();
    }

    private void drawArt(GuiGraphics g, String name, int x, int y, int w, int h) {
        int[] size = artSize(name);
        DollTerminalArt.blend();
        g.blit(art(name), x, y, w, h, 0, 0, size[0], size[1], size[0], size[1]);
        RenderSystem.disableBlend();
    }

    private void drawPanel(GuiGraphics g, String frame, Box box) {
        g.fill(box.x(), box.y(), box.x() + box.w(), box.y() + box.h(), PAPER);
        int top = frame.equals("frame-settings") || frame.equals("frame-detail") ? 61 : 59;
        int side = frame.equals("frame-settings") || frame.equals("frame-detail") ? 23 : 21;
        drawSliced(g, frame, box.x(), box.y(), box.w(), box.h(), side, top, side, 15);
    }

    private void drawHeader(GuiGraphics g) {
        g.fill(outerX - 2, outerY - 2, outerX + outerW + 2, outerY + outerH + 2, 0xff4a3527);
        g.fill(outerX, outerY, outerX + outerW, outerY + outerH, PAPER);
        g.fill(outerX, outerY, outerX + outerW, outerY + headerH, 0xff503226);
        clip(g, new Box(outerX, outerY, outerW, headerH));
        for (int x = outerX; x < outerX + outerW; x += 64)
            for (int y = outerY; y < outerY + headerH; y += 12) drawArt(g, "header-cloth", x, y, 64, 12);
        g.disableScissor();
        int identityW = identityWidth();
        int identityH = fullLayout ? 42 : width < 384 ? 24 : 35;
        drawArt(g, "identity", outerX + 4, outerY + (fullLayout ? 5 : width < 384 ? 11 : 5), identityW, identityH);
        int navX = outerX + identityW + 10;
        int navW = tabWidth();
        int toolEnd = navX + 2 * navW + (fullLayout ? 5 : 8 + 2 * panelButtonWidth() + panelButtonGap());
        int stateX = outerX + outerW - 144;
        int drapeLeft = toolEnd + 5;
        int drapeRight = width > 500 ? stateX - 4 : outerX + outerW - 4;
        if (drapeRight > drapeLeft + 24) {
            drawFittedArt(g, "stained-glass", new Box(drapeLeft, outerY + 3,
                    drapeRight - drapeLeft, headerH - 5));
        }
        if (fullLayout || width >= 384) {
            int titleX = outerX + 34;
            drawText(g, tr("gui.gensokyou.doll_terminal.title", "七色人形操演阵"), titleX, outerY + 18,
                    Math.max(30, identityW - 40), 0xffffedc5, true);
        }
        if (width > 500) {
            drawArt(g, "global-state", stateX, outerY + 5, 138, 46);
            String global = headerStatus() + " · " + localTasks.coreCount();
            drawText(g, global, stateX + 20, outerY + 20, 110, 0xfffff0d1, true);
        }
        g.fill(outerX, outerY + headerH - 2, outerX + outerW, outerY + headerH, GOLD);
    }

    private void drawDesktop(GuiGraphics g, int mouseX, int mouseY) {
        pointerX = mouseX;
        pointerY = mouseY;
        if (page == Page.TASKS && searchChanged) {
            searchChanged = false;
            syncSelection();
            for (var child : List.copyOf(children())) if (child instanceof TaskDetailButton) removeWidget(child);
            buildTaskDetailWidgets(true);
        }
        g.fill(outerX - 2, outerY - 2, outerX + outerW + 2, outerY + outerH + 2, 0xff4a3527);
        g.fill(outerX, outerY, outerX + outerW, outerY + outerH, 0xffeadcc2);
        g.fill(outerX, outerY, outerX + outerW, outerY + headerH, 0xff503226);
        clip(g, new Box(outerX, outerY, outerW, headerH));
        int clothWidth = headerH * 127 / 24;
        for (int x = outerX; x < outerX + outerW; x += clothWidth)
            desktopArt.draw(g, "header-cloth", x, outerY, clothWidth, headerH);
        int center = outerX + outerW / 2;
        g.fillGradient(outerX, outerY, outerX + outerW, bodyTop, 0x55210f24, 0x101d0c18);
        centered(g, tr("gui.gensokyou.doll_terminal.title", "七色人形操演阵"), outerX + 12, outerY + 13,
                230, 0xffffdfaa, true, 1.23f);
        for (int side : new int[]{-1, 1}) {
            int end = center + side * 209;
            g.fill(end, outerY + 39, center + side * 144, outerY + 40, GOLD);
            g.fill(end - 1, outerY + 37, end + 2, outerY + 42, GOLD);
            g.fill(end - 2, outerY + 38, end + 3, outerY + 41, 0xffffdea3);
        }
        desktopArt.draw(g, "header-drapery", center - 148, bodyTop - 79);
        desktopArt.draw(g, "stained-glass", center - 76, bodyTop - 39);
        desktopArt.draw(g, "global-state", outerX + outerW - 242, outerY);
        g.disableScissor();
        int statusX = outerX + outerW - 214;
        drawDesktopText(g, headerStatus(),
                statusX, outerY + 25, 91, 0xfff1d7ab, true, 1.05f);
        drawDesktopText(g, tr("gui.gensokyou.doll_terminal.header.dolls", "人形数：%s/%s").formatted(localTasks.coreCount(), standCount),
                statusX, outerY + 42, 91, 0xfffff2d6, false, 1.0f);
        g.fill(statusX + 91, outerY + 24, statusX + 92, outerY + 53, 0xff98794c);
        drawDesktopText(g, tr("gui.gensokyou.doll_terminal.header.cache", "灵力缓存"),
                statusX + 100, outerY + 25, 94, 0xfff1d7ab, true, 1.05f);
        drawDesktopText(g, connection != null ? compactPower(connection.summary.get("stored").getAsLong()) + " / " + compactPower(connection.summary.get("capacity").getAsLong())
                        : preview ? tr("gui.gensokyou.doll_terminal.header.sample_cache", "960 万 / 1,600 万") : "—",
                statusX + 100, outerY + 42, 83, 0xfffff2d6, false, 0.95f);
        g.fill(outerX, bodyTop - 2, outerX + outerW, bodyTop, 0xffbb9453);

        if (page == Page.EDITOR) graphEditor.render(g, mouseX, mouseY, 0);
        else drawDesktopTasks(g);

    }

    private void drawDesktopTasks(GuiGraphics g) {
        taskHits.clear();
        coreHits.clear();
        desktopArt.sliced(g, "frame-directory", taskDirectoryBox.x(), taskDirectoryBox.y(), taskDirectoryBox.w(), taskDirectoryBox.h());
        desktopArt.sliced(g, "frame-detail", taskDetailBox.x(), taskDetailBox.y(), taskDetailBox.w(), taskDetailBox.h());
        g.fill(taskCenterBox.x(), taskCenterBox.y(), taskCenterBox.x() + taskCenterBox.w(), taskCenterBox.y() + taskCenterBox.h(), 0xfffaf6e9);
        g.renderOutline(taskCenterBox.x(), taskCenterBox.y(), taskCenterBox.w(), taskCenterBox.h(), 0xffc6ad80);
        centered(g, tr("gui.gensokyou.doll_terminal.task_directory", "任务目录"), taskDirectoryBox.x()+26, bodyTop+16, taskDirectoryBox.w()-52, INK, true, 1.3f);
        String heading = selectedDoll > 0 ? localText("doll_detail", String.format(Locale.ROOT, "%02d", selectedDoll))
                : tr("gui.gensokyou.doll_terminal.task_detail", "任务详情");
        centered(g, heading, taskDetailBox.x() + 40, bodyTop + 19, taskDetailBox.w() - 88, INK, true, 1.3f);
        drawDesktopTaskCenter(g);
        drawDesktopTaskDetail(g);
    }

    private void drawDesktopTaskCenter(GuiGraphics g) {
        Box box = taskCenterBox;
        int x = box.x() + 14, y = box.y() + 10, gap = Math.min(12, box.w() / 40);
        int cardW = (box.w() - 28 - gap * 2) / 3;
        String[] names = {"summary.busy", "summary.idle", "summary.attention"};
        int[] fills = {0xffe6efdc, 0xffe0eef1, 0xfff8e5da};
        int[] values = {localTasks.busyCount(), localTasks.idleCount(), localTasks.count("attention")};
        int[] colors = {GREEN, 0xff365e76, 0xff963f36};
        for (int i = 0; i < 3; i++) {
            int cx = x + i * (cardW + gap);
            g.fill(cx, y, cx + cardW, y + 36, fills[i]);
            g.fill(cx, y, cx + 3, y + 36, colors[i]);
            String title = tr("gui.gensokyou.doll_terminal." + names[i], i == 0 ? "占用核心" : names[i]);
            String number = Integer.toString(values[i]);
            float labelScale = 1.25f, numberScale = 2f;
            int numberW = (int) Math.ceil(font.width(number) * numberScale);
            drawDesktopText(g, title, cx + 14, y + 13, cardW - numberW - 34, colors[i], false, labelScale);
            drawDesktopText(g, number, cx + cardW - numberW - 14, y + 10, numberW + 2, colors[i], false, numberScale);
        }
        drawDesktopText(g, tr("gui.gensokyou.doll_terminal.filter." + FILTERS[taskFilter], FILTERS[taskFilter])
                        + "  " + localText("list_count", filteredTasks().size()), x, box.y() + 63,
                Math.max(60, box.w() / 2 - 20), INK, true, 1.4f);
        drawTaskTableHeading(g, taskListBox);
        drawTaskRows(g, taskListBox);
        drawDesktopCorePool(g);
        drawTaskNotice(g);
    }

    private void drawDesktopCorePool(GuiGraphics g) {
        drawCorePool(g);
    }

    private void drawDesktopTaskDetail(GuiGraphics g) {
        drawTaskDetail(g);
    }

    private void drawDesktopText(GuiGraphics g, String text, int x, int y, int maxWidth, int color,
                                 boolean bold, float scale) {
        if (text == null || text.isEmpty() || maxWidth <= 0) return;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        drawText(g, text, 0, 0, Math.max(1, (int) (maxWidth / scale)), color, bold);
        g.pose().popPose();
    }

    private int labelWidth(String value, boolean bold) {
        return bold ? font.width(Component.literal(value).withStyle(net.minecraft.ChatFormatting.BOLD)) : font.width(value);
    }

    private static float labelScale(int pixels, int width, float desired) {
        return Math.min(desired, Math.max(.85f, (width - 1f) / Math.max(1, pixels)));
    }

    private void centered(GuiGraphics g, String value, int x, int y, int width, int color, boolean bold, float scale) {
        int textWidth = labelWidth(value, bold);
        float fit = labelScale(textWidth, width, scale);
        y += Math.round((scale - fit) * font.lineHeight / 2);
        int offset = Math.max(0, (width - (int)Math.ceil(textWidth * fit)) / 2);
        drawDesktopText(g, value, x + offset, y, width - offset, color, bold, fit);
    }

    private void drawDesktopButton(GuiGraphics g, TerminalButton button) {
        int x = button.getX(), y = button.getY(), w = button.getWidth(), h = button.getHeight();
        if (button.filterIndex >= 0) {
            boolean chosen = button.artName.equals("task-button-selected");
            String key = FILTERS[button.filterIndex];
            String label = tr("gui.gensokyou.doll_terminal.filter." + key, key);
            if (chosen || button.isHoveredOrFocused()) g.fill(x,y,x+w,y+h,chosen ? 0xffeadff2 : 0xfff4e6c9);
            if (chosen) g.fill(x,y,x+3,y+h,VIOLET);
            g.fill(x+5,y+h,x+w-5,y+h+1,0xffe6d6b9);
            float scale = labelScale(labelWidth(label, chosen), w - 32, 1.15f);
            drawDesktopText(g, label, x + 8, y + (h - 10) / 2, w - 32, chosen ? VIOLET : INK, chosen, scale);
            centered(g,Integer.toString(localTasks.count(key)),x+w-24,y+(h-10)/2,24,chosen ? VIOLET : MUTED,true,1.12f);
            return;
        }
        if (button.artName.startsWith("task-button"))
            desktopArt.sliced(g, button.artName, x, y, w, h);
        else if (button.style == ButtonStyle.TAB) {
            boolean tasks = button.artName.equals("tab-task");
            boolean selectedTab = tasks == (page == Page.TASKS);
            clip(g, new Box(x,y,w,h));
            desktopArt.draw(g, button.artName, x, y - 3);
            if (!selectedTab) g.fill(x+7,y+7,x+w-7,y+h, button.isHoveredOrFocused() ? 0x23533222 : 0x53533222);
            else {
                g.fillGradient(x+9,y+h-16,x+w-9,y+h,0x00f7f0df,PAPER);
                g.fill(x+6,y+h-2,x+w-6,y+h,PAPER);
            }
            g.disableScissor();
            int iconH = selectedTab ? 25 : 19;
            int iconW = tasks ? iconH * 15 / 21 : iconH;
            desktopArt.draw(g, tasks ? "medal-blue" : "tab-quill", x + 31 - iconW / 2, y + (h-iconH)/2 + 2, iconW, iconH);
            centered(g, button.getMessage().getString(), x + 44, y + (h - 13) / 2 + 2,
                    w - 57, selectedTab ? INK : MUTED, selectedTab, selectedTab ? 1.75f : 1.4f);
            return;
        } else if (button.artName.equals("button-primary") || button.artName.equals("button-new")) {
            desktopArt.sliced(g, button.artName, x, y, w, h);
        } else {
            g.fill(x, y, x + w, y + h, button.active ? 0xfff8f1e2 : 0xffeee6d6);
            g.renderOutline(x, y, w, h, button.active ? 0xffd5c09a : 0xffe0d6c3);
        }
        if (button.isHoveredOrFocused() && button.active) g.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0x22fff2c9);
        if (!button.active) g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0x337a725e);
        float scale = h >= 42 ? 1.12f : 1.0f;
        centered(g, button.getMessage().getString(), x + 12, y + Math.max(8, (h - (int) (9 * scale)) / 2),
                w - 24, button.active ? INK : 0xff9f947f,
                button.style == ButtonStyle.PRIMARY || button.isHoveredOrFocused(), scale);
    }

    private void drawFittedArt(GuiGraphics g, String name, Box box) {
        int[] size = artSize(name);
        double scale = Math.min(1.0, Math.min(box.w() / (double) size[0], box.h() / (double) size[1]));
        int w = Math.max(1, (int) Math.round(size[0] * scale));
        int h = Math.max(1, (int) Math.round(size[1] * scale));
        drawArt(g, name, box.x() + (box.w() - w) / 2, box.y() + (box.h() - h) / 2, w, h);
    }

    private static void clip(GuiGraphics g, Box box) {
        if (box != null) g.enableScissor(box.x(), box.y(), box.x() + box.w(), box.y() + box.h());
    }

    private void drawTaskPage(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        taskHits.clear();
        coreHits.clear();
        if (fullLayout) {
            drawPanel(g, "frame-directory", taskDirectoryBox);
            drawPanel(g, "frame-detail", taskDetailBox);
            g.fill(taskCenterBox.x(), taskCenterBox.y(), taskCenterBox.x() + taskCenterBox.w(), taskCenterBox.y() + taskCenterBox.h(), 0xfffaf6e9);
            drawNine(g, "frame-directory", taskCenterBox.x(), taskCenterBox.y(), taskCenterBox.w(), taskCenterBox.h(), 15, 14);
        } else drawPanel(g, "frame-directory", taskCenterBox);
        drawTaskCenter(g, mouseX, mouseY);
        if (fullLayout || overlay == Overlay.DIRECTORY) {
            if (!fullLayout) drawPanel(g, "frame-directory", directoryBounds());
            drawTaskDirectory(g);
        }
        if (fullLayout || overlay == Overlay.DETAIL) {
            if (!fullLayout) drawPanel(g, "frame-detail", detailBounds());
            drawTaskDetail(g);
        }
        drawTaskNotice(g);
    }

    private void drawTaskDirectory(GuiGraphics g) {
        if (!(fullLayout || overlay == Overlay.DIRECTORY)) return;
        Box box = directoryBounds();
        drawText(g, tr("gui.gensokyou.doll_terminal.task_directory", "任务目录"), box.x() + 13, box.y() + 14,
                box.w() - 26, INK, true);
        if (box.h() > 260) drawText(g, headerStatus(), box.x() + 12,
                box.y() + box.h() - 20, box.w() - 24, MUTED, false);
    }

    private void drawTaskCenter(GuiGraphics g, int mouseX, int mouseY) {
        Box box = taskCenterBounds();
        if (!fullLayout) {
            drawCompactTaskCenter(g, box);
            drawCorePool(g);
            return;
        }
        int cardY = box.y() + 8;
        int gap = 4;
        int cardW = Math.max(48, (box.w() - 20 - 2 * gap) / 3);
        drawNine(g, "summary-running", box.x() + 7, cardY, cardW, 43, 16, 12);
        drawNine(g, "summary-idle", box.x() + 7 + cardW + gap, cardY, cardW, 43, 16, 12);
        drawNine(g, "summary-attention", box.x() + 7 + 2 * (cardW + gap), cardY, cardW, 43, 16, 12);
        String runCount = Integer.toString(localTasks.busyCount());
        String idleCount = Integer.toString(localTasks.idleCount());
        String alertCount = Integer.toString(localTasks.count("attention"));
        drawText(g, tr("gui.gensokyou.doll_terminal.summary.running", "运行中") + "  " + runCount,
                box.x() + 8, cardY + 17, cardW, 0xff527c49, true);
        drawText(g, tr("gui.gensokyou.doll_terminal.summary.idle", "空闲核心") + "  " + idleCount,
                box.x() + 8 + cardW + gap, cardY + 17, cardW, 0xff4d7f96, true);
        drawText(g, tr("gui.gensokyou.doll_terminal.summary.attention", "需要处理") + "  " + alertCount,
                box.x() + 8 + 2 * (cardW + gap), cardY + 17, cardW, 0xffa76050, true);
        drawTaskTableHeading(g, taskListBox);
        drawTaskRows(g, taskListBox);
        drawCorePool(g);
    }

    private void drawCompactTaskCenter(GuiGraphics g, Box box) {
        String running = Integer.toString(localTasks.busyCount());
        String idle = Integer.toString(localTasks.idleCount());
        String attention = Integer.toString(localTasks.count("attention"));
        String summary = tr("gui.gensokyou.doll_terminal.compact_summary", "运行中 %s · 空闲 %s · 需处理 %s")
                .formatted(running, idle, attention);
        drawText(g, summary + " · " + headerStatus(), box.x() + 8, box.y() + 7, box.w() - 16, INK, true);
        drawTaskRows(g, taskListBox);
    }

    private void drawTaskRows(GuiGraphics g, Box listBox) {
        g.fill(listBox.x(), listBox.y(), listBox.x() + listBox.w(), listBox.y() + 1, 0xffdfcda9);
        int rowY = listBox.y() + 4;
        List<String> filtered = filteredTasks();
        int rowH = taskRowHeight();
        int visible = Math.max(1, (listBox.h() - 4) / rowH);
        taskScroll = Math.clamp(taskScroll, 0, Math.max(0, filtered.size() - visible));
        clip(g, listBox);
        for (int i = 0; i < visible && i + taskScroll < filtered.size(); i++) {
            int index = Integer.parseInt(filtered.get(i + taskScroll));
            DollTerminalTasks.Task task = localTasks.find(index);
            if (task == null) continue;
            int y = rowY + i * rowH;
            boolean selectedRow = selectedTask == index;
            g.fill(listBox.x() + 1, y, listBox.x() + listBox.w() - 1, y + rowH - 3,
                    selectedRow ? 0xfff0e7f3 : listBox.contains(pointerX, pointerY) && pointerY >= y && pointerY < y + rowH - 3 ? 0xfff7ecd4 : 0xfffffaef);
            g.fill(listBox.x() + 1, y, listBox.x() + listBox.w() - 1, y + 1,
                    selectedRow ? GOLD : 0xffe7d9bd);
            g.fill(listBox.x()+2, y+1, listBox.x()+6, y+rowH-3, taskTone(task.state()).ink());
            if (selectedRow) g.renderOutline(listBox.x()+1,y,listBox.w()-5,rowH-3,VIOLET);
            int actionW = connection != null ? 169 : desktopLayout ? 62 : 39;
            int badgeW = connection != null ? 74 : desktopLayout ? 86 : 52;
            int coreW = connection != null ? 51 : desktopLayout || listBox.w() >= 330 ? desktopLayout ? 65 : 54 : 0;
            int right = listBox.x() + listBox.w() - (desktopLayout ? 10 : 4);
            int actionX = right - actionW;
            int coreX = actionX - coreW - (desktopLayout ? 10 : 3);
            int badgeX = coreX - badgeW - (desktopLayout ? 12 : 4);
            int textX = listBox.x() + (desktopLayout ? 16 : 8);
            int textW = Math.max(20, badgeX - textX - 8);
            int titleY = y + 5, detailY = y + 22;
            drawTaskText(g, taskName(task), textX, titleY, textW, INK, true, 1.25f);
            String mode = localText(task.shift() ? "mode.shift_short" : "mode.once_short");
            String progress = tr(task.detailKey(), task.detailKey());
            if (connection != null && !task.legacy()) {
                var run = localTasks.run(task);
                if (task.manageable()) progress = run.has("maxSteps") ? liveText("max_steps", run.get("maxSteps").getAsInt()) : liveText("steps", task.total());
                else if (task.state().equals("paused") || task.state().equals("running")) {
                    progress = liveText("actual_progress", task.step(), task.total());
                    if (task.state().equals("running") && run.has("eta")) progress += " · " + liveText("seconds", (run.get("eta").getAsLong() + 19) / 20);
                }
            }
            drawTaskText(g, mode + " · " + progress, textX, detailY, textW, MUTED, false, 1.02f);
            Box stateBox = new Box(badgeX, y + 7, badgeW, 24);
            drawTaskBadge(g, task.state(), stateBox);
            if (connection != null) centered(g, task.core() == 0 ? "—" : String.format(Locale.ROOT, "%02d", task.core()), coreX, y + 14, coreW, MUTED, false, 1.1f);
            else if (coreW > 0) drawTaskText(g, task.core() == 0
                            ? tr("gui.gensokyou.doll_terminal.unassigned", "待分派")
                            : tr("gui.gensokyou.doll_terminal.core_number", "核心 %s").formatted(task.core()),
                    coreX, y + 14, coreW, MUTED, false, 1.1f);
            for (String action : task.rowActions()) {
                Box actionBox = new Box(actionX, y + 6, connection == null ? actionW : 80, desktopLayout ? 27 : 20);
                drawTaskAction(g, actionBox, taskActionLabel(task, action, false), taskActionArt(action));
                addTaskHit(actionBox, listBox, task.id(), action);
                actionX += 89;
            }
            addTaskHit(new Box(listBox.x(), y, listBox.w(), rowH - 3), listBox, task.id(), "select");
        }
        if (filtered.isEmpty()) {
            boolean emptyLibrary = connection != null && localTasks.all().isEmpty();
            centered(g, emptyLibrary ? tr("gui.gensokyou.doll_terminal.empty_tasks", "尚未创建任务") : localText("empty_filter"), listBox.x() + 12, listBox.y() + listBox.h()/2 - 16, listBox.w() - 24, INK, true, 1.2f);
            centered(g, emptyLibrary ? tr("gui.gensokyou.doll_terminal.empty_tasks_hint", "在「操形」页编排并创建任务") : localText("empty_hint"), listBox.x() + 12, listBox.y() + listBox.h()/2 + 6, listBox.w() - 24, MUTED, false, 1f);
        }
        g.disableScissor();
        drawTaskScrollMarker(g, listBox, taskScroll, Math.max(0, filtered.size() - visible));
    }

    private void drawCorePool(GuiGraphics g) {
        Box box = taskStandBox;
        if (desktopLayout) desktopArt.sliced(g, "core-tray", box.x(), box.y(), box.w(), box.h());
        else drawNine(g, "core-tray", box.x(), box.y(), box.w(), box.h(), 15, 15);
        int pad = 27, headingY = box.y() + 17;
        int top = box.y() + 35, standSize = 30, cellHeight = 44;
        int capacity = Math.max(1, (box.w() - pad * 2) / 37);
        allCoresHit = previousCores = nextCores = null;
        drawTaskText(g, tr("gui.gensokyou.doll_terminal.doll_pool", "人形运行核心"), box.x() + pad, headingY, 102, INK, true, 1.05f);
        if (standCount == 0) {
            centered(g, localText("empty_cores"), box.x()+pad, top+12, box.w()-2*pad, MUTED, false, 1.15f);
            return;
        }
        allCoresHit = new Box(box.x()+box.w()-pad-72, headingY-5, 72, 19);
        centered(g, localText("view_cores"), allCoresHit.x(), headingY, allCoresHit.w(), allCoresHit.contains(pointerX,pointerY) ? INK : VIOLET, false, 1f);
        drawTaskText(g, localText("pool_count", localTasks.busyCount(), localTasks.idleCount()), box.x()+pad+107, headingY, 149, MUTED, false, 1f);
        int pages = Math.max(1, (standCount + capacity - 1) / capacity);
        dollScroll = Math.clamp(dollScroll, 0, pages - 1);
        if (pages > 1) {
            int px = allCoresHit.x() - 98;
            if (dollScroll > 0) previousCores = new Box(px,headingY-5,21,19);
            if (dollScroll+1 < pages) nextCores = new Box(px+65,headingY-5,21,19);
            centered(g,"<",px,headingY,21,previousCores == null ? 0xffc9bfae : VIOLET,true,1f);
            centered(g,(dollScroll+1)+" / "+pages,px+21,headingY,44,INK,false,1f);
            centered(g,">",px+65,headingY,21,nextCores == null ? 0xffc9bfae : VIOLET,true,1f);
        }
        int first = dollScroll * capacity;
        Box clipBox = new Box(box.x() + pad, top, box.w() - pad * 2, Math.max(1, box.y() + box.h() - top - 1));
        clip(g, clipBox);
        for (int i = 0; i < Math.min(capacity, standCount - first); i++) {
            int number = first + i + 1;
            int cellW = (box.w() - pad * 2) / capacity;
            int cellX = box.x() + (box.w() - capacity * cellW)/2 + i * cellW;
            int x = cellX + (cellW - standSize) / 2, y = top;
            if (!localTasks.deployed(number)) {
                g.fill(x,y,x+standSize,y+standSize,0xffeee6d6);
                g.renderOutline(x,y,standSize,standSize,0xffcabfa8);
                boolean unknown = connection != null && localTasks.stand(number) != null && !localTasks.stand(number).get("loaded").getAsBoolean();
                centered(g, unknown ? liveText("loading") : localText("empty_slot"), x+1, y+11, standSize-2, MUTED, false, .9f);
                centered(g, String.format(Locale.ROOT, "%02d", number), x, y+standSize+3, standSize, MUTED, false, 1f);
                coreHits.add(new CoreHit(new Box(cellX,y,cellW,cellHeight), number));
                continue;
            }
            var owner = localTasks.onCore(number);
            boolean busy = owner != null;
            if (desktopLayout) desktopArt.draw(g, busy ? "task-stand-busy" : "task-stand-idle", x, y, standSize, standSize);
            else drawArt(g, busy ? "task-stand-busy" : "task-stand-idle", x, y, standSize, standSize);
            drawDollPortrait(g, number, x, y, standSize);
            boolean selected = selectedDoll > 0 ? number == selectedDoll : busy && owner.id() == selectedTask;
            if (selected) g.renderOutline(x-2,y,standSize+4,standSize+2,VIOLET);
            if (busy && owner.state().equals("attention")) g.fill(x+24,y+1,x+29,y+6,0xffb63f33);
            centered(g, String.format(Locale.ROOT, "%02d", number), x, y+standSize+3, standSize, selected ? VIOLET : busy ? GREEN : MUTED, selected || busy, 1f);
            Box hit = intersectTaskBox(new Box(cellX, y, cellW, cellHeight), clipBox);
            if (hit != null) coreHits.add(new CoreHit(hit, number));
            if (hit != null && hit.contains(pointerX, pointerY)) g.renderOutline(x-1,y,standSize+2,standSize+1,GOLD);
        }
        g.disableScissor();
    }

    private void drawTaskDetail(GuiGraphics g) {
        Box box = detailBounds();
        if (!desktopLayout) drawText(g, tr("gui.gensokyou.doll_terminal.task_detail", "任务详情"),
                box.x() + 13, box.y() + 14, box.w() - 26, INK, true);
        if (connection != null && selectedDoll > 0) { drawDollDetail(g, box); return; }
        DollTerminalTasks.Task task = localTasks.find(selectedTask);
        if (task == null) {
            taskDetailScrollBox = null;
            taskDetailContentHeight = detailScroll = 0;
            drawTaskText(g, tr("gui.gensokyou.doll_terminal.select_task", "选择一项任务查看详情"),
                    box.x() + 14, box.y() + (desktopLayout ? 54 : 47), box.w() - 28, MUTED, false, 1.0f);
            return;
        }
        if (connection != null) { drawRealTaskDetail(g, box, task); return; }
        int pad = desktopLayout ? 24 : 12, x = box.x() + pad, w = box.w() - pad * 2;
        int actionHeight = desktopLayout ? 24 : 21;
        boolean attention = task.state().equals("attention"), occupied = task.occupiesCore();
        String title = localText(attention ? "attention_title" : task.state().equals("queued")
                ? "queued_title" : task.canStart() ? "ready_title" : "round_progress");
        String detail = tr(task.detailKey(), task.detailKey());
        String body = attention ? localText("attention_hint")
                : task.canStart() || task.state().equals("queued") ? localText("core_allocation") : null;
        String core = tr("gui.gensokyou.doll_terminal.run_core", "运行核心") + "  "
                + (task.core() == 0 ? localText("unoccupied") : localText("occupied", task.core()));
        String[] steps = attention
                ? new String[]{localText("step.taken"), localText("step.attention"), localText("step.ritual")}
                : task.state().equals("completed")
                ? new String[]{localText("step.target"), localText("step.collected"), localText("step.finished")}
                : new String[]{localText(task.step() > 0 ? "step.started" : "step.ready"), detail, localText("step.finish")};

        // Measure the current content before clamping, including every wrapped line.
        int nameHeight = drawTaskDetailParagraph(null, taskName(task), 0, 0, w, INK, true, 1.15f);
        int detailHeight = drawTaskDetailParagraph(null, detail, 0, 0, w - 20, INK, true, 1.0f);
        int bodyHeight = body == null ? 0 : drawTaskDetailParagraph(null, body, 0, 0, w - 20, MUTED, false, 0.9f);
        int coreHeight = occupied ? 0 : drawTaskDetailParagraph(null, core, 0, 0, w, MUTED, false, 0.9f);
        int stepsHeight = 0;
        for (String step : steps) stepsHeight += drawTaskDetailParagraph(null, step, 0, 0, w - 13, MUTED, false, 0.9f) + 3;
        taskDetailContentHeight = 2 + nameHeight + 3 + 14 + 24 + 14 + detailHeight
                + (body == null ? 0 : 3 + bodyHeight + 6) + (attention ? actionHeight + 4 : 0) + 8
                + (occupied ? 100 : coreHeight + 6) + 14 + stepsHeight + 4
                + (occupied ? 0 : 14);
        int top = box.y() + (desktopLayout ? 50 : 35), bottom = taskActionsTop(box, task) - 8;
        taskDetailScrollBox = new Box(x, top, w + 6, Math.max(1, bottom - top));
        detailScroll = Math.clamp(detailScroll, 0, Math.max(0, taskDetailContentHeight - taskDetailScrollBox.h()));
        int y = top + 2 - detailScroll;
        clip(g, taskDetailScrollBox);
        y += drawTaskDetailParagraph(g, taskName(task), x, y, w, INK, true, 1.15f) + 3;
        drawTaskText(g, localText("task_meta", String.format(Locale.ROOT, "%03d", task.id() + 1),
                        localText(task.shift() ? "mode.shift" : "mode.once")), x, y, w, MUTED, false, 0.9f);
        y += 14;
        drawTaskBadge(g, task.state(), new Box(x, y, 72, 20));
        drawTaskText(g, tr("gui.gensokyou.doll_terminal.step_progress", "进度 %s / %s").formatted(task.step(), task.total()),
                x + 82, y + 5, w - 82, MUTED, false, 0.9f);
        y += 24;

        int reasonTop = y;
        drawTaskText(g, title, x + 10, y, w - 20, attention ? GOLD : MUTED, true, 0.95f);
        y += 14;
        y += drawTaskDetailParagraph(g, detail, x + 10, y, w - 20, INK, true, 1.0f);
        if (body != null) {
            y += 3;
            y += drawTaskDetailParagraph(g, body, x + 10, y, w - 20, MUTED, false, 0.9f) + 6;
        }
        if (attention) {
            Box retry = new Box(x + 8, y, w - 8, actionHeight);
            drawTaskAction(g, retry, localText("action.retry"), "task-button-pause");
            addTaskHit(retry, taskDetailScrollBox, task.id(), "retry");
            y += actionHeight + 4;
        }
        g.fill(x, reasonTop, x + 2, y, attention ? GOLD : 0xffdfccaa);
        y += 8;

        if (occupied) {
            g.fill(x, y, x + w, y + 92, SURFACE);
            g.renderOutline(x, y, w, 92, 0xffdfccaa);
            int portrait = 30, handSize = 18;
            int handsX = x + w - 60;
            if (desktopLayout) desktopArt.draw(g, "portrait-frame", x + 8, y + 7, portrait, portrait);
            else drawArt(g, "portrait-frame", x + 8, y + 7, portrait, portrait);
            drawArt(g, "avatar-doll-" + AVATARS[(task.core() - 1) % AVATARS.length],
                    x + 8 + portrait / 4, y + 8, portrait / 2, portrait - 3);
            drawTaskText(g, tr("gui.gensokyou.doll_terminal.doll_number", "人形 %02d").formatted(task.core()),
                    x + 44, y + 10, handsX - x - 50, INK, true, 1.0f);
            drawTaskText(g, localText("spirit_spent", task.spent()), x + 44, y + 26,
                    handsX - x - 50, MUTED, false, 0.85f);
            drawTaskText(g, tr("gui.gensokyou.doll_terminal.left_hand", "左手"), handsX, y + 7, 24, MUTED, false, 0.9f);
            drawTaskText(g, tr("gui.gensokyou.doll_terminal.right_hand", "右手"), handsX + 27, y + 7, 25, MUTED, false, 0.9f);
            drawItemSlot(g, handsX, y + 22, ItemStack.EMPTY, handSize);
            drawItemSlot(g, handsX + 27, y + 22, ItemStack.EMPTY, handSize);
            drawTaskText(g, tr("gui.gensokyou.doll_terminal.inventory", "随身背包"), x + 8, y + 48, w - 16, MUTED, false, 0.9f);
            int slot = Math.min(20, (w - 16) / 9), inventoryX = x + (w - slot * 9) / 2;
            for (int i = 0; i < 9; i++) {
                ItemStack item = ItemStack.EMPTY;
                if (i == 0 && (task.core() == 1 || task.core() == 5)) {
                    item = stack(task.core() == 1 ? "minecraft:sand" : "minecraft:diamond");
                    item.setCount(task.core() == 1 ? 8 : 1);
                }
                drawItemSlot(g, inventoryX + i * slot, y + 63, item, slot);
                if (item.getCount() > 1) drawText(g, Integer.toString(item.getCount()), inventoryX + i * slot + slot - 7,
                        y + 63 + slot - 10, 6, INK, false);
            }
            y += 100;
        } else {
            y += drawTaskDetailParagraph(g, core, x, y, w, MUTED, false, 0.9f) + 6;
        }
        drawTaskText(g, localText("round_progress"), x, y, w, MUTED, true, 1.0f);
        y += 14;
        for (int index = 0; index < steps.length; index++) {
            int color = task.state().equals("completed") || index == 0 && task.step() > 0 ? GREEN : index == 1 && !task.canStart() ? GOLD : MUTED;
            g.fill(x + 2, y + 3, x + 5, y + 6, color);
            y += drawTaskDetailParagraph(g, steps[index], x + 13, y, w - 13, color, false, 0.9f) + 3;
        }
        y += 4;
        if (!occupied) {
            drawTaskText(g, localText("spirit_spent", task.spent()), x, y, w, MUTED, false, 0.9f);
            y += 14;
        }
        g.disableScissor();
        drawTaskScrollMarker(g, taskDetailScrollBox, detailScroll, Math.max(0, taskDetailContentHeight - taskDetailScrollBox.h()));
        int actionTop = taskActionsTop(box, task);
        g.fill(x, actionTop - 5, x + w, actionTop - 4, 0xffe4d3b3);
    }

    private String headerStatus() {
        if (connection == null) return tr("gui.gensokyou.doll_terminal.header.rehearsal", "本地演练");
        return "T" + connection.summary.get("tier").getAsInt() + " · " + liveText(connection.summary.get("enabled").getAsBoolean() ? "ready" : "recovery");
    }
    private static String compactPower(long value) {
        if (value < 10_000) return Long.toString(value);
        boolean chinese = net.minecraft.client.Minecraft.getInstance().getLanguageManager().getSelected().equals("zh_cn");
        long unit = chinese ? value >= 100_000_000 ? 100_000_000 : 10_000 : value >= 1_000_000 ? 1_000_000 : 1_000;
        String suffix = chinese ? unit == 10_000 ? "万" : "亿" : unit == 1_000 ? "k" : "M";
        return java.math.BigDecimal.valueOf(value).divide(java.math.BigDecimal.valueOf(unit), 1, java.math.RoundingMode.DOWN).stripTrailingZeros().toPlainString() + suffix;
    }

    private void selectDoll(int number) {
        pendingGraph = null;
        selectedDoll = number; detailScroll = 0;
        requestDoll(number);
        updateTaskWidgets();
    }

    private void requestDoll(int number) {
        var stand = localTasks.stand(number);
        if (stand != null && stand.has("id")) connection.send("doll", java.util.UUID.fromString(stand.get("id").getAsString()), 0, Integer.toString(number - 1));
    }

    private com.bitsson.gensokyou.entity.AliceDollEntity.Appearance dollAppearance(int number) {
        var stand = localTasks.stand(number);
        return stand == null || !stand.has("seed") ? null : com.bitsson.gensokyou.entity.AliceDollEntity.Appearance.randomFor(
                new java.util.UUID(0, stand.get("seed").getAsLong()));
    }

    private void drawDollPortrait(GuiGraphics g, int number, int x, int y, int size) {
        if (connection == null) {
            drawArt(g, "avatar-doll-" + AVATARS[(number - 1) % AVATARS.length], x + size / 4, y + 1, size / 2, size - 3);
            return;
        }
        var stand = localTasks.stand(number);
        if (stand == null || !stand.has("seed")) return;
        ItemStack preview = new ItemStack(com.bitsson.gensokyou.registry.ModItems.DOLL.get());
        preview.set(com.bitsson.gensokyou.registry.ModDataComponents.DOLL_IDENTITY.get(), new com.bitsson.gensokyou.item.DollIdentity(
                java.util.UUID.fromString(stand.get("id").getAsString()), stand.get("seed").getAsLong()));
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(size / 16f, size / 16f, 1);
        g.renderItem(preview, 0, 0);
        g.pose().popPose();
    }

    private void drawRealTaskDetail(GuiGraphics g, Box box, DollTerminalTasks.Task task) {
        int x = box.x() + 24, w = box.w() - 48, top = box.y() + 50;
        List<String> lines = new ArrayList<>();
        lines.add(taskName(task));
        lines.add(localText(task.shift() ? "mode.shift" : "mode.once") + " · " + tr(task.detailKey(), task.detailKey()));
        JsonObject run = localTasks.run(task);
        int price = run.has("price") ? run.get("price").getAsInt() : task.total();
        if (!task.manageable() && task.runVersion() > 0) {
            lines.add(liveText("actual_progress", task.step(), task.total()));
            if (run.has("reason") && run.get("reason").getAsString().contains(":")) lines.add(sensorSummary(run));
            if (task.core() > 0) lines.add(liveText("stand", task.core()));
            if (run.has("target")) lines.add(run.get("target").getAsString());
            if (run.has("assignment") && run.get("assignment").getAsBoolean() && run.has("variable"))
                lines.add(liveText("assigning", run.get("variable").getAsString()));
            if (run.has("condition") && run.get("condition").getAsBoolean()) lines.add(liveText("undecided"));
            if (routeGraph != null && routeRequest.matches(task)) for (String id : routeGraph.choices.keySet())
                lines.add("#" + routeGraph.stepOf(id) + "  " + routeGraph.decisionLabel(id));
            if (run.has("eta") && task.state().equals("running")) lines.add(liveText("eta", (run.get("eta").getAsLong() + 19) / 20));
            lines.add(liveText("cost", price, run.has("reserved") ? run.get("reserved").getAsInt() : 0, task.spent()));
        } else if (!task.legacy()) {
            lines.add(liveText("estimate", price));
        }
        String graph = localTasks.graph(task.id());
        boolean running = !task.manageable() && task.runVersion() > 0;
        if (running ? actualRoute != null && routeRequest.matches(task) : !graph.isBlank()) {
            try {
                var document = DollTaskGraph.stored(graph, true);
                var moves = running ? actualRoute : document.movement(Map.of());
                if (document.operations() && document.program().queryCount() > 0) {
                    var p = document.program();
                    lines.add(liveText("sensor_estimate", p.queryCount(), p.maxRadius(), p.queryPrice()));
                    if (!running && moves.size() < document.moveCards()) lines.add(liveText("sensor_pending"));
                }
                lines.add(liveText(!running && document.conditional() ? "max_steps" : "route", !running ? document.workCards() : task.total()));
                for (var move : moves) {
                    var target = move.target();
                    int number = running && routeGraph != null ? routeGraph.stepOf(move.nodeId()) : document.stepOf(move.nodeId());
                    if (number <= 0) number = 0;
                    lines.add(String.format(Locale.ROOT, "%02d   %s", number, target.coordinates()));
                    if (!target.dimension().equals(connection.opened.dimension())) lines.add(liveText("other_target", number, DollGraphEditor.dimensionName(target.dimension())));
                }
            } catch (RuntimeException ignored) { lines.add(liveText("legacy")); }
        }
        if (task.manageable() && task.runVersion() > 0) {
            boolean prior = run.has("lastStatus");
            lines.add(liveText("last_run"));
            lines.add(liveText("result", runLabel(run.get(prior ? "lastStatus" : "status").getAsString()),
                    run.get(prior ? "lastStep" : "step").getAsInt(), run.get(prior ? "lastSpent" : "spent").getAsLong()));
        }
        if (task.legacy()) lines.add(liveText("actual_progress", task.step(), task.total()));
        drawRealLines(g, lines, x, top, w, taskActionsTop(box, task) - 10);
    }

    private void drawRealLines(GuiGraphics g, List<String> lines, int x, int top, int w, int bottom) {
        taskDetailScrollBox = new Box(x, top, w, Math.max(1, bottom - top));
        taskDetailContentHeight = realParagraphs(null, lines, x, 0, w);
        detailScroll = Math.clamp(detailScroll, 0, Math.max(0, taskDetailContentHeight - taskDetailScrollBox.h()));
        int y = top - detailScroll; clip(g, taskDetailScrollBox);
        realParagraphs(g, lines, x, y, w);
        g.disableScissor(); drawTaskScrollMarker(g, taskDetailScrollBox, detailScroll, Math.max(0, taskDetailContentHeight - taskDetailScrollBox.h()));
    }

    private int realParagraphs(GuiGraphics g, List<String> lines, int x, int y, int width) {
        int start = y;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            boolean section = selectedDoll == 0 && (line.equals(liveText("last_run")) || i == 3 && localTasks.find(selectedTask).manageable());
            if (section) {
                y += 5;
                if (g != null) g.fill(x, y, x + width, y + 1, 0xffd8c4a0);
                y += 14;
            }
            y += drawTaskDetailParagraph(g, line, x, y, width, INK, i == 0 || section, i == 0 ? 1.55f : section ? 1.3f : 1.16f) + 12;
        }
        return y - start;
    }

    private void drawDollDetail(GuiGraphics g, Box box) {
        int x = box.x() + 24, w = box.w() - 48, top = box.y() + 54;
        var stand = localTasks.stand(selectedDoll);
        List<String> lines = new ArrayList<>();
        if (stand == null || !stand.get("loaded").getAsBoolean() || !stand.has("id")) {
            lines.add(stand == null || !stand.get("loaded").getAsBoolean() ? liveText("loading") : localText("empty_slot"));
            drawRealLines(g, lines, x, top, w, box.y() + box.h() - 60); return;
        }
        var appearance = dollAppearance(selectedDoll);
        if (appearance != null) {
            lines.add(liveText("color." + appearance.color().textureName()));
            lines.add(liveText("appearance", liveText("hair." + appearance.hair().name().toLowerCase(Locale.ROOT)),
                    liveText("collar." + appearance.collar().name().toLowerCase(Locale.ROOT)),
                    liveText("waist." + appearance.waist().name().toLowerCase(Locale.ROOT)),
                    liveText("headwear." + appearance.headwear().name().toLowerCase(Locale.ROOT))));
        }
        lines.add(stand.get("busy").getAsBoolean() ? liveText("busy") : localText("idle"));
        lines.add(liveText("location." + stand.get("location").getAsString().toLowerCase(Locale.ROOT)) + " · "
                + liveText("custody." + stand.get("custody").getAsString().toLowerCase(Locale.ROOT)));
        if (stand.has("eta")) lines.add(liveText("eta", (stand.get("eta").getAsLong() + 19) / 20));
        int y = box.y() + box.h() - 164;
        drawRealLines(g, lines, x, top, w, y - 17);
        g.fill(x, y - 12, x + w, y - 11, 0xffd8c4a0);
        ItemStack doll = dollDetails.get(selectedDoll);
        var identity = doll == null ? null : doll.get(com.bitsson.gensokyou.registry.ModDataComponents.DOLL_IDENTITY.get());
        if (identity == null || !identity.id().toString().equals(stand.get("id").getAsString())) {
            drawTaskText(g, liveText("loading"), x, y + 40, w, MUTED, false, 1); return;
        }
        var inventory = com.bitsson.gensokyou.item.DollInventory.load(doll);
        drawDollPortrait(g, selectedDoll, x + 5, y, 32);
        drawTaskText(g, tr("gui.gensokyou.doll_terminal.left_hand", "左手"), x + 54, y, 50, MUTED, false, 1);
        drawTaskText(g, tr("gui.gensokyou.doll_terminal.right_hand", "右手"), x + 115, y, 50, MUTED, false, 1);
        drawItemSlot(g, x + 54, y + 17, inventory.get(10), 22); drawItemSlot(g, x + 115, y + 17, inventory.get(9), 22);
        drawTaskText(g, tr("gui.gensokyou.doll_terminal.inventory", "随身背包"), x, y + 52, w, MUTED, false, 1);
        int size = Math.min(20, w / 9);
        for (int i = 0; i < 9; i++) drawItemSlot(g, x + i * size, y + 72, inventory.get(i), size);
        if (new Box(x + 54, y + 17, 22, 22).contains(pointerX, pointerY) && !inventory.get(10).isEmpty()) g.renderTooltip(font, inventory.get(10), pointerX, pointerY);
        if (new Box(x + 115, y + 17, 22, 22).contains(pointerX, pointerY) && !inventory.get(9).isEmpty()) g.renderTooltip(font, inventory.get(9), pointerX, pointerY);
        for (int i = 0; i < 9; i++) if (new Box(x + i * size, y + 72, size, size).contains(pointerX, pointerY) && !inventory.get(i).isEmpty()) g.renderTooltip(font, inventory.get(i), pointerX, pointerY);
    }

    private void showDialog(DollLocalTaskDialog dialog) { childScreen = true; minecraft.setScreen(dialog); }

    @Override public void onClose() {
        if (flowPreview != null) { closeFlowPreview(); return; }
        if (connection == null) { super.onClose(); return; }
        if (busy()) return;
        if (prompt != null) { answer(false); return; }
        if (graphEditor.changedOriginal()) { ask(Prompt.CLOSE); return; }
        closing = true; connection.save(graphEditor.draftSnapshot());
        if (connection.canClose(graphEditor.draftSnapshot())) { connection.close(); super.onClose(); }
    }
    @Override public void removed() {
        if (connection != null && !childScreen && !closing) { connection.save(graphEditor.draftSnapshot()); connection.close(); }
    }

    private int drawTaskDetailParagraph(GuiGraphics g, String text, int x, int y, int width,
                                        int color, boolean bold, float scale) {
        float actualScale = desktopLayout ? scale : 1.0f;
        Component content = Component.literal(text).withStyle(bold
                ? net.minecraft.ChatFormatting.BOLD : net.minecraft.ChatFormatting.RESET);
        var lines = font.split(content, Math.max(1, (int) (width / actualScale)));
        int lineHeight = font.lineHeight + 2;
        if (g != null) {
            g.pose().pushPose();
            g.pose().translate(x, y, 0);
            g.pose().scale(actualScale, actualScale, 1);
            for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), 0, i * lineHeight, color, false);
            g.pose().popPose();
        }
        return (int) Math.ceil(lines.size() * lineHeight * actualScale);
    }

    private ItemStack stack(String id) {
        ResourceLocation location = ResourceLocation.parse(id);
        return BuiltInRegistries.ITEM.getOptional(location).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    private void drawItemSlot(GuiGraphics g, int x, int y, ItemStack stack) {
        drawItemSlot(g, x, y, stack, 18);
    }

    private void drawItemSlot(GuiGraphics g, int x, int y, ItemStack stack, int size) {
        g.fill(x, y, x + size, y + size, 0xfff4ead7);
        g.fill(x, y, x + size, y + 1, 0xffc9b38b);
        g.fill(x, y + size - 1, x + size, y + size, 0xffc9b38b);
        g.fill(x, y, x + 1, y + size, 0xffc9b38b);
        g.fill(x + size - 1, y, x + size, y + size, 0xffc9b38b);
        if (stack.isEmpty()) return;
        g.renderItem(stack, x + (size - 16) / 2, y + (size - 16) / 2);
        String count = Integer.toString(stack.getCount());
        g.pose().pushPose();
        g.pose().translate(x + size - 1, y + size - 1, 220);
        g.pose().scale(.8f, .8f, 1);
        int left = -font.width(count) - 1;
        g.fill(left-1,-10,0,0,0xe0433023);
        g.drawString(font, count, left, -9, 0xfffff9df, false);
        g.pose().popPose();
    }

    private void drawTaskText(GuiGraphics g, String text, int x, int y, int maxWidth, int color, boolean bold, float scale) {
        if (desktopLayout) drawDesktopText(g, text, x, y, maxWidth, color, bold, scale);
        else drawText(g, text, x, y, maxWidth, color, bold);
    }

    private record TaskTone(int ink, int paper, String glyph) { }
    private static TaskTone taskTone(String state) {
        return switch (state) {
            case "running" -> new TaskTone(0xff226440, 0xffd4eed7, "▶");
            case "attention" -> new TaskTone(0xffa32625, 0xffffd7ce, "!");
            case "waiting" -> new TaskTone(0xff854506, 0xffffe4a5, "…");
            case "queued" -> new TaskTone(0xff785120, 0xfff3e6c5, "≡");
            case "paused" -> new TaskTone(0xff64428a, 0xffe4d7f6, "Ⅱ");
            case "completed" -> new TaskTone(0xff27597b, 0xffd9ebfa, "✓");
            case "cancelled" -> new TaskTone(0xff634944, 0xffe9ddd8, "■");
            default -> new TaskTone(0xff555557, 0xffe8e7e2, "○");
        };
    }

    private void drawTaskBadge(GuiGraphics g, String state, Box box) {
        var tone = taskTone(state);
        int x = box.x(), y = box.y(), h = box.h();
        g.fill(x,y,x+box.w(),y+h,tone.paper());
        g.fill(x,y,x+19,y+h,tone.ink());
        centered(g,tone.glyph(),x+1,y+(h-10)/2,17,0xffffffff,true,1.12f);
        centered(g,stateLabel(state),x+21,y+(h-10)/2,box.w()-23,tone.ink(),true,1.1f);
    }

    private void drawTaskAction(GuiGraphics g, Box box, String text, String sprite) {
        if (desktopLayout) desktopArt.sliced(g, sprite, box.x(), box.y(), box.w(), box.h());
        else drawNine(g, sprite, box.x(), box.y(), box.w(), box.h(), 12, 8);
        if (box.contains(pointerX,pointerY)) g.renderOutline(box.x(), box.y(), box.w(), box.h(), GOLD);
        boolean primary = sprite.equals("button-primary");
        centered(g, text, box.x()+5, box.y()+(box.h()-11)/2, box.w()-10, sprite.equals("task-button-stop") ? 0xff8d3227 : INK,
                primary || sprite.equals("task-button-selected"), Math.min(primary ? 1.4f : 1.19f, (box.w()-12f) / Math.max(1, font.width(text))));
    }

    private void drawTaskTableHeading(GuiGraphics g, Box list) {
        int y = list.y() - 15;
        int x = list.x() + (desktopLayout ? 16 : 7);
        drawTaskText(g, localText("table.task"), x, y, Math.max(30, list.w() / 2), MUTED, false, 1.15f);
        int actionW = connection != null ? 169 : desktopLayout ? 62 : 39;
        int coreW = connection != null ? 51 : desktopLayout || list.w() >= 330 ? desktopLayout ? 65 : 54 : 0;
        int badgeW = connection != null ? 74 : desktopLayout ? 86 : 52;
        int right = list.x() + list.w() - (desktopLayout ? 10 : 4);
        centered(g, localText("table.action"), right - actionW, y, actionW, MUTED, false, 1.1f);
        if (coreW > 0) drawTaskText(g, localText("table.core"), right - actionW - coreW - (desktopLayout ? 10 : 3),
                y, coreW, MUTED, false, 1.1f);
        drawTaskText(g, localText("table.status"), right - actionW - coreW - badgeW - (desktopLayout ? 22 : 7),
                y, badgeW, MUTED, false, 1.1f);
    }

    private final class TaskDetailButton extends Button {
        private final String sprite;

        TaskDetailButton(Box bounds, String text, String sprite, Runnable action) {
            super(bounds.x(), bounds.y(), bounds.w(), bounds.h(), Component.literal(text),
                    button -> action.run(), supplier -> supplier.get());
            this.sprite = sprite;
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            drawTaskAction(graphics, new Box(getX(), getY(), getWidth(), getHeight()), getMessage().getString(), sprite);
            if (!active) graphics.fill(getX(), getY(), getX()+getWidth(), getY()+getHeight(), 0x80eee6d3);
            if (isFocused() && !isHovered()) graphics.renderOutline(getX(), getY(), getWidth(), getHeight(), GOLD);
        }
    }

    private static Box intersectTaskBox(Box box, Box bounds) {
        int x = Math.max(box.x(), bounds.x()), y = Math.max(box.y(), bounds.y());
        int right = Math.min(box.x() + box.w(), bounds.x() + bounds.w());
        int bottom = Math.min(box.y() + box.h(), bounds.y() + bounds.h());
        return right > x && bottom > y ? new Box(x, y, right - x, bottom - y) : null;
    }

    private void addTaskHit(Box box, Box bounds, int id, String action) {
        Box hit = intersectTaskBox(box, bounds);
        if (hit != null) taskHits.add(new TaskHit(hit, bounds, id, action));
    }

    private void drawTaskScrollMarker(GuiGraphics g, Box bounds, int position, int max) {
        if (max <= 0) return;
        int extent = bounds == taskListBox ? (bounds.h()-4)/taskRowHeight() : bounds.h();
        int thumb = Math.min(bounds.h(), Math.max(10, bounds.h()*extent/(max+extent)));
        int y = bounds.y() + (bounds.h() - thumb) * Math.min(position, max) / max;
        int x = bounds.x()+bounds.w()-3;
        g.fill(x,bounds.y(),x+3,bounds.y()+bounds.h(),0xffebe0ca);
        g.fill(x,y,x+3,y+thumb,0xffa18457);
    }

    private Box taskNoticeBox() {
        return new Box(taskDirectoryBox.x() + 24, taskDirectoryBox.y() + taskDirectoryBox.h() - 68,
                taskDirectoryBox.w() - 48, 40);
    }

    private void drawTaskNotice(GuiGraphics g) {
        boolean active = System.currentTimeMillis() < taskNoticeUntil;
        String notice = active ? hint : connection == null ? localText("scope") : connection.statusText();
        if (!desktopLayout) {
            drawText(g, notice, outerX + 10, footerY + 10, outerW - 20, MUTED, false);
            return;
        }
        Box b = taskNoticeBox();
        if (active) {
            g.fill(b.x(), b.y(), b.x() + b.w(), b.y() + b.h(), 0xff55405d);
            g.fill(b.x(), b.y(), b.x() + 2, b.y() + b.h(), GOLD);
        }
        int lineWidth = b.w() - 8;
        if (font.width(notice) > lineWidth && font.width(notice) <= lineWidth * 2)
            lineWidth = Math.min(lineWidth, font.width(notice) / 2 + 10);
        var lines = font.split(Component.literal(notice), lineWidth);
        int shown = Math.min(3, lines.size());
        int y = b.y() + (b.h() - shown * 11) / 2 + 1;
        for (int i = 0; i < shown; i++) {
            var line = lines.get(i);
            g.drawString(font, line, b.x() + (b.w() - font.width(line)) / 2, y + i * 11,
                    active ? 0xfffff0cf : MUTED, false);
        }
        if (shown < lines.size() && b.contains(pointerX, pointerY))
            g.renderTooltip(font, Component.literal(notice), pointerX, pointerY);
    }

    private void setTaskNotice(String text) {
        hint = text;
        taskNoticeUntil = System.currentTimeMillis() + 3500;
    }

    private void drawText(GuiGraphics g, String text, int x, int y, int maxWidth, int color, boolean bold) {
        if (text == null || text.isEmpty() || maxWidth <= 0) return;
        var style = bold ? net.minecraft.ChatFormatting.BOLD : net.minecraft.ChatFormatting.RESET;
        Component visible = Component.literal(text).withStyle(style);
        if (font.width(visible) > maxWidth) {
            String ellipsis = "…";
            String cut = text;
            while (!cut.isEmpty() && font.width(Component.literal(cut + ellipsis).withStyle(style)) > maxWidth)
                cut = cut.substring(0, cut.offsetByCodePoints(cut.length(), -1));
            visible = Component.literal(cut + ellipsis).withStyle(style);
        }
        g.drawString(font, visible, x, y, color, false);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        drawTerminal(viewport.new Graphics(minecraft, graphics.bufferSource()),
                (int) Math.floor(viewport.x(mouseX)), (int) Math.floor(viewport.y(mouseY)), partialTick);
    }

    private DollVariableDialog variables() { return page == Page.EDITOR ? graphEditor.variables : launch; }

    private void drawTerminal(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int x = mouseX, y = mouseY;
        if (variables() != null) mouseX = mouseY = -100;
        if (flowPreview != null) mouseX = mouseY = -100;
        if (desktopLayout) drawDesktop(graphics, mouseX, mouseY);
        else {
            drawHeader(graphics);
            if (page == Page.EDITOR) graphEditor.render(graphics, mouseX, mouseY, partialTick);
            else drawTaskPage(graphics, mouseX, mouseY, partialTick);
        }
        for (InputSurface surface : inputBoxes) {
            clip(graphics, surface.clip());
            Box box = surface.box();
            graphics.fill(box.x(), box.y(), box.x() + box.w(), box.y() + box.h(), SURFACE);
            graphics.renderOutline(box.x(), box.y(), box.w(), box.h(), 0xffcdbb97);
            if (surface.clip() != null) graphics.disableScissor();
        }
        for (var renderable : renderables) {
            Box bounds = renderable instanceof AbstractWidget widget ? widgetClips.get(widget) : null;
            clip(graphics, bounds);
            boolean acceptsMouse = bounds == null || bounds.contains(mouseX, mouseY);
            renderable.render(graphics, acceptsMouse ? mouseX : -100, acceptsMouse ? mouseY : -100, partialTick);
            if (bounds != null) graphics.disableScissor();
        }
        if (variables() != null) { variables().render(graphics, x, y); return; }
        if (flowPreview != null) { flowPreview.render(graphics, font, desktopArt); return; }
        if (prompt != null) { drawPrompt(graphics, mouseX, mouseY, partialTick); return; }
        if (connection != null && mouseX >= outerW - 116 && mouseY >= 22 && mouseY < 56) {
            graphics.renderTooltip(font, Component.literal(connection.summary.get("stored").getAsLong() + " / " + connection.summary.get("capacity").getAsLong()), mouseX, mouseY);
        }
        for (var renderable : renderables) {
            if (renderable instanceof DollEditorScreen.TerminalButton button && button.visible
                    && button.tooltipKey != null && (button.isHoveredOrFocused()
                    || mouseX >= button.getX() && mouseX < button.getX() + button.getWidth()
                    && mouseY >= button.getY() && mouseY < button.getY() + button.getHeight())) {
                graphics.renderTooltip(font, Component.translatable(button.tooltipKey), mouseX, mouseY);
                break;
            }
        }
        if (page == Page.TASKS) {
            for (CoreHit hit : coreHits) if (hit.box().contains(mouseX, mouseY)) {
                if (!localTasks.deployed(hit.number())) {
                    graphics.renderTooltip(font, Component.literal(localText("slot_hint",hit.number())), mouseX, mouseY);
                    return;
                }
                var owner = localTasks.onCore(hit.number());
                String caption = tr("gui.gensokyou.doll_terminal.doll_number", "人形 %s").formatted(hit.number())
                        + " · " + (owner == null ? localText("idle") : taskName(owner) + " · " + stateLabel(owner.state()));
                graphics.renderTooltip(font, Component.literal(caption), mouseX, mouseY);
                return;
            }
            for (TaskHit hit : taskHits) if (hit.region() == taskListBox && hit.box().contains(mouseX, mouseY)) {
                var task = localTasks.find(hit.taskId());
                if (hit.action().equals("select") && task != null && font.width(taskName(task)) * 1.4 > taskListBox.w()-269)
                    graphics.renderTooltip(font, Component.literal(taskName(task)), mouseX, mouseY);
                break;
            }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        mouseX = viewport.x(mouseX);
        mouseY = viewport.y(mouseY);
        if (variables() != null) { if (button == 0) variables().click(mouseX, mouseY); return true; }
        if (flowPreview != null) { flowPreview.press(mouseX, mouseY, button); return true; }
        if (busy()) return true;
        if (prompt != null) {
            if (button == 0 && CANCEL.contains(mouseX, mouseY)) answer(false);
            else if (button == 0 && CONFIRM.contains(mouseX, mouseY)) answer(true);
            else if (prompt == Prompt.COPY) copyName.mouseClicked(mouseX, mouseY, button);
            return true;
        }
        if (page == Page.EDITOR && graphEditor.modalOpen()) return graphEditor.mouseClicked(mouseX, mouseY, button);
        for (var child : List.copyOf(children())) {
            if (child instanceof AbstractWidget widget) {
                Box bounds = widgetClips.get(widget);
                if (bounds != null && !bounds.contains(mouseX, mouseY)) continue;
            }
            if (child.mouseClicked(mouseX, mouseY, button)) {
                // A click may replace every widget. Only focus a surviving child.
                if (flowPreview == null && children().contains(child)) {
                    setFocused(child);
                    if (button == 0) setDragging(true);
                }
                return true;
            }
        }
        if (page == Page.EDITOR) return graphEditor.mouseClicked(mouseX, mouseY, button);
        setFocused(null);
        return taskMouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (variables() != null) return true;
        if (flowPreview != null) { flowPreview.drag(button, viewport.dx(dragX), viewport.dy(dragY)); return true; }
        if (busy() || prompt != null) return true;
        mouseX = viewport.x(mouseX);
        mouseY = viewport.y(mouseY);
        dragX = viewport.dx(dragX);
        dragY = viewport.dy(dragY);
        if (page == Page.EDITOR) return graphEditor.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (variables() != null) return true;
        if (flowPreview != null) { flowPreview.release(button); return true; }
        if (busy() || prompt != null) return true;
        mouseX = viewport.x(mouseX);
        mouseY = viewport.y(mouseY);
        if (page == Page.EDITOR) return graphEditor.mouseReleased(mouseX, mouseY, button);
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (variables() != null) { variables().scroll(deltaY); return true; }
        if (flowPreview != null) { flowPreview.scroll(viewport.x(mouseX), viewport.y(mouseY), deltaY); return true; }
        if (busy() || prompt != null) return true;
        mouseX = viewport.x(mouseX);
        mouseY = viewport.y(mouseY);
        if (page == Page.EDITOR) return graphEditor.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
        if (taskMouseScrolled(mouseX, mouseY, deltaX, deltaY)) return true;
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (variables() != null) { variables().key(keyCode, scanCode, modifiers); return true; }
        if (flowPreview != null) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) closeFlowPreview();
            return true;
        }
        if (busy()) return true;
        if (prompt != null) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) answer(false);
            else if (keyCode == GLFW.GLFW_KEY_TAB) confirmFocused = !confirmFocused;
            else if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) answer(confirmFocused);
            else if (prompt == Prompt.COPY) copyName.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        if (page == Page.EDITOR && graphEditor.keyPressed(keyCode, scanCode, modifiers)) return true;
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && overlay != Overlay.NONE) {
            overlay = Overlay.NONE;
            refreshWidgets();
            return true;
        }
        if (page == Page.TASKS && taskKeyPressed(keyCode, scanCode, modifiers)) return true;
        if (preview && keyCode == GLFW.GLFW_KEY_F6 && !(getFocused() instanceof EditBox)) {
            previewSetDollCount(previewDollCount == 16 ? 32 : previewDollCount == 32 ? 64 : 16);
            refreshWidgets();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public boolean charTyped(char character, int modifiers) {
        if (variables() != null) { variables().character(character, modifiers); return true; }
        if (flowPreview != null) return true;
        if (prompt != null || busy()) { if (prompt == Prompt.COPY) copyName.charTyped(character, modifiers); return true; }
        return page == Page.EDITOR ? graphEditor.charTyped(character, modifiers) : super.charTyped(character, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (flowPreview != null) return true;
        return page == Page.EDITOR ? graphEditor.keyReleased(keyCode, scanCode, modifiers) : super.keyReleased(keyCode, scanCode, modifiers);
    }

    private final class TerminalButton extends Button {
        private final ButtonStyle style;
        private final String artName;
        private String tooltipKey;
        private int filterIndex = -1;

        TerminalButton(int x, int y, int w, int h, String text, ButtonStyle style, String artName, Runnable action) {
            super(x, y, w, h, Component.literal(text), button -> action.run(), supplier -> supplier.get());
            this.style = style;
            this.artName = artName;
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (!visible) return;
            if (desktopLayout) {
                drawDesktopButton(graphics, this);
                return;
            }
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            String image = style == ButtonStyle.TAB ? (page == Page.TASKS && getMessage().getString().equals(tr("gui.gensokyou.doll_terminal.tab.tasks", "任务"))
                    ? "tab-task" : page == Page.EDITOR && getMessage().getString().equals(tr("gui.gensokyou.doll_terminal.tab.editor", "操形"))
                    ? "tab-editor" : artName)
                    : artName;
            int[] size = artSize(image);
            drawNine(graphics, image, x, y, w, h, Math.min(12, size[0] / 4), Math.min(8, size[1] / 4));
            if (isHoveredOrFocused() && active) graphics.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0x22fff2c9);
            if (!active) graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0x557a725e);
            int color = active ? INK : 0xff9f947f;
            int textY = y + Math.max(2, (h - 9) / 2);
            drawText(graphics, getMessage().getString(), x + 4, textY, w - 8, color, style == ButtonStyle.PRIMARY || isHoveredOrFocused());
        }
    }
}
