package com.bitsson.gensokyou.worldgen.forest;

import com.bitsson.gensokyou.mixin.InverseRainTeleportAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.bitsson.gensokyou.worldgen.forest.InverseRainWell.*;

/** The shelves belong to the site; collision history and warning clocks belong to each live connection. */
final class InverseRainCrossing {
    private final ServerLevel level;
    private final BlockPos origin;
    private final ForestSiteData receipts;
    private final InverseRainProgress progress;
    private final Map<ChunkPos, List<BlockPos>> shelves = new HashMap<>();
    private final Set<ChunkPos> pending = new HashSet<>();
    private final Map<ServerPlayer, Run> runs = new IdentityHashMap<>();
    private final List<ChunkPos> chunks;

    InverseRainCrossing(ServerLevel level, BlockPos origin, ForestSiteData receipts, InverseRainProgress progress) {
        this.level = level;
        this.origin = origin;
        this.receipts = receipts;
        this.progress = progress;
        chunks = ChunkPos.rangeClosed(new ChunkPos(origin.offset(-14, 0, -14)), new ChunkPos(origin.offset(15, 0, 14))).toList();
        for (var cell : InverseRainSteps.CELLS.keySet()) {
            var pos = origin.offset(cell);
            shelves.computeIfAbsent(new ChunkPos(pos), key -> new ArrayList<>()).add(pos);
        }
        pending.addAll(shelves.keySet());
    }

    void loaded(ChunkPos pos) { if (shelves.containsKey(pos)) pending.add(pos); }

    /** Only fill the preflighted air cells. A visitor in the growing shelf gets time to move clear. */
    private boolean grow(ChunkPos key) {
        if (!receipts.placed(key.toLong())) return false;
        var chunk = level.getChunkSource().getChunkNow(key.x, key.z);
        if (chunk == null || !level.areEntitiesLoaded(key.toLong())) return false;
        boolean clear = true;
        for (var pos : shelves.get(key)) {
            if (!chunk.getBlockState(pos).isAir()) continue;
            if (!level.isUnobstructed(null, Shapes.create(new AABB(pos)))) {
                clear = false;
                continue;
            }
            var cell = InverseRainSteps.CELLS.get(pos.subtract(origin));
            level.setBlock(pos, cell.state(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        return clear;
    }

    void forget(ServerPlayer player) { runs.remove(player); }

    Trial trial(ServerPlayer player) {
        var run = runs.get(player);
        return run == null ? Trial.OFF : run.trial();
    }

    private boolean ready() {
        for (var pos : chunks) if (!receipts.placed(pos.toLong()) || level.getChunkSource().getChunkNow(pos.x, pos.z) == null)
            return false;
        return true;
    }

    private static int sequence(ServerPlayer player) {
        return ((InverseRainTeleportAccessor) player.connection).gensokyou$teleportSequence();
    }

    private AABB local(ServerPlayer player) {
        return player.getBoundingBox().move(-origin.getX(), -origin.getY(), -origin.getZ());
    }

    /** Called before the expedition's change-only packet pass. Positions never enter the view or SavedData. */
    boolean tick(Set<ServerPlayer> viewers) {
        if (!progress.shared().joined()) return false;
        pending.removeIf(this::grow);
        if (viewers.isEmpty() || !ready()) {
            if (runs.isEmpty()) return false;
            runs.clear();
            return true;
        }
        long now = level.getGameTime();
        boolean changed = false;
        for (var player : viewers) {
            var body = local(player);
            if (player.serverLevel() != level || player.hasDisconnected() || !player.isAlive() || player.isSpectator()
                    || player.isPassenger() || progress.personal(player.getUUID()).crossed() || !nearby(body)) {
                var old = runs.remove(player);
                if (old != null && old.trial().active()) {
                    changed = true;
                    if (player.serverLevel() == level && player.isAlive() && !player.hasDisconnected()) lost(player);
                }
                continue;
            }
            var run = runs.computeIfAbsent(player, key -> new Run());
            var before = run.trial();
            switch (run.step(body, now, sequence(player))) {
                case START -> player.displayClientMessage(Component.translatable("message.gensokyou.inverse_rain.start"), true);
                case GATE -> {
                    if (run.trial().passed() > before.passed()) {
                        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1F, 1 + .25F * run.trial().passed());
                        player.displayClientMessage(run.trial().passed() == 2
                                ? Component.translatable("message.gensokyou.inverse_rain.last_gate")
                                : Component.translatable("message.gensokyou.inverse_rain.checkpoint"), true);
                    }
                }
                case LOST -> lost(player);
                case HIT -> retry(player, run, now, before.passed());
                case COMPLETE -> {
                    if (progress.completeTrial(player.getUUID())) {
                        player.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, .65F, 1.15F);
                        player.displayClientMessage(Component.translatable("message.gensokyou.inverse_rain.crossed"), true);
                    }
                    runs.remove(player);
                }
                case NONE -> {}
            }
            if (run.trial().tick(now) == WARNING - 15)
                player.playNotifySound(SoundEvents.TRIDENT_RIPTIDE_1.value(), SoundSource.BLOCKS, .7F, 1.4F);
            changed |= !before.equals(run.trial());
        }
        return changed;
    }

    private static void lost(ServerPlayer player) {
        player.displayClientMessage(Component.translatable("message.gensokyou.inverse_rain.lost"), true);
    }

    private void retry(ServerPlayer player, Run run, long now, int passed) {
        player.hurt(level.damageSources().magic(), 2F);
        if (!player.isAlive()) return;
        for (int i = passed; i >= 0; i--) {
            if (!land(player, LANDINGS.get(i), i == 1 ? -25 : i == 2 ? 170 : 153)) continue;
            run.retry(local(player), now, sequence(player), i);
            player.displayClientMessage(Component.translatable("message.gensokyou.inverse_rain.retry", i), true);
            return;
        }
        player.displayClientMessage(Component.translatable("message.gensokyou.inverse_rain.no_landing"), true);
    }

    boolean land(ServerPlayer player, BlockPos anchor, float yaw) {
        var feet = origin.offset(anchor);
        var floor = feet.below();
        var to = Vec3.atBottomCenterOf(feet);
        var body = player.getBoundingBox().move(to.subtract(player.position()));
        if (!receipts.placed(new ChunkPos(feet).toLong()) || !level.hasChunkAt(feet)
                || !level.getWorldBorder().isWithinBounds(feet) || !level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)
                || !level.getBlockState(feet).isAir() || !level.getBlockState(feet.above()).isAir()
                || !level.noCollision(player, body)) return false;
        player.teleportTo(level, to.x, to.y, to.z, yaw, -12);
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
        player.resetFallDistance();
        level.playSound(null, feet, SoundEvents.TRIDENT_RETURN, SoundSource.BLOCKS, .8F, 1.25F);
        return true;
    }
}
