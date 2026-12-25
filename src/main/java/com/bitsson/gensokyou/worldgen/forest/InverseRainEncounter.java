package com.bitsson.gensokyou.worldgen.forest;

import com.bitsson.gensokyou.entity.SphereDanmaku;
import com.bitsson.gensokyou.worldgen.forest.dungeon.TreeDungeonBlocks;
import com.bitsson.gensokyou.worldgen.forest.dungeon.TreeDungeonNumbers;
import com.bitsson.gensokyou.worldgen.forest.dungeon.TreeGuardEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import static com.bitsson.gensokyou.worldgen.forest.InverseRainSweep.*;

/** A transient clock for the branch, independent of the tree's lighting epoch and the water puzzle. */
public final class InverseRainEncounter {
    public record Post(BlockPos home, AABB zone) {}

    private final ServerLevel level;
    private final BlockPos origin;
    private final ForestSiteData receipts;
    private final InverseRainProgress progress;
    private final AABB station;
    private final List<ChunkPos> chunks;
    private final Post[] posts;
    private final Map<ServerPlayer, AABB> warned = new IdentityHashMap<>();
    private final List<SphereDanmaku> shots = new ArrayList<>();
    private long epoch = OFF;
    private AABB previousBeam;

    InverseRainEncounter(ServerLevel level, BlockPos origin, ForestSiteData receipts, InverseRainProgress progress,
                         InverseRainAnchors anchors, InverseRainStation controls) {
        this.level = level;
        this.origin = origin;
        this.receipts = receipts;
        this.progress = progress;
        station = anchors.volumes().get("station").move(origin);
        chunks = ChunkPos.rangeClosed(new ChunkPos(BlockPos.containing(station.minX, station.minY, station.minZ)),
                new ChunkPos(BlockPos.containing(station.maxX - 1, station.maxY - 1, station.maxZ - 1))).toList();
        double split = origin.getX() + controls.split();
        posts = new Post[]{
                new Post(origin.offset(anchors.feet().get("guard_near")),
                        new AABB(station.minX, station.minY, station.minZ, split + 1, station.maxY, station.maxZ)),
                new Post(origin.offset(anchors.feet().get("guard_far")),
                        new AABB(split - 1, station.minY, station.minZ, station.maxX, station.maxY, station.maxZ))};
    }

    public long epoch() { return epoch; }

    public void track(SphereDanmaku shot) { shots.add(shot); }

    private boolean present(ServerPlayer player) {
        return player.serverLevel() == level && player.isAlive() && !player.isSpectator() && !player.hasInfiniteMaterials()
                && station.intersects(player.getBoundingBox());
    }

    private boolean ready() {
        for (var chunk : chunks) {
            if (!receipts.placed(chunk.toLong()) || level.getChunkSource().getChunkNow(chunk.x, chunk.z) == null
                    || !level.areEntitiesLoaded(chunk.toLong())) return false;
        }
        for (var post : posts) if (!level.isPositionEntityTicking(post.home)) return false;
        return true;
    }

    /** An entity section can arrive later than its blocks. Only call after ready() proves absence. */
    private void reconcile(int slot) {
        if ((progress.shared().cleared() & (1 << slot)) != 0) return;
        var id = progress.guard(slot);
        if (id != null) {
            if (level.getEntity(id) instanceof TreeGuardEntity guard && guard.stationed(origin, slot) && guard.isAlive()) return;
            progress.releaseGuard(slot, id);
        }
        var guard = TreeDungeonBlocks.GUARD.get().create(level);
        if (guard == null) return;
        guard.configureStation(origin, slot, posts[slot].home);
        if (!level.noCollision(guard, guard.getBoundingBox()) || !progress.reserveGuard(slot, guard.getUUID())) return;
        if (!level.addFreshEntity(guard)) progress.releaseGuard(slot, guard.getUUID());
    }

    /** Called by the persistent entity. Retired or stale copies cannot attack on a later load. */
    public Post post(TreeGuardEntity guard, int slot) {
        if (slot < 0 || slot >= posts.length || !guard.stationed(origin, slot) || !guard.getUUID().equals(progress.guard(slot))
                || progress.shared().gold() || level.getDifficulty() == Difficulty.PEACEFUL) {
            guard.discard();
            return null;
        }
        return epoch == OFF ? null : posts[slot];
    }

    public void defeated(TreeGuardEntity guard, int slot) {
        if (guard.stationed(origin, slot) && level.getDifficulty() != Difficulty.PEACEFUL)
            progress.defeatGuard(slot, guard.getUUID());
    }

    void forget(ServerPlayer player) { warned.remove(player); }

    void tick() {
        boolean peaceful = level.getDifficulty() == Difficulty.PEACEFUL;
        if (peaceful) progress.resolvePeaceful();
        boolean retired = peaceful || progress.shared().gold();
        if (retired) for (int i = 0; i < posts.length; i++) {
            var id = progress.guard(i);
            if (id == null) continue;
            if (level.getEntity(id) instanceof TreeGuardEntity guard && guard.stationed(origin, i)) guard.discard();
            progress.releaseGuard(i, id);
        }
        if (retired || level.players().stream().noneMatch(this::present) || !ready()) {
            if (epoch == OFF) return;
            epoch = OFF;
            warned.clear();
            for (var shot : shots) if (!shot.isRemoved()) shot.discard();
            shots.clear();
            previousBeam = null;
            return;
        }
        shots.removeIf(SphereDanmaku::isRemoved);
        long now = level.getGameTime();
        if (epoch == OFF) epoch = now;
        long age = now - epoch;
        if (age % 20 == 0) for (int slot = 0; slot < posts.length; slot++) reconcile(slot);
        var lane = lane(age);
        int tick = (int) (age % PERIOD);
        if (tick == 0 || tick == WARNING - 15 || tick == WARNING) {
            var pos = origin.offset(BlockPos.containing(lane.start, lane.y, lane.north));
            level.playSound(null, pos, tick == WARNING ? SoundEvents.TRIDENT_RETURN : SoundEvents.RESPAWN_ANCHOR_CHARGE,
                    SoundSource.BLOCKS, 1.3F, tick == 0 ? .8F : 1.4F);
        }
        if (tick >= WARNING + LIVE) {
            warned.clear();
            previousBeam = null;
            return;
        }
        // Players joining mid-sweep enter on the next warning. Remove a hit player for the rest of this pass.
        warned.keySet().removeIf(p -> !present(p));
        if (tick < WARNING) {
            for (var player : level.players()) if (present(player)) warned.put(player, player.getBoundingBox());
            return;
        }
        var beam = lane.beam(level, origin, tick).move(origin);
        if (previousBeam == null) previousBeam = beam;
        var iterator = warned.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            var player = entry.getKey();
            var body = player.getBoundingBox();
            if (touches(entry.setValue(body), body, previousBeam, beam)) {
                iterator.remove();
                player.hurt(level.damageSources().magic(), TreeDungeonNumbers.BEAM_DAMAGE);
                player.displayClientMessage(Component.translatable("message.gensokyou.inverse_rain.swept"), true);
            }
        }
        previousBeam = beam;
    }
}
