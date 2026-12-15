package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.ModelRitualAssembly;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.item.DollItem;
import com.bitsson.gensokyou.network.DollWorkshopStatePayload;
import com.bitsson.gensokyou.network.DollWorkshopSubmitPayload;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Server-thread viewer leases, independent of containerMenu and enabled state. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class DollTerminalSessions {
    public static final int TTL_TICKS = 100;
    private static final UUID NONE = DollWorkshopSubmitPayload.NONE;
    private static final Map<UUID, Viewer> VIEWERS = new HashMap<>();
    private static final class Viewer {
        final ServerPlayer player; final BlockPos pos; final ResourceLocation dimension; final UUID workshop, session = UUID.randomUUID();
        final Map<UUID, DollWorkshopStatePayload> receipts = new LinkedHashMap<>();
        final DollWorkshop runtime;
        long heartbeat, sequence, rateTick; int requests;
        Viewer(ServerPlayer player, RitualCoreBlockEntity core) {
            this.player = player; pos = core.getBlockPos().immutable(); dimension = player.serverLevel().dimension().location();
            workshop = ((DollWorkshopState) core.behaviorState()).library().id(); heartbeat = player.serverLevel().getGameTime();
            runtime = ((DollWorkshopState) core.behaviorState()).runtime();
        }
    }
    private DollTerminalSessions() { }

    public static boolean open(ServerPlayer player, RitualCoreBlockEntity core) {
        if (!accessible(player, core.getBlockPos(), player.serverLevel().dimension().location())) return false;
        DollWorkshopState state = (DollWorkshopState) core.behaviorState(); state.bindContext(core); core.markDirty();
        if (!state.available()) return false;
        if (!VIEWERS.containsKey(player.getUUID()) && VIEWERS.size() >= 128) return false;
        Viewer viewer = new Viewer(player, core); VIEWERS.put(player.getUUID(), viewer);
        send(viewer, "open", NONE, "", summary(core), ItemStack.EMPTY);
        draft(viewer, state.library(), NONE);
        return true;
    }

    public static void command(ServerPlayer player, DollWorkshopSubmitPayload command) {
        Viewer viewer = VIEWERS.get(player.getUUID());
        if (viewer == null || viewer.player != player || !viewer.session.equals(command.session()) || !viewer.workshop.equals(command.workshop())) return;
        RitualCoreBlockEntity core = valid(viewer);
        if (core == null) { invalidate(viewer); return; }
        long now = player.serverLevel().getGameTime();
        if (viewer.rateTick != now) { viewer.rateTick = now; viewer.requests = 0; }
        if (++viewer.requests > 8) return;
        if (command.operation().equals("close")) { VIEWERS.remove(player.getUUID()); return; }
        viewer.heartbeat = now;
        if (command.operation().equals("heartbeat")) return;
        if (viewer.receipts.containsKey(command.request())) { PacketDistributor.sendToPlayer(player, viewer.receipts.get(command.request())); return; }
        DollWorkshopState state = (DollWorkshopState) core.behaviorState(); DollTaskLibrary library = state.library();
        try {
            switch (command.operation()) {
                case "draft" -> draft(viewer, library, command.request());
                case "record" -> {
                    var job = state.runtime().jobs.get(command.task());
                    if (job == null || command.expected() != job.revision || command.definitionVersion() != job.version)
                        throw new IllegalArgumentException("conflict");
                    var detail = new JsonObject();
                    detail.addProperty("id", job.task.toString());
                    detail.addProperty("version", job.version);
                    detail.addProperty("rev", job.revision);
                    detail.addProperty("execution", job.id.toString());
                    detail.addProperty("graph", job.graph);
                    detail.addProperty("inputs", job.inputs);
                    detail.addProperty("step", job.step + 1);
                    detail.addProperty("total", job.total());
                    if (job.document.subroutines().size() > 0 || job.document.hasSubroutines()) {
                        detail.add("frames", job.framesJson());
                        detail.add("callLog", job.callLogJson());
                        detail.addProperty("callDepth", job.callDepth());
                    }
                    if (job.document.conditional()) detail.add("decisions", job.decisionsJson());
                    detail.addProperty("status", job.status.name());
                    detail.addProperty("spent", job.spent);
                    detail.addProperty("rounds", job.rounds);
                    detail.addProperty("node", job.currentNode());
                    detail.addProperty("reason", job.reason);
                    if (job.document.operations() && job.document.program().queryCount() > 0) {
                        sensorReason(job, detail);
                        detail.addProperty("readingCount", job.readings.size());
                        var readings = job.readings.detail(Math.min(12 * 1024, DollWorkshopStatePayload.MAX_JSON_BYTES
                                - DollTaskGraph.bytes(detail.toString()) - 17 * 1024));
                        detail.add("readings", readings);
                        if (readings.size() < job.readings.size()) detail.add("omittedSensors", job.readings.omittedSensors(readings.size()));
                    }
                    var values = new JsonArray();
                    int valueBytes = 0;
                    var seenValues = new HashSet<String>();
                    var activeVars = job.activeVariables().declarations();
                    for (var declaration : activeVars) {
                        if (!seenValues.add(declaration.id())) continue;
                        var value = job.vars.get(declaration.id());
                        if (value == null) continue;
                        var entry = new JsonObject();
                        entry.addProperty("id", declaration.id()); entry.addProperty("name", declaration.name());
                        entry.addProperty("type", declaration.type()); entry.add("value", value.json());
                        if (declaration.local()) entry.addProperty("scope", "local");
                        valueBytes += DollTaskGraph.bytes(entry.toString()) + 1;
                        if (valueBytes > 8 * 1024) break;
                        values.add(entry);
                    }
                    detail.add("values", values);
                    var observations = new JsonArray();
                    int observationBytes = 0;
                    for (var observation : job.observations) {
                        var entry = observation.json();
                        observationBytes += DollTaskGraph.bytes(entry.toString()) + 1;
                        if (observationBytes > 6 * 1024) break;
                        observations.add(entry);
                    }
                    detail.add("observations", observations);
                    send(viewer, "record", command.request(), "", detail, ItemStack.EMPTY);
                }
                case "task" -> {
                    var task = library.find(command.task());
                    if (task == null) { ack(viewer, command, "task_missing", new JsonObject()); return; }
                    if (command.definitionVersion() != 0 && command.definitionVersion() != task.version())
                        throw new IllegalArgumentException("conflict");
                    JsonObject detail = new JsonObject(); detail.addProperty("id", task.id().toString()); detail.addProperty("version", task.version());
                    detail.addProperty("graph", task.graph()); detail.addProperty("legacy", task.legacy());
                    detail.addProperty("reason", task.legacy() ? task.reason() : ""); detail.addProperty("originalBytes", DollTaskGraph.bytes(task.original()));
                    // Oversized legacy originals are available in bounded pages rather than in every summary.
                    int offset = (int) Math.clamp(command.expected(), 0, task.original().length());
                    int end = Math.min(task.original().length(), offset + 1024);
                    if (end < task.original().length() && end > offset && Character.isHighSurrogate(task.original().charAt(end - 1))) end--;
                    detail.addProperty("originalOffset", offset); detail.addProperty("originalNext", end);
                    detail.addProperty("original", task.original().substring(offset, end));
                    detail.addProperty("message", bounded(task.record().getString("Message"), 512));
                    if (DollTaskGraph.bytes(task.graph()) > DollTaskGraph.MAX_BYTES) { detail.addProperty("graph", ""); detail.addProperty("reason", "legacy_oversize"); }
                    send(viewer, "task", command.request(), "", detail, ItemStack.EMPTY);
                }
                case "doll" -> {
                    int slot = Integer.parseInt(command.data()); List<BlockPos> stands = logicalStands(core);
                    if (slot < 0 || slot >= stands.size() || !player.serverLevel().hasChunkAt(stands.get(slot))) throw new IllegalArgumentException("doll_missing");
                    ItemStack doll = player.serverLevel().getBlockEntity(stands.get(slot)) instanceof RitualPedestalBlockEntity p ? DollJobLedger.contents(p) : ItemStack.EMPTY;
                    if (!(doll.getItem() instanceof DollItem) || !DollItem.uuid(doll).equals(command.task())) throw new IllegalArgumentException("doll_missing");
                    JsonObject detail = new JsonObject(); detail.addProperty("slot", slot); detail.addProperty("id", command.task().toString());
                    send(viewer, "doll", command.request(), "", detail, doll);
                }
                case "save", "create", "update", "delete" -> {
                    if (command.request().equals(NONE)) throw new IllegalArgumentException("command_invalid");
                    var dimensions = (java.util.function.Predicate<ResourceLocation>) dim -> player.server.getLevel(
                            net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, dim)) != null;
                    DollTaskLibrary.Result result = switch (command.operation()) {
                        case "save" -> library.saveDraft(command.expected(), command.data(), dimensions);
                        case "create" -> library.create(command.request(), command.expected(), command.data(), dimensions);
                        default -> state.runtime().manage(command.request(), command.operation(), command.task(),
                                command.definitionVersion(), command.expected(), command.data(), dimensions);
                    };
                    JsonObject receipt = new JsonObject(); receipt.addProperty("revision", result.revision());
                    receipt.addProperty("stateRevision", library.revision());
                    if (result.taskId() != null) receipt.addProperty("task", result.taskId().toString());
                    ack(viewer, command, result.code(), receipt);
                    if (result.success()) { core.markDirty(); broadcast(core); }
                    else if (result.code().equals("conflict") && command.operation().equals("save")) draft(viewer, library, NONE);
                }
                case "start", "start_inputs", "pause", "stop", "continue", "retry", "pause_all" -> {
                    var world = player.serverLevel();
                    var w = state.runtime();
                    if (command.data().isEmpty() || command.request().equals(NONE)) throw new IllegalArgumentException("conflict");
                    boolean withInputs = command.operation().equals("start_inputs");
                    if (withInputs != (command.definitionVersion() > 0)) throw new IllegalArgumentException("command_invalid");
                    var result = w.command(player.getUUID(), command.request(), command.operation(), command.task(),
                            withInputs ? command.definitionVersion() : Integer.parseInt(command.data()), command.expected(),
                            withInputs ? command.data() : "", move -> move.target().validateMovement(world, move.nodeId()),
                            new DollJobLedger.World(world, w));
                    JsonObject receipt = new JsonObject();
                    receipt.addProperty("runRevision", result.revision());
                    if (result.execution() != null) receipt.addProperty("execution", result.execution().toString());
                    ack(viewer, command, result.code(), receipt);
                    broadcast(core);
                }
                default -> ack(viewer, command, "command_invalid", new JsonObject());
            }
        } catch (RuntimeException error) {
            ack(viewer, command, bounded(error.getMessage() == null ? "command_invalid" : error.getMessage(), 160), new JsonObject());
        }
    }

    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        for (Viewer viewer : List.copyOf(VIEWERS.values())) {
            var core = valid(viewer);
            if (core == null || viewer.player.serverLevel().getGameTime() - viewer.heartbeat > TTL_TICKS) invalidate(viewer);
            else if (viewer.player.serverLevel().getGameTime() % 20 == 0) send(viewer, "update", NONE, "", summary(core), ItemStack.EMPTY);
        }
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { VIEWERS.clear(); }

    private static void broadcast(RitualCoreBlockEntity core) {
        for (Viewer viewer : List.copyOf(VIEWERS.values())) if (viewer.workshop.equals(((DollWorkshopState) core.behaviorState()).library().id()) && valid(viewer) == core)
            send(viewer, "update", NONE, "", summary(core), ItemStack.EMPTY);
    }
    @Nullable private static RitualCoreBlockEntity valid(Viewer viewer) {
        if (!accessible(viewer.player, viewer.pos, viewer.dimension)) return null;
        if (viewer.player.serverLevel().getGameTime() - viewer.heartbeat > TTL_TICKS) return null;
        var core = (RitualCoreBlockEntity) viewer.player.serverLevel().getBlockEntity(viewer.pos);
        var state = (DollWorkshopState) core.behaviorState();
        return state.available() && state.runtime() == viewer.runtime && state.library().id().equals(viewer.workshop) ? core : null;
    }
    public static boolean accessible(ServerPlayer player, BlockPos pos, ResourceLocation dimension) {
        var level = player.serverLevel();
        return !player.hasDisconnected() && player.isAlive() && !player.isSpectator() && player.mayBuild()
                && level.dimension().location().equals(dimension) && level.hasChunkAt(pos) && level.mayInteract(player, pos)
                && ModelRitualAssembly.withinReach(player, pos)
                && level.getBlockEntity(pos) instanceof RitualCoreBlockEntity core && !core.migrationBlocked()
                && core.isPattern(Gensokyou.id("doll_orchestration_circle")) && core.behaviorState() instanceof DollWorkshopState;
    }
    private static void invalidate(Viewer viewer) {
        VIEWERS.remove(viewer.player.getUUID());
        if (!viewer.player.hasDisconnected()) send(viewer, "invalid", NONE, "access_expired", new JsonObject(), ItemStack.EMPTY);
    }
    private static void draft(Viewer viewer, DollTaskLibrary library, UUID request) {
        JsonObject detail = new JsonObject(); detail.addProperty("revision", library.draftRevision());
        int limit = DollTaskGraph.MAX_BYTES;
        try {
            var parsed = com.google.gson.JsonParser.parseString(library.draft());
            if (parsed.isJsonObject() && parsed.getAsJsonObject().has("version")
                    && parsed.getAsJsonObject().get("version").getAsInt() == DollTaskGraph.SUBROUTINE_VERSION)
                limit = DollTaskGraph.MAX_DOCUMENT_BYTES;
        } catch (RuntimeException ignored) { }
        boolean oversized = DollTaskGraph.bytes(library.draft()) > limit;
        detail.addProperty("graph", oversized ? "" : library.draft());
        detail.addProperty("legacy", !library.compatibility().isEmpty());
        detail.addProperty("reason", library.compatibility().getString("DraftReason"));
        send(viewer, "draft", request, oversized ? "legacy_oversize" : "", detail, ItemStack.EMPTY);
    }
    private static void ack(Viewer viewer, DollWorkshopSubmitPayload command, String code, JsonObject data) {
        var receipt = packet(viewer, "ack", command.request(), code, data, ItemStack.EMPTY);
        if (viewer.receipts.size() >= 64) viewer.receipts.remove(viewer.receipts.keySet().iterator().next());
        viewer.receipts.put(command.request(), receipt); PacketDistributor.sendToPlayer(viewer.player, receipt);
    }
    private static void send(Viewer viewer, String kind, UUID request, String code, JsonObject data, ItemStack doll) {
        DollWorkshopStatePayload payload;
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), viewer.player.registryAccess());
        try {
            payload = packet(viewer, kind, request, code, data, doll);
            DollWorkshopStatePayload.STREAM_CODEC.encode(buffer, payload);
        }
        catch (RuntimeException error) {
            payload = packet(viewer, kind, request, "detail_size", new JsonObject(), ItemStack.EMPTY);
        } finally { buffer.release(); }
        PacketDistributor.sendToPlayer(viewer.player, payload);
    }
    private static DollWorkshopStatePayload packet(Viewer viewer, String kind, UUID request, String code, JsonObject data, ItemStack doll) {
        return new DollWorkshopStatePayload(viewer.dimension, viewer.pos, viewer.workshop, viewer.session, ++viewer.sequence,
                kind, request, code, data.toString(), doll);
    }
    public static List<BlockPos> logicalStands(RitualCoreBlockEntity core) {
        var link = ModelRitualAssembly.link(core.getLevel(), core.getBlockPos());
        return link == null ? List.copyOf(core.pedestalPositions()) : link.layout().pedestalPositions(core.getBlockPos());
    }
    private static void sensorReason(DollExecution job, JsonObject info) {
        if (job.reason.isEmpty()) return;
        var reason = job.reason.split(":", 4);
        if (reason.length >= 3) for (var node : job.document.nodes()) {
            if (node.id().equals(reason[2]) && DollSensors.KINDS.contains(node.kind())) {
                info.addProperty("sensorKind", node.kind());
                break;
            }
        }
    }

    public static JsonObject summary(RitualCoreBlockEntity core) {
        DollWorkshopState state = (DollWorkshopState) core.behaviorState(); var library = state.library();
        JsonObject root = new JsonObject(); root.addProperty("revision", library.revision()); root.addProperty("draftRevision", library.draftRevision());
        var w = state.runtime();
        boolean ready = state.available();
        root.addProperty("tier", core.activeMatch().level()); root.addProperty("enabled", ready);
        root.addProperty("complexityLimit", DollWorkshopState.budget(core.activeMatch().level()));
        root.addProperty("stored", ready ? w.balance() : 0); root.addProperty("capacity", core.getCapacity()); root.addProperty("executionAvailable", ready);
        root.addProperty("runRevision", ready ? w.revision : 0);
        root.addProperty("reserved", ready ? w.reserved() : 0);
        JsonArray kinds = new JsonArray(); DollTaskGraph.EDITABLE_KINDS.forEach(kinds::add); root.add("editableKinds", kinds);
        root.addProperty("graphVersion", DollTaskGraph.SUBROUTINE_VERSION);
        root.addProperty("conditions", true);
        root.addProperty("subroutines", true);
        root.addProperty("sensors", true);
        root.addProperty("operations", true);
        root.addProperty("variablePort", DollVariables.PORT);
        JsonArray tasks = new JsonArray();
        for (var d : library.definitions().stream().limit(64).toList()) {
            JsonObject t = new JsonObject(); t.addProperty("id", d.id().toString()); t.addProperty("version", d.version());
            t.addProperty("name", bounded(d.name(), 32)); t.addProperty("mode", d.mode()); t.addProperty("legacy", d.legacy());
            var live = state.tasks().stream().filter(v -> d.legacy() && v.id() == d.legacyId()).findFirst().orElse(null);
            var record = d.record();
            t.addProperty("status", live == null ? d.legacy() ? record.getString("Status") : "UNSTARTED" : live.status().name());
            t.addProperty("spent", live == null ? record.getLong("CostSpent") : live.costSpent());
            t.addProperty("step", live == null ? record.getInt("Pc") : live.pc()); t.addProperty("total", live == null ? record.getInt("TotalSteps") : live.stepCount());
            t.addProperty("reason", d.legacy() ? bounded(d.reason(), 64) : "");
            if (!d.legacy()) {
                var job = ready ? w.jobs.get(d.id()) : null;
                t.addProperty("rev", job == null ? 0 : job.revision);
                t.addProperty("manageable", ready && w.managementBlock(d).isEmpty());
                if (job != null) {
                    t.addProperty("runVersion", job.version);
                    t.addProperty("execution", job.id.toString());
                }
                if (job == null || job.version != d.version()) {
                    if (job != null) {
                        t.addProperty("lastStatus", job.status.name());
                        t.addProperty("lastStep", job.step + 1);
                        t.addProperty("lastSpent", job.spent);
                    }
                    try {
                        var doc = DollTaskGraph.stored(d.graph(), true);
                        t.addProperty("total", doc.workCards());
                        if (doc.conditional()) t.addProperty("maxSteps", doc.workCards());
                        if (doc.price() != doc.workCards()) t.addProperty("price", doc.price());
                    }
                    catch (IllegalArgumentException invalid) { t.addProperty("reason", "graph_format"); }
                } else {
                    t.addProperty("status", job.status.name());
                    t.addProperty("reason", job.reason);
                    sensorReason(job, t);
                    t.addProperty("spent", job.spent);
                    t.addProperty("reserved", job.reserved);
                    t.addProperty("step", job.step + 1);
                    t.addProperty("total", job.total());
                    if (job.document.conditional()) {
                        t.addProperty("condition", job.condition());
                        t.addProperty("maxSteps", job.document.workCards());
                    }
                    if (job.document.hasSubroutines()) {
                        t.addProperty("callDepth", job.callDepth());
                        t.addProperty("callMode", job.callMode());
                        t.addProperty("callIteration", job.callIteration());
                        if (job.callLimit() > 0) t.addProperty("callLimit", job.callLimit());
                        if (job.callTotal() >= 0) t.addProperty("callTotal", job.callTotal());
                    }
                    if (job.document.price() != job.total()) t.addProperty("price", job.document.price());
                    t.addProperty("assignment", job.assignment());
                    var target = job.currentTarget();
                    if (target != null) t.addProperty("target", target.coordinates());
                    if (job.assignment()) {
                        var step = job.steps.get(job.step);
                        var declaration = step.ref() == null ? null : job.document.variables().declaration(step.ref());
                        if (declaration != null) t.addProperty("variable", declaration.name());
                    }
                    t.addProperty("rounds", job.rounds);
                    if (job.doll != null) {
                        t.addProperty("doll", job.doll.toString());
                        if (target != null) {
                            var doll = w.assigned(job);
                            t.addProperty("eta", job.paid ? doll.trip.remainingTicks()
                                    : DollJourney.INITIAL.ticks(doll.position().distanceTo(target.feet())));
                        }
                    }
                }
            }
            if (live != null && live.doll() != null && live.stand() != null && core.getLevel().hasChunkAt(live.stand())
                    && core.getLevel().getBlockEntity(live.stand()) instanceof RitualPedestalBlockEntity p && p.isDollWorking()
                    && !List.of(DollWorkshopState.TaskStatus.COMPLETED, DollWorkshopState.TaskStatus.FAILED, DollWorkshopState.TaskStatus.CANCELLED).contains(live.status()))
                t.addProperty("doll", live.doll().toString());
            tasks.add(t);
        }
        root.add("tasks", tasks); root.addProperty("taskCount", library.definitions().size());
        List<BlockPos> positions = logicalStands(core); JsonArray stands = new JsonArray();
        for (int slot = 0; slot < Math.min(64, positions.size()); slot++) {
            JsonObject stand = new JsonObject(); stand.addProperty("slot", slot);
            BlockPos pos = positions.get(slot); boolean loaded = core.getLevel().hasChunkAt(pos); stand.addProperty("loaded", loaded);
            var d = ready ? w.dolls.get(pos) : null;
            if (d != null) {
                stand.addProperty("id", d.id.toString()); stand.addProperty("seed", d.seed);
                stand.addProperty("busy", d.assignment != null);
                stand.addProperty("location", d.location.name());
                stand.addProperty("custody", d.custody.name());
                if (d.location == DollDeployment.Location.RETURNING) stand.addProperty("eta", d.trip.remainingTicks());
            }
            stands.add(stand);
        }
        root.add("stands", stands); return root;
    }
    private static String bounded(String value, int length) { return value.length() <= length ? value : value.substring(0, length); }
}
