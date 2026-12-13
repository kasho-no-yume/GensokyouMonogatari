package com.bitsson.gensokyou.ritual.behavior;

import com.bitsson.gensokyou.network.InfoLine;
import com.bitsson.gensokyou.ritual.RitualBehavior;
import com.bitsson.gensokyou.ritual.RitualBehaviorState;
import com.bitsson.gensokyou.ritual.RitualMatch;
import com.bitsson.gensokyou.ritual.SpiritPowerAccess;
import com.bitsson.gensokyou.ritual.doll.DollWorkshopState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;

/** Dedicated behavior for the 3-5 tier doll orchestration workshop. */
public final class DollOrchestrationBehavior implements RitualBehavior, com.bitsson.gensokyou.ritual.SpiritBank {

    private static final int MAX_TASK_INFO_LINES = 6;
    private static final String TASK_TIP_KEY = "gui.gensokyou.ritual.doll.task.tip";

    @Override
    public net.minecraft.nbt.CompoundTag migrationConfiguration(SpiritPowerAccess core) {
        return ((DollWorkshopState) core.behaviorState()).migrationConfiguration(core);
    }

    @Override
    public void restoreMigrationConfiguration(SpiritPowerAccess core, net.minecraft.nbt.CompoundTag config) {
        ((DollWorkshopState) core.behaviorState()).restoreMigrationConfiguration(config);
    }

    @Override
    public boolean hasMigrationWork(SpiritPowerAccess core) {
        return ((DollWorkshopState) core.behaviorState()).hasMigrationWork();
    }

    @Override
    public void cancelForMigration(ServerLevel level, SpiritPowerAccess core) {
        ((DollWorkshopState) core.behaviorState()).cancelForMigration(level);
    }

    @Override
    public RitualBehaviorState newState() {
        // Old cores have no workshop keys; the state object's defaults represent an empty workshop.
        return new DollWorkshopState();
    }

    @Override
    public long capacity(int level, SpiritPowerAccess core) {
        return DollOrchestrationScaling.capacity(level);
    }

    private static DollWorkshopState state(ServerLevel level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity core)
                || !(core.behaviorState() instanceof DollWorkshopState state)) return null;
        state.bindContext(core);
        return state.available() ? state : null;
    }

    @Override public long stored(ServerLevel level, BlockPos pos, RitualMatch match) {
        var state = state(level, pos);
        return state == null ? 0 : state.runtime().balance();
    }
    @Override public long capacity(ServerLevel level, BlockPos pos, RitualMatch match) {
        return DollOrchestrationScaling.capacity(match.level());
    }
    @Override public long receive(ServerLevel level, BlockPos pos, RitualMatch match, long amount) {
        var state = state(level, pos);
        return state == null ? 0 : state.runtime().receive(amount);
    }
    @Override public long extract(ServerLevel level, BlockPos pos, RitualMatch match, long amount) {
        var state = state(level, pos);
        return state == null ? 0 : state.runtime().extract(amount);
    }

    @Override
    public long spiritInRatePerSecond(ServerLevel level, BlockPos corePos, RitualMatch match,
                                      SpiritPowerAccess core) {
        return DollOrchestrationScaling.inRatePerSecond(match.level());
    }

    @Override
    public boolean refillsCacheFromSocket() {
        return true;
    }

    @Override
    public void onFormed(ServerLevel level, BlockPos corePos, RitualMatch match) {
        if (level.getBlockEntity(corePos) instanceof com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity core
                && core.behaviorState() instanceof DollWorkshopState state) state.onFormed();
    }

    @Override
    public void serverPassiveTick(ServerLevel level, BlockPos corePos, RitualMatch match,
                                  SpiritPowerAccess core) {
        var state = (DollWorkshopState) core.behaviorState();
        state.bindContext(core);
        if (state.available()) core.tickBatteryToCacheFill();
    }

    @Override
    public List<InfoLine> uiInfo(ServerLevel level, BlockPos corePos, RitualMatch match,
                                 SpiritPowerAccess core) {
        List<InfoLine> lines = new ArrayList<>();
        if (core.behaviorState() instanceof DollWorkshopState state) {
            if (state.available()) lines.add(InfoLine.tipped("gui.gensokyou.ritual.doll.ready",
                    new String[]{String.valueOf(state.runtime().activeCount()), String.valueOf(state.library().definitions().size())},
                    0xFF2E8B57, "gui.gensokyou.ritual.doll.reserved", new String[]{String.valueOf(state.runtime().reserved())}));
            state.tasks().stream()
                    .limit(MAX_TASK_INFO_LINES)
                    .map(DollOrchestrationBehavior::taskLine)
                    .forEach(lines::add);
        }
        lines.addAll(RitualBehavior.defaultUiInfo(level, corePos, match, core));
        return lines;
    }

    private static InfoLine taskLine(DollWorkshopState.TaskView task) {
        String key = switch (task.status()) {
            case QUEUED -> "gui.gensokyou.ritual.doll.task.queued";
            case RUNNING, WAITING, WAITING_OWNER -> "gui.gensokyou.ritual.doll.task.running";
            case WAITING_POWER -> "gui.gensokyou.ritual.doll.task.power";
            case COMPLETED -> "gui.gensokyou.ritual.doll.task.completed";
            case FAILED, CANCELLED, PAUSED_RECOVERY -> "gui.gensokyou.ritual.doll.task.failed";
        };
        int color = switch (task.status()) {
            case QUEUED -> 0xFFE0A030;
            case RUNNING, WAITING, WAITING_OWNER -> 0xFF4FC3F7;
            case WAITING_POWER -> 0xFFE8912A;
            case COMPLETED -> 0xFF2E8B57;
            case FAILED, CANCELLED, PAUSED_RECOVERY -> 0xFFB22222;
        };
        return InfoLine.tipped(key,
                new String[]{String.valueOf(task.id()), String.valueOf(task.pc()),
                        String.valueOf(task.stepCount())},
                color, TASK_TIP_KEY,
                new String[]{String.valueOf(task.programRevision()), String.valueOf(task.pc()),
                        String.valueOf(task.stepCount()), task.message()});
    }
}
