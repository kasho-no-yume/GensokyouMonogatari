package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.ritual.RitualBehaviorState;
import com.bitsson.gensokyou.ritual.RitualMatch;
import com.bitsson.gensokyou.ritual.SpiritPowerAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Per-core draft, bounded doll-work queue and conservative recovery state. */
public final class DollWorkshopState extends RitualBehaviorState {

    private static final int VERSION = 3;
    private static final int MAX_PENDING_TASKS = 64;
    private static final int MAX_RETAINED_TERMINAL_TASKS = 32;
    private static final int MAX_COMPILED_STEPS = 4096;
    private static final int MAX_STANDS = 64;
    private static final int MAX_STAND_SCANS_PER_TICK = 16;
    private static final int MAX_TASK_VISITS_PER_TICK = 16;
    private static final int MAX_ACTIONS_PER_TICK = 8;
    private static final int MAX_TEXT_LENGTH = 512;
    private static final int MAX_SOURCE_LENGTH = 8192;
    private static final String TAG_ROOT = "DollWorkshopState";

    /** Compiled, straight-line instruction. {@code dx/dy/dz} are core-relative block offsets. */
    public record Step(String op, int ticks, String text, int dx, int dy, int dz,
                       int cost, Object instruction) {
    }

    public enum TaskStatus {
        QUEUED,
        RUNNING,
        WAITING,
        WAITING_POWER,
        WAITING_OWNER,
        PAUSED_RECOVERY,
        COMPLETED,
        FAILED,
        CANCELLED
    }

    /** Read-only, bounded task summary for a future terminal/UI bridge. */
    public record TaskView(long id, int programRevision, TaskStatus status, int pc, int stepCount,
                           @Nullable UUID dispatcher, @Nullable UUID doll,
                           @Nullable BlockPos stand, long costSpent, String message) {
    }

    private static final class Task {
        private final long id;
        private final int programRevision;
        private final String source;
        private final int budget;
        private final UUID dispatcher;
        private List<Step> steps;
        private int totalSteps;
        private boolean compileAvailable = true;
        private int pc;
        private TaskStatus status = TaskStatus.QUEUED;
        private @Nullable UUID doll;
        private long standPos;
        private long seed;
        private boolean leaseHeld;
        private boolean runtimeCleanupDone;
        private boolean stepCostPaid;
        private long costSpent;
        private long wakeAt;
        private String message = "排队中";

        private Task(long id, int programRevision, String source, int budget,
                     UUID dispatcher, List<Step> steps) {
            this.id = id;
            this.programRevision = programRevision;
            this.source = source;
            this.budget = budget;
            this.dispatcher = dispatcher;
            this.steps = List.copyOf(steps);
            this.totalSteps = this.steps.size();
        }

        private boolean terminal() {
            return status == TaskStatus.COMPLETED || status == TaskStatus.FAILED
                    || status == TaskStatus.CANCELLED;
        }
    }

    private String draft = "";
    private int revision;
    private long nextTaskId = 1L;
    private int pedestalCursor;
    private int taskCursor;
    private final List<Task> tasks = new ArrayList<>();
    private DollTaskLibrary library = new DollTaskLibrary();
    private @Nullable CompoundTag pendingLegacy;
    private transient DollWorkshop runtime;
    private long epoch;
    private CompoundTag history, unknown;
    private long recoveredBalance = -1;
    void revoked(CompoundTag history, long balance) {
        runtime = null;
        this.history = history;
        recoveredBalance = balance;
    }
    public CompoundTag migrationSnapshot() {
        if (!available()) throw new IllegalArgumentException("recovery");
        return runtime.save();
    }

    public DollTaskLibrary library() { return library; }
    public DollWorkshop runtime() { return runtime; }
    public boolean available() { return runtime != null && runtime.active(); }

    /** The core can stay loaded while a neighbouring stand chunk unloads and reforms. */
    public void onFormed() {
        if (available()) runtime.homeAvailable();
    }

    /** Called with the original host before exposing or capturing an imported v1 library. */
    public void bindContext(SpiritPowerAccess core) {
        if (!(core.getLevel() instanceof ServerLevel level) || unknown != null || runtime != null) return;
        if (pendingLegacy != null) {
            DollLegacyImport.apply(library, pendingLegacy, level.dimension().location(), core.getBlockPos());
            pendingLegacy = null;
            core.markDirty();
        }
        if (!(core instanceof com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity host)) return;
        var ledger = DollJobLedger.get(level);
        runtime = ledger.attach(level, host, library, epoch, history, recoveredBalance < 0 ? host.unboundSpirit() : recoveredBalance);
        if (runtime == null) return;
        library = runtime.library;
        epoch = runtime.epoch;
        history = null;
        recoveredBalance = -1;
        for (Task task : tasks) {
            if (!task.terminal()) {
                releaseLease(level, task, true);
                task.leaseHeld = false;
                task.runtimeCleanupDone = true;
                task.status = TaskStatus.CANCELLED;
                task.message = "legacy_interrupted";
            }
        }
        ledger.reconcile(level, runtime, com.bitsson.gensokyou.ritual.model.ModelRitualLayout.at(host.getBlockState()));
        core.markDirty();
    }

    public int revision() {
        return revision;
    }

    public String draft() {
        return draft;
    }

    public List<TaskView> tasks() {
        return tasks.stream().map(task -> new TaskView(task.id, task.programRevision, task.status,
                task.pc, task.totalSteps, task.dispatcher, task.doll,
                task.doll == null ? null : BlockPos.of(task.standPos), task.costSpent, task.message)).toList();
    }

    /**
     * Saves a validated draft, optionally compiling and enqueueing an immutable task snapshot.
     * The supplied revision is an optimistic-concurrency guard.
     */
    public String submit(ServerPlayer player, SpiritPowerAccess core, int expectedRevision,
                          String program, boolean dispatch) {
        if (runtime != null || epoch != 0 || unknown != null) return "legacy_read_only";
        ServerLevel level = serverLevel(core);
        if (level == null || !authorized(player, level, core.getBlockPos())) {
            return "派工者必须在线且拥有此核心的交互权限";
        }
        if (expectedRevision != revision) {
            return "修订冲突：当前修订为 " + revision;
        }
        if (revision == Integer.MAX_VALUE) {
            return "修订号已达上限";
        }
        if (program == null || program.length() > MAX_SOURCE_LENGTH) {
            return "程序文本过长";
        }
        try {
            DollSource.parse(program);
        } catch (RuntimeException exception) {
            return messageOf(exception, "程序格式无效");
        }

        draft = program;
        revision++;
        core.markDirty();
        if (!dispatch) {
            return "草稿已保存，修订 " + revision;
        }

        int budget = budgetFor(core.activeMatch());
        if (budget <= 0) {
            return "当前仪式阶级不支持派工";
        }
        pruneTerminalTasks();
        if (pendingTaskCount() >= MAX_PENDING_TASKS) {
            return "任务队列已满（最多 " + MAX_PENDING_TASKS + " 项）";
        }

        final List<Step> compiled;
        try {
            compiled = validateSteps(DollBridge.compile(program, budget));
        } catch (RuntimeException exception) {
            return "草稿已保存；编译失败：" + messageOf(exception, "无效程序");
        }

        Task task = new Task(nextTaskId++, revision, program, budget, player.getUUID(), compiled);
        if (task.steps.isEmpty()) {
            task.status = TaskStatus.COMPLETED;
            task.message = "空程序已完成";
        }
        tasks.add(task);
        pruneTerminalTasks();
        core.markDirty();
        return task.status == TaskStatus.COMPLETED
                ? "空程序已完成，任务 #" + task.id
                : "已派工：任务 #" + task.id + "（修订 " + revision + "）";
    }

    /**
     * Explicitly resolves a task frozen after load. Retrying may repeat an external action;
     * skipping advances past the uncertain instruction. Neither choice is made automatically.
     */
    public String resolveRecovery(ServerPlayer player, SpiritPowerAccess core,
                                  long taskId, boolean retryCurrentStep) {
        if (runtime != null || epoch != 0 || unknown != null) return "legacy_read_only";
        ServerLevel level = serverLevel(core);
        if (level == null || !authorized(player, level, core.getBlockPos())) {
            return "派工者必须在线且拥有此核心的交互权限";
        }
        Task task = findTask(taskId);
        if (task == null || task.status != TaskStatus.PAUSED_RECOVERY) {
            return "找不到待确认的恢复任务";
        }
        if (!player.getUUID().equals(task.dispatcher) && !player.hasPermissions(2)) {
            return "只有该任务属主或管理员可以确认恢复";
        }
        if (!task.compileAvailable) {
            return "此任务无法按当前编译器恢复；保留暂停状态以供人工处置";
        }
        if (task.doll == null || !matchesOriginalDoll(level, task)) {
            task.message = "原人形不在原台位；任务保持暂停，不会改派其他人形";
            core.markDirty();
            return task.message;
        }
        releaseLease(level, task, true);
        task.runtimeCleanupDone = true;
        task.leaseHeld = false;
        if (!retryCurrentStep && task.pc < task.totalSteps) {
            task.pc++;
            task.stepCostPaid = false;
            task.wakeAt = 0L;
        }
        if (task.pc >= task.totalSteps) {
            task.status = TaskStatus.COMPLETED;
            task.message = "人工确认后完成";
        } else {
            task.status = TaskStatus.QUEUED;
            task.message = retryCurrentStep ? "人工确认：重试当前步骤" : "人工确认：跳过当前步骤";
        }
        core.markDirty();
        return task.message;
    }

    /** Server-thread tick. World interaction, queue scans and task advancement are bounded. */
    public void tick(ServerLevel level, SpiritPowerAccess core) {
        if (runtime != null || epoch != 0 || unknown != null || level == null || serverLevel(core) != level) {
            return;
        }

        if (core.activeMatch() == null) {
            boolean changed = false;
            for (Task task : tasks) {
                if (!task.terminal() && task.status != TaskStatus.PAUSED_RECOVERY) {
                    fail(level, task, "仪式结构已失效");
                    changed = true;
                }
            }
            if (changed) {
                core.markDirty();
            }
            return;
        }

        boolean changed = cleanupRecoveredLeases(level);
        List<BlockPos> stands = boundedStands(core.pedestalPositions());
        changed |= assignQueued(level, core, stands);

        if (!tasks.isEmpty()) {
            int size = tasks.size();
            int index = Math.floorMod(taskCursor, size);
            int examined = 0;
            int visited = 0;
            int actionCalls = 0;
            while (examined < size && visited < MAX_TASK_VISITS_PER_TICK) {
                Task task = tasks.get(index);
                index = (index + 1) % size;
                examined++;
                if (task.terminal() || task.status == TaskStatus.QUEUED
                        || task.status == TaskStatus.PAUSED_RECOVERY || task.doll == null) {
                    continue;
                }
                visited++;
                int beforePc = task.pc;
                TaskStatus beforeStatus = task.status;
                long beforeWake = task.wakeAt;
                int beforeMessageHash = task.message.hashCode();
                int usedActions = tickTask(level, core, task, actionCalls);
                actionCalls += usedActions;
                changed |= beforePc != task.pc || beforeStatus != task.status
                        || beforeWake != task.wakeAt || beforeMessageHash != task.message.hashCode();
            }
            taskCursor = index;
        }

        if (changed) {
            for (Task task : tasks) library.updateLegacyRecord(task.id, saveTask(task));
            core.markDirty();
        }
    }

    @Override
    public void clear() {
        draft = "";
        revision = 0;
        nextTaskId = 1L;
        pedestalCursor = 0;
        taskCursor = 0;
        tasks.clear();
        library = new DollTaskLibrary();
        pendingLegacy = null;
        epoch = 0;
        runtime = null;
        history = unknown = null;
        recoveredBalance = -1;
    }

    public boolean hasMigrationWork() {
        return runtime != null && runtime.hasWork() || tasks.stream().anyMatch(task -> !task.terminal());
    }

    public CompoundTag migrationConfiguration() {
        return migrationConfiguration(null);
    }

    public CompoundTag migrationConfiguration(@Nullable SpiritPowerAccess sourceCore) {
        if (unknown != null || runtime != null && !runtime.active()) throw new IllegalArgumentException("recovery");
        CompoundTag tag = new CompoundTag();
        if (runtime != null) tag.put("History", runtime.history());
        else if (history != null) tag.put("History", history.copy());
        tag.putString("Draft", draft);
        tag.putInt("Revision", revision);
        // Capture is pure. Interrupted execution records belong to the exported snapshot.
        DollTaskLibrary exported = new DollTaskLibrary();
        exported.load(library.save());
        if (sourceCore != null && sourceCore.getLevel() instanceof ServerLevel sourceLevel) {
            if (pendingLegacy != null) DollLegacyImport.apply(exported, pendingLegacy, sourceLevel.dimension().location(), sourceCore.getBlockPos());
            else if (tasks.stream().anyMatch(task -> exported.definitions().stream().noneMatch(d -> d.legacy() && d.legacyId() == task.id))) {
                CompoundTag legacy = new CompoundTag(); legacy.putString("Draft", draft); legacy.putInt("Revision", revision);
                ListTag oldTasks = new ListTag(); tasks.forEach(task -> oldTasks.add(saveTask(task))); legacy.put("Tasks", oldTasks);
                DollLegacyImport.apply(exported, legacy, sourceLevel.dimension().location(), sourceCore.getBlockPos());
            }
        }
        for (Task task : tasks) {
            CompoundTag record = saveTask(task);
            if (!task.terminal()) {
                record.putString("Status", TaskStatus.CANCELLED.name());
                record.putString("Message", "migration_interrupted");
            }
            for (String transientKey : List.of("Stand", "LeaseHeld", "WakeAt", "StepCostPaid")) record.remove(transientKey);
            exported.updateLegacyRecord(task.id, record);
        }
        tag.put("Library", exported.save());
        if (pendingLegacy != null && sourceCore == null) tag.put("PendingLegacy", pendingLegacy.copy());
        return tag;
    }

    public void restoreMigrationConfiguration(CompoundTag tag) {
        clear();
        if (tag.contains("History")) history = tag.getCompound("History").copy();
        draft = boundedString(tag.getString("Draft"), MAX_SOURCE_LENGTH);
        revision = Math.max(0, tag.getInt("Revision"));
        if (tag.contains("Library", CompoundTag.TAG_COMPOUND)) library.load(tag.getCompound("Library"));
        else {
            net.minecraft.resources.ResourceLocation dim = net.minecraft.resources.ResourceLocation.tryParse(tag.getString("SourceDim"));
            DollLegacyImport.apply(library, tag, dim, tag.contains("Source") ? BlockPos.of(tag.getLong("Source")) : null);
        }
        if (tag.contains("PendingLegacy", CompoundTag.TAG_COMPOUND))
            DollLegacyImport.apply(library, tag.getCompound("PendingLegacy"),
                    net.minecraft.resources.ResourceLocation.tryParse(tag.getString("SourceDim")),
                    tag.contains("Source") ? BlockPos.of(tag.getLong("Source")) : null);
    }

    public void cancelForMigration(ServerLevel level) {
        for (Task task : tasks) {
            releaseLease(level, task, true);
            if (!task.terminal()) { task.status = TaskStatus.CANCELLED; task.message = "migration_interrupted"; }
            library.updateLegacyRecord(task.id, saveTask(task));
        }
    }

    @Override
    public boolean isEmpty() {
        return false; // Persist the stable instance identity even for an otherwise empty library.
    }

    public static boolean hasSavedState(CompoundTag parent) {
        return parent.contains(TAG_ROOT, CompoundTag.TAG_COMPOUND);
    }

    @Override
    public void save(CompoundTag parent) {
        if (unknown != null) { parent.put(TAG_ROOT, unknown.copy()); return; }
        if (isEmpty()) {
            return;
        }
        CompoundTag tag = new CompoundTag();
        tag.putInt("Version", VERSION);
        if (epoch > 0) tag.putLong("LedgerEpoch", epoch);
        if (recoveredBalance >= 0) tag.putLong("RecoveredBalance", recoveredBalance);
        if (history != null) tag.put("History", history.copy());
        tag.putInt("Revision", revision);
        tag.putString("Draft", draft);
        tag.putLong("NextTaskId", nextTaskId);
        tag.putInt("PedestalCursor", pedestalCursor);
        tag.putInt("TaskCursor", taskCursor);
        ListTag list = new ListTag();
        for (Task task : tasks) {
            list.add(saveTask(task));
        }
        tag.put("Tasks", list);
        tag.put("Library", library.save());
        if (pendingLegacy != null) tag.put("PendingLegacy", pendingLegacy.copy());
        parent.put(TAG_ROOT, tag);
    }

    @Override
    public void load(CompoundTag parent) {
        clear();
        if (!hasSavedState(parent)) {
            return;
        }
        CompoundTag tag = parent.getCompound(TAG_ROOT);
        int version = tag.getInt("Version");
        if (version > VERSION || version < 1 || tag.contains("Library") && tag.getCompound("Library").getInt("Version") != 3) {
            unknown = tag.copy();
            return;
        }
        epoch = tag.getLong("LedgerEpoch");
        if (tag.contains("RecoveredBalance")) recoveredBalance = tag.getLong("RecoveredBalance");
        if (tag.contains("History")) history = tag.getCompound("History").copy();
        if (tag.contains("Library", CompoundTag.TAG_COMPOUND)) library.load(tag.getCompound("Library"));
        else { pendingLegacy = tag.copy(); library.preserveLegacy(tag); }
        if (tag.contains("PendingLegacy", CompoundTag.TAG_COMPOUND)) pendingLegacy = tag.getCompound("PendingLegacy").copy();
        revision = Math.max(0, tag.getInt("Revision"));
        draft = boundedString(tag.getString("Draft"), MAX_SOURCE_LENGTH);
        nextTaskId = Math.max(1L, tag.getLong("NextTaskId"));
        pedestalCursor = Math.max(0, tag.getInt("PedestalCursor"));
        taskCursor = Math.max(0, tag.getInt("TaskCursor"));

        for (var value : tag.getList("Tasks", CompoundTag.TAG_COMPOUND)) {
            if (tasks.size() >= MAX_PENDING_TASKS + MAX_RETAINED_TERMINAL_TASKS) {
                break;
            }
            Task task = loadTask((CompoundTag) value);
            if (task != null) {
                tasks.add(task);
                nextTaskId = Math.max(nextTaskId, task.id + 1L);
            }
        }
        taskCursor = tasks.isEmpty() ? 0 : taskCursor % tasks.size();
    }

    private int tickTask(ServerLevel level, SpiritPowerAccess core, Task task, int actionCalls) {
        BlockPos corePos = core.getBlockPos();
        BlockPos stand = BlockPos.of(task.standPos);
        if (!level.hasChunkAt(stand) || !core.pedestalPositions().contains(stand)
                || !(level.getBlockEntity(stand) instanceof RitualPedestalBlockEntity pedestal)
                || !task.doll.equals(DollBridge.identity(pedestal))) {
            fail(level, task, "人形或工位已失效");
            return 0;
        }

        if (task.pc >= task.totalSteps) {
            complete(level, task);
            return 0;
        }
        Step step = task.steps.get(task.pc);
        BlockPos target;
        try {
            target = flightTarget(corePos, stand, step);
        } catch (RuntimeException exception) {
            fail(level, task, "目标坐标无效：" + messageOf(exception, "越界"));
            return 0;
        }
        boolean arrived;
        try {
            arrived = DollFlights.approach(level, corePos, stand, task.doll, task.seed, target);
        } catch (RuntimeException exception) {
            fail(level, task, "飞行故障：" + messageOf(exception, "未知错误"));
            return 0;
        }
        if (!arrived) {
            return 0;
        }

        ServerPlayer player = level.getServer().getPlayerList().getPlayer(task.dispatcher);
        if (player == null || !authorized(player, level, corePos)) {
            task.status = TaskStatus.WAITING_OWNER;
            task.message = "等待派工者在线并拥有核心权限";
            return 0;
        }
        if (task.status == TaskStatus.WAITING_OWNER) {
            task.status = task.wakeAt > level.getGameTime()
                    ? TaskStatus.WAITING : TaskStatus.RUNNING;
            task.message = task.status == TaskStatus.WAITING ? "等待中" : "执行中";
        }
        if (task.status == TaskStatus.WAITING) {
            if (level.getGameTime() < task.wakeAt) {
                return 0;
            }
            advance(task);
            task.status = TaskStatus.RUNNING;
            task.message = "执行中";
            return 0;
        }

        String op = normalizedOp(step.op());
        if (!op.equals("wait") && !op.equals("notify") && actionCalls >= MAX_ACTIONS_PER_TICK) {
            return 0;
        }
        if (!payStepCost(core, task, step)) {
            task.status = TaskStatus.WAITING_POWER;
            task.message = "缺少灵力：需要 " + step.cost();
            return 0;
        }

        if (op.equals("wait")) {
            if (task.wakeAt > level.getGameTime() && task.stepCostPaid) {
                task.status = TaskStatus.WAITING;
                task.message = "等待中";
                return 0;
            }
            int duration = Math.max(0, step.ticks());
            if (duration == 0) {
                advance(task);
                task.status = TaskStatus.RUNNING;
                task.message = "执行中";
            } else {
                task.wakeAt = saturatingAdd(level.getGameTime(), duration);
                task.status = TaskStatus.WAITING;
                task.message = "等待中";
            }
            return 0;
        }
        if (op.equals("notify")) {
            task.message = boundedString(step.text(), MAX_TEXT_LENGTH);
            player.sendSystemMessage(Component.literal(task.message));
            advance(task);
            task.status = TaskStatus.RUNNING;
            return 0;
        }

        final String result;
        try {
            result = DollBridge.execute(level, corePos, pedestal, step, player);
        } catch (RuntimeException exception) {
            fail(level, task, "动作故障：" + messageOf(exception, "未知错误"));
            return 1;
        }
        if (result == null || !result.isEmpty()) {
            fail(level, task, result == null ? "动作接口未返回结果" : result);
            return 1;
        }
        advance(task);
        task.status = TaskStatus.RUNNING;
        task.message = "执行中";
        if (task.pc >= task.totalSteps) {
            complete(level, task);
        }
        return 1;
    }

    private boolean assignQueued(ServerLevel level, SpiritPowerAccess core, List<BlockPos> stands) {
        if (stands.isEmpty() || tasks.stream().noneMatch(task -> task.status == TaskStatus.QUEUED)) {
            return false;
        }
        boolean changed = false;
        for (Task task : tasks) {
            if (task.status == TaskStatus.QUEUED && task.doll != null
                    && !matchesOriginalDoll(level, task)) {
                task.status = TaskStatus.PAUSED_RECOVERY;
                task.message = "原人形不在原台位；任务保持暂停，不会改派其他人形";
                changed = true;
            }
        }
        if (tasks.stream().noneMatch(task -> task.status == TaskStatus.QUEUED)) {
            return changed;
        }
        Set<UUID> occupied = new HashSet<>();
        for (Task task : tasks) {
            if (!task.terminal() && task.status != TaskStatus.PAUSED_RECOVERY
                    && task.status != TaskStatus.QUEUED && task.doll != null) {
                occupied.add(task.doll);
            }
        }
        List<Task> waiting = tasks.stream().filter(task -> task.status == TaskStatus.QUEUED)
                .sorted(Comparator.comparingLong(task -> task.id)).toList();
        int scanned = Math.min(MAX_STAND_SCANS_PER_TICK, stands.size());
        int start = Math.floorMod(pedestalCursor, stands.size());
        for (int i = 0; i < scanned && !waiting.isEmpty(); i++) {
            BlockPos stand = stands.get((start + i) % stands.size());
            if (!level.hasChunkAt(stand)
                    || !(level.getBlockEntity(stand) instanceof RitualPedestalBlockEntity pedestal)) {
                continue;
            }
            UUID doll = DollBridge.identity(pedestal);
            if (doll == null || occupied.contains(doll)) {
                continue;
            }
            Task task = firstAuthorized(waiting, level, core.getBlockPos(), stand, doll);
            if (task == null) {
                break;
            }
            task.doll = doll;
            task.standPos = stand.asLong();
            task.seed = DollBridge.seed(pedestal);
            task.leaseHeld = true;
            task.runtimeCleanupDone = false;
            task.status = TaskStatus.RUNNING;
            task.message = "执行中";
            occupied.add(doll);
            changed = true;
        }
        pedestalCursor = (start + scanned) % stands.size();
        return changed;
    }

    @Nullable
    private static Task firstAuthorized(List<Task> queued, ServerLevel level, BlockPos corePos,
                                        BlockPos stand, UUID doll) {
        for (Task task : queued) {
            ServerPlayer owner = level.getServer().getPlayerList().getPlayer(task.dispatcher);
            boolean boundToOriginal = task.doll != null;
            if (boundToOriginal && (!task.doll.equals(doll) || task.standPos != stand.asLong())) {
                continue;
            }
            if (owner != null && authorized(owner, level, corePos)) {
                return task;
            }
        }
        return null;
    }

    private static boolean matchesOriginalDoll(ServerLevel level, Task task) {
        if (task.doll == null) {
            return false;
        }
        BlockPos stand = BlockPos.of(task.standPos);
        if (!level.hasChunkAt(stand)
                || !(level.getBlockEntity(stand) instanceof RitualPedestalBlockEntity pedestal)) {
            return false;
        }
        return task.doll.equals(DollBridge.identity(pedestal));
    }

    private boolean cleanupRecoveredLeases(ServerLevel level) {
        boolean changed = false;
        for (Task task : tasks) {
            if (task.status == TaskStatus.PAUSED_RECOVERY && !task.runtimeCleanupDone) {
                releaseLease(level, task, true);
                task.leaseHeld = false;
                task.runtimeCleanupDone = true;
                changed = true;
            }
        }
        return changed;
    }

    private static boolean payStepCost(SpiritPowerAccess core, Task task, Step step) {
        if (task.stepCostPaid) {
            return true;
        }
        long cost = Math.max(0, step.cost());
        if (cost == 0L) {
            task.stepCostPaid = true;
            return true;
        }
        if (core.getStored() < cost) {
            return false;
        }
        long paid = core.extract(cost);
        if (paid != cost) {
            if (paid > 0L) {
                core.receive(paid);
            }
            return false;
        }
        task.costSpent = saturatingAdd(task.costSpent, paid);
        task.stepCostPaid = true;
        return true;
    }

    private static void advance(Task task) {
        task.pc++;
        task.wakeAt = 0L;
        task.stepCostPaid = false;
    }

    private static void complete(ServerLevel level, Task task) {
        releaseLease(level, task, false);
        task.status = TaskStatus.COMPLETED;
        task.message = "已完成";
    }

    private static void fail(ServerLevel level, Task task, String reason) {
        releaseLease(level, task, false);
        task.status = TaskStatus.FAILED;
        task.message = boundedString(reason, MAX_TEXT_LENGTH);
    }

    private static void releaseLease(ServerLevel level, Task task, boolean force) {
        if (task.doll == null || (!force && !task.leaseHeld)) {
            return;
        }
        try {
            DollFlights.release(level, BlockPos.of(task.standPos));
        } catch (RuntimeException exception) {
            task.message = boundedString(task.message + "；台位释放异常："
                    + messageOf(exception, "未知错误"), MAX_TEXT_LENGTH);
        }
        task.leaseHeld = false;
        task.runtimeCleanupDone = true;
    }

    private static BlockPos flightTarget(BlockPos corePos, BlockPos stand, Step step) {
        if (!requiresTargetFlight(step.op())) {
            return stand;
        }
        long x = (long) corePos.getX() + step.dx();
        long y = (long) corePos.getY() + step.dy();
        long z = (long) corePos.getZ() + step.dz();
        if (x < Integer.MIN_VALUE || x > Integer.MAX_VALUE
                || y < Integer.MIN_VALUE || y > Integer.MAX_VALUE
                || z < Integer.MIN_VALUE || z > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("坐标超出整数范围");
        }
        return new BlockPos((int) x, (int) y, (int) z);
    }

    private static boolean requiresTargetFlight(String op) {
        return switch (normalizedOp(op)) {
            case "take", "put", "craft", "menu_take", "menu_put" -> true;
            default -> false;
        };
    }

    private static String normalizedOp(String op) {
        return op == null ? "" : op.trim().toLowerCase(Locale.ROOT);
    }

    private static int budgetFor(@Nullable RitualMatch match) {
        if (match == null) {
            return 0;
        }
        return budget(match.level());
    }

    static int budget(int tier) {
        return switch (tier) {
            case 3 -> 256;
            case 4 -> 1024;
            case 5 -> 4096;
            default -> 0;
        };
    }

    private static List<Step> validateSteps(@Nullable List<Step> steps) {
        if (steps == null || steps.size() > MAX_COMPILED_STEPS) {
            throw new IllegalArgumentException("编译步骤数量超出上限");
        }
        List<Step> result = new ArrayList<>(steps.size());
        for (Step step : steps) {
            if (step == null || step.op() == null || step.op().isBlank()
                    || step.op().length() > 64 || step.ticks() < 0 || step.cost() < 0) {
                throw new IllegalArgumentException("编译结果包含无效步骤");
            }
            result.add(step);
        }
        return List.copyOf(result);
    }

    private static List<BlockPos> boundedStands(List<BlockPos> positions) {
        if (positions == null || positions.isEmpty()) {
            return List.of();
        }
        List<BlockPos> result = positions.stream().filter(pos -> pos != null)
                .map(BlockPos::immutable).distinct().limit(MAX_STANDS).toList();
        return result;
    }

    private static boolean authorized(ServerPlayer player, ServerLevel level, BlockPos corePos) {
        return player.isAlive() && !player.isSpectator() && player.serverLevel() == level
                && player.getServer() == level.getServer() && player.mayBuild()
                && level.mayInteract(player, corePos);
    }

    @Nullable
    private static ServerLevel serverLevel(SpiritPowerAccess core) {
        return core.getLevel() instanceof ServerLevel level ? level : null;
    }

    private int pendingTaskCount() {
        return (int) tasks.stream().filter(task -> !task.terminal()).count();
    }

    private void pruneTerminalTasks() {
        int terminalCount = (int) tasks.stream().filter(Task::terminal).count();
        for (int i = 0; terminalCount > MAX_RETAINED_TERMINAL_TASKS && i < tasks.size();) {
            if (tasks.get(i).terminal()) {
                tasks.remove(i);
                terminalCount--;
            } else {
                i++;
            }
        }
        taskCursor = tasks.isEmpty() ? 0 : taskCursor % tasks.size();
    }

    @Nullable
    private Task findTask(long id) {
        for (Task task : tasks) {
            if (task.id == id) {
                return task;
            }
        }
        return null;
    }

    private static CompoundTag saveTask(Task task) {
        CompoundTag tag = new CompoundTag();
        tag.putLong("Id", task.id);
        tag.putInt("ProgramRevision", task.programRevision);
        tag.putString("Source", task.source);
        tag.putInt("Budget", task.budget);
        tag.putInt("TotalSteps", task.totalSteps);
        tag.putString("Dispatcher", task.dispatcher.toString());
        tag.putInt("Pc", task.pc);
        tag.putString("Status", task.status.name());
        if (task.doll != null) {
            tag.putString("Doll", task.doll.toString());
            tag.putLong("Stand", task.standPos);
            tag.putLong("Seed", task.seed);
        }
        tag.putBoolean("LeaseHeld", task.leaseHeld);
        tag.putBoolean("StepCostPaid", task.stepCostPaid);
        tag.putLong("CostSpent", task.costSpent);
        tag.putLong("WakeAt", task.wakeAt);
        tag.putString("Message", boundedString(task.message, MAX_TEXT_LENGTH));
        return tag;
    }

    @Nullable
    private static Task loadTask(CompoundTag tag) {
        long id = tag.getLong("Id");
        int sourceRevision = Math.max(0, tag.getInt("ProgramRevision"));
        String source = boundedString(tag.getString("Source"), MAX_SOURCE_LENGTH);
        int budget = tag.getInt("Budget");
        UUID dispatcher = parseUuid(tag.getString("Dispatcher"));
        if (id <= 0L || source.isEmpty() || dispatcher == null
                || (budget != 256 && budget != 1024 && budget != 4096)) {
            return null;
        }
        try {
            DollSource.parse(source);
        } catch (RuntimeException exception) {
            return null;
        }
        List<Step> compiled;
        boolean compileAvailable = true;
        try {
            compiled = validateSteps(DollBridge.compile(source, budget));
        } catch (RuntimeException exception) {
            compiled = List.of();
            compileAvailable = false;
        }
        Task task = new Task(id, sourceRevision, source, budget, dispatcher, compiled);
        task.totalSteps = Math.max(0, Math.min(MAX_COMPILED_STEPS, tag.getInt("TotalSteps")));
        if (task.totalSteps == 0 && compiled.isEmpty()) {
            compileAvailable = false;
        }
        if (compileAvailable && compiled.size() != task.totalSteps) {
            compileAvailable = false;
        }
        task.compileAvailable = compileAvailable;
        task.pc = Math.max(0, Math.min(task.totalSteps, tag.getInt("Pc")));
        task.doll = parseUuid(tag.getString("Doll"));
        task.standPos = task.doll == null ? 0L : tag.getLong("Stand");
        task.seed = task.doll == null ? 0L : tag.getLong("Seed");
        task.leaseHeld = task.doll != null && tag.getBoolean("LeaseHeld");
        task.stepCostPaid = tag.getBoolean("StepCostPaid");
        task.costSpent = Math.max(0L, tag.getLong("CostSpent"));
        task.wakeAt = Math.max(0L, tag.getLong("WakeAt"));
        task.message = boundedString(tag.getString("Message"), MAX_TEXT_LENGTH);
        task.runtimeCleanupDone = false;

        TaskStatus savedStatus = parseStatus(tag.getString("Status"));
        if (savedStatus == TaskStatus.COMPLETED || savedStatus == TaskStatus.FAILED
                || savedStatus == TaskStatus.CANCELLED) {
            task.status = savedStatus;
            task.leaseHeld = false;
        } else if (savedStatus == TaskStatus.QUEUED && task.doll == null) {
            task.status = TaskStatus.QUEUED;
            task.stepCostPaid = false;
            task.wakeAt = 0L;
        } else {
            task.status = TaskStatus.PAUSED_RECOVERY;
            task.message = !compileAvailable
                    ? "恢复时无法确认原指令列表；需人工处置"
                    : "读档后暂停：请确认当前步骤后恢复";
        }
        return task;
    }

    private static TaskStatus parseStatus(String value) {
        try {
            return TaskStatus.valueOf(value);
        } catch (IllegalArgumentException exception) {
            return TaskStatus.PAUSED_RECOVERY;
        }
    }

    @Nullable
    private static UUID parseUuid(String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static String boundedString(@Nullable String value, int maxLength) {
        if (value == null) {
            return "";
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private static String messageOf(RuntimeException exception, String fallback) {
        String message = exception.getMessage();
        return boundedString(message == null || message.isBlank() ? fallback : message,
                MAX_TEXT_LENGTH);
    }

    private static long saturatingAdd(long left, long right) {
        if (right > 0L && left > Long.MAX_VALUE - right) {
            return Long.MAX_VALUE;
        }
        return left + right;
    }
}
