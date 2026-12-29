package com.bitsson.gensokyou.ritual.behavior;

import com.bitsson.gensokyou.network.InfoLine;
import com.bitsson.gensokyou.ritual.*;
import com.bitsson.gensokyou.ritual.ferry.FerryData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;

import java.util.List;

import static com.bitsson.gensokyou.config.GensokyouServerConfig.*;

public final class SukimaFerryBehavior implements RitualBehavior {
    public static final int MAX_NAME = 24;

    private static final class State extends RitualBehaviorState {
        String name = "";
        long transition;

        @Override public void clear() { name = ""; transition = 0; }
        @Override public boolean isEmpty() { return name.isEmpty(); }
        @Override public void save(CompoundTag tag) { if (!isEmpty()) tag.putString("FerryName", name); }
        @Override public void load(CompoundTag tag) { name = tag.getString("FerryName"); }
    }

    private static State state(SpiritPowerAccess core) { return (State) core.behaviorState(); }
    @Override public RitualBehaviorState newState() { return new State(); }

    @Override public CompoundTag migrationConfiguration(SpiritPowerAccess core) {
        CompoundTag tag = new CompoundTag();
        state(core).save(tag);
        return tag;
    }

    @Override public void restoreMigrationConfiguration(SpiritPowerAccess core, CompoundTag config) {
        state(core).load(config);
    }

    @Override public long capacity(int level, SpiritPowerAccess core) {
        return (level == 4 ? FERRY_CAPACITY_4 : FERRY_CAPACITY_3).get();
    }

    @Override public boolean socketSharesInputLimit() { return true; }

    @Override public long spiritInRatePerSecond(ServerLevel level, BlockPos pos, RitualMatch match, SpiritPowerAccess core) {
        return (match.level() == 4 ? FERRY_INPUT_4 : FERRY_INPUT_3).get();
    }

    @Override public void serverPassiveTick(ServerLevel level, BlockPos pos, RitualMatch match, SpiritPowerAccess core) {
        core.tickBatteryToCacheFill();
    }

    private static void publish(ServerLevel level, SpiritPowerAccess core) {
        FerryData.get(level).publish(new FerryData.Station(GlobalPos.of(level.dimension(), core.getBlockPos()),
                core.activeMatch().level(), state(core).name));
    }

    public static void rename(ServerLevel level, SpiritPowerAccess core, String name) {
        if (name.length() > MAX_NAME || name.chars().anyMatch(c -> c == '§' || Character.isISOControl(c))) return;
        state(core).name = name.strip();
        core.markDirty();
        if (core.isEnabled()) publish(level, core);
    }

    @Override public InteractionResult onStart(ServerLevel level, BlockPos pos, RitualMatch match,
                                                SpiritPowerAccess core, ServerPlayer player) {
        state(core).transition = level.getGameTime();
        publish(level, core);
        return InteractionResult.SUCCESS;
    }

    @Override public void onFormed(ServerLevel level, BlockPos pos, RitualMatch match) {
        if (level.getBlockEntity(pos) instanceof SpiritPowerAccess core && core.isEnabled()) publish(level, core);
        else onStructureLost(level, pos);
    }

    @Override public void onDisabled(ServerLevel level, BlockPos pos, RitualMatch match, SpiritPowerAccess core) {
        state(core).transition = level.getGameTime();
        onStructureLost(level, pos);
    }

    @Override public void onCoreRemoved(ServerLevel level, BlockPos pos, RitualMatch match, SpiritPowerAccess core) {
        onStructureLost(level, pos);
    }

    @Override public void onStructureLost(ServerLevel level, BlockPos pos) {
        FerryData.get(level).remove(GlobalPos.of(level.dimension(), pos));
    }

    @Override public RitualRenderState buildRenderState(RitualMatch match, SpiritPowerAccess core) {
        return new RitualRenderState(RitualRenderState.KIND_SUKIMA_FERRY, core.isEnabled(), match.level(),
                0, 0, 20, new long[0], 0, state(core).transition);
    }

    @Override public List<UiAction> uiActions(ServerLevel level, BlockPos pos, RitualMatch match, SpiritPowerAccess core) {
        return List.of(new UiAction(0, "gui.gensokyou.ferry.rename"));
    }

    @Override public List<InfoLine> uiInfo(ServerLevel level, BlockPos pos, RitualMatch match, SpiritPowerAccess core) {
        String name = state(core).name;
        return List.of(new InfoLine(name.isEmpty() ? "gui.gensokyou.ferry.unnamed" : "gui.gensokyou.ferry.name",
                        new String[]{name}, "", 0, -1F, null),
                new InfoLine("gui.gensokyou.ferry.input", new String[]{InfoLine.compact(
                        spiritInRatePerSecond(level, pos, match, core))}, "", 0, -1F, null),
                new InfoLine(match.level() == 4 ? "gui.gensokyou.ferry.tier_4" : "gui.gensokyou.ferry.tier_3",
                        new String[0], "", 0, -1F, null),
                new InfoLine("gui.gensokyou.ferry.origin_free", new String[0], "", 0, -1F, null));
    }
}
