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
public final class DollOrchestrationBehavior implements RitualBehavior {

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
    public void serverPassiveTick(ServerLevel level, BlockPos corePos, RitualMatch match,
                                  SpiritPowerAccess core) {
        ((DollWorkshopState) core.behaviorState()).bindContext(core);
        core.tickBatteryToCacheFill();
    }

    @Override
    public void serverTick(ServerLevel level, BlockPos corePos, RitualMatch match,
                           SpiritPowerAccess core) {
        ((DollWorkshopState) core.behaviorState()).tick(level, core);
    }

    @Override
    public List<InfoLine> uiInfo(ServerLevel level, BlockPos corePos, RitualMatch match,
                                 SpiritPowerAccess core) {
        List<InfoLine> lines = new ArrayList<>();
        if (core.behaviorState() instanceof DollWorkshopState state) {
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
