package com.bitsson.gensokyou.worldgen.forest;

import com.bitsson.gensokyou.network.InverseRainGateFlashPayload;
import com.bitsson.gensokyou.network.InverseRainSyncPayload;
import com.bitsson.gensokyou.network.InverseRainSyncPayload.View;
import com.bitsson.gensokyou.registry.LandmarkBlocks;
import com.bitsson.gensokyou.worldgen.forest.InverseRainProgress.Water;
import com.bitsson.gensokyou.worldgen.forest.InverseRainStation.Control;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.bitsson.gensokyou.worldgen.forest.InverseRainGates.label;

/** Owned by the verified level plan. Only already sent, populated tree chunks subscribe a player. */
public final class InverseRainExpedition {
    private final ServerLevel level;
    private final ForestSitePlan.Placement tree;
    private final ForestSiteData receipts;
    private final InverseRainProgress progress;
    private final InverseRainGates gates;
    private final InverseRainStation station;
    private final InverseRainEncounter encounter;
    private final InverseRainSurvey survey;
    private final InverseRainCrossing crossing;
    private final BlockPos heart;
    private boolean gold;
    private final BlockPos[] gaugeBases = new BlockPos[3];
    private Water projected;
    private final List<ChunkPos> footprint;
    private final Map<ServerPlayer, View> sent = new IdentityHashMap<>();
    private boolean watchesChanged;
    private long revision, epoch;
    private InverseRainProgress.Phase phase;

    InverseRainExpedition(ServerLevel level, ForestSitePlan.Placement tree, ForestSiteData receipts, InverseRainStructure structure) {
        this.level = level;
        this.tree = tree;
        this.receipts = receipts;
        progress = InverseRainProgress.open(level, tree);
        var anchors = structure.anchors();
        station = structure.station();
        survey = structure.survey();
        encounter = new InverseRainEncounter(level, tree.origin(), receipts, progress, anchors, station);
        crossing = new InverseRainCrossing(level, tree.origin(), receipts, progress);
        heart = anchors.feet().get("heart");
        gold = progress.shared().gold();
        gates = anchors.gates();
        for (int i = 0; i < gaugeBases.length; i++) gaugeBases[i] = tree.origin().offset(gates.slot(i, 0));
        footprint = ChunkPos.rangeClosed(new ChunkPos(tree.minX() >> 4, tree.minZ() >> 4),
                new ChunkPos(tree.maxX() >> 4, tree.maxZ() >> 4)).toList();
    }

    public InverseRainProgress progress() { return progress; }
    public InverseRainEncounter encounter() { return encounter; }

    private boolean canUse(ServerPlayer player, BlockPos pos, Block expected) {
        if (player.serverLevel() != level || !player.isAlive() || player.isSpectator()
                || level.getServer().getPlayerList().getPlayer(player.getUUID()) != player
                || !player.canInteractWithBlock(pos, 0)) return false;
        var key = new ChunkPos(pos);
        if (!receipts.placed(key.toLong())) return false;
        var chunk = level.getChunkSource().getChunkNow(key.x, key.z);
        return chunk != null && chunk.getBlockState(pos).is(expected);
    }

    /** -1 lets other block interactions proceed. A blocked or locked wheel still consumes the click. */
    int wheel(ServerPlayer player, BlockPos pos) {
        int index = gates.index(tree.origin(), pos);
        return index >= 0 && canUse(player, pos, Blocks.WAXED_CHISELED_COPPER) ? index : -1;
    }

    public boolean turn(ServerPlayer player, BlockPos pos, boolean reset) {
        int gate = wheel(player, pos);
        return gate >= 0 && turn(player, gate, reset);
    }

    boolean turn(ServerPlayer player, int gate, boolean reset) {
        var pos = tree.origin().offset(gates.wheel(gate));
        int next = (gate + 1) % 3;
        var before = progress.shared();
        if (before.blue()) {
            player.displayClientMessage(Component.translatable("message.gensokyou.inverse_rain.locked"), true);
            return false;
        }
        if (reset) {
            boolean changed = progress.resetWater();
            if (changed) level.playSound(null, pos, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, .7F, .85F);
            player.displayClientMessage(Component.translatable("message.gensokyou.inverse_rain.reset"), true);
            return changed;
        }
        if (!progress.turn(gate)) {
            boolean empty = before.water().level(gate) == 0;
            int blocked = empty ? gate : next;
            var wheel = tree.origin().offset(gates.wheel(blocked));
            level.playSound(null, pos, SoundEvents.DISPENSER_FAIL, SoundSource.BLOCKS, .7F, .85F);
            PacketDistributor.sendToPlayersTrackingChunk(level, new ChunkPos(wheel), new InverseRainGateFlashPayload(wheel));
            player.displayClientMessage(empty ? Component.translatable("message.gensokyou.inverse_rain.empty", label(blocked))
                    : Component.translatable("message.gensokyou.inverse_rain.full", label(blocked)), true);
            return false;
        }
        var after = progress.shared();
        if (after.blue()) {
            level.playSound(null, pos, SoundEvents.CONDUIT_ACTIVATE, SoundSource.BLOCKS, 1F, 1.2F);
            player.displayClientMessage(Component.translatable("message.gensokyou.inverse_rain.blue"), true);
        } else {
            level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, .7F, 1.05F);
            player.displayClientMessage(Component.translatable("message.gensokyou.inverse_rain.transfer",
                    label(gate), label(next), after.water().a(), after.water().b(), after.water().c()), true);
        }
        return true;
    }

    /** Reconcile only the nine authored slots. A missing column catches up on its own load/receipt. */
    private void projectWater(Water water) {
        if (water.equals(projected)) return;
        for (int i = 0; i < gaugeBases.length; i++) {
            var base = gaugeBases[i];
            var key = new ChunkPos(base);
            if (!receipts.placed(key.toLong())) continue;
            var chunk = level.getChunkSource().getChunkNow(key.x, key.z);
            if (chunk == null) continue;
            for (int h = 0; h < 3; h++) {
                var pos = base.above(h);
                var old = chunk.getBlockState(pos);
                var tile = LandmarkBlocks.TILE.get();
                var copper = Blocks.WAXED_WEATHERED_CUT_COPPER;
                var desired = water.level(i) == h ? tile : copper;
                if (!old.is(desired) && (old.is(tile) || old.is(copper)))
                    level.setBlock(pos, desired.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
        projected = water;
    }

    private Control control(ServerPlayer player, BlockPos pos) {
        var control = station.control(tree.origin(), pos);
        return control != null && canUse(player, pos, control.block()) && visible(player, pos) ? control : null;
    }

    private boolean visible(ServerPlayer player, BlockPos pos) {
        var ray = level.clip(new ClipContext(player.getEyePosition(), Vec3.atCenterOf(pos),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return ray.getBlockPos().equals(pos);
    }

    boolean useReturn(ServerPlayer player, BlockPos pos, boolean mainHand) {
        if (!tree.origin().offset(InverseRainWell.RETURN).below().equals(pos)
                || !canUse(player, pos, LandmarkBlocks.TILE.get()) || !visible(player, pos)) return false;
        if (mainHand) {
            boolean joined = progress.shared().joined();
            if (!crossing.land(player, joined ? InverseRainWell.ENTRY : heart, joined ? 153 : 180))
                player.displayClientMessage(Component.translatable("message.gensokyou.inverse_rain.no_landing"), true);
        }
        return true;
    }

    boolean useStation(ServerPlayer player, BlockPos pos, boolean mainHand) {
        var control = control(player, pos);
        if (control == null) return false;
        if (!mainHand) return true;
        if (control == Control.ARCHIVE) {
            if (!giveRecord(player, pos)) hint(player);
        } else if (progress.shared().gold() && player.isShiftKeyDown()) {
            returnToWell(player);
        } else {
            calibrate(pos, control);
            hint(player);
        }
        return true;
    }

    public boolean calibrate(ServerPlayer player, BlockPos pos) {
        var control = control(player, pos);
        return control != null && control != Control.ARCHIVE && calibrate(pos, control);
    }

    private boolean calibrate(BlockPos pos, Control control) {
        if (!progress.calibrate(control.ordinal(), level.getDifficulty() == Difficulty.PEACEFUL)) return false;
        level.playSound(null, pos, SoundEvents.COPPER_BULB_TURN_ON, SoundSource.BLOCKS, 1F, control == Control.BRIDGE ? .85F : 1.2F);
        return true;
    }

    private void hint(ServerPlayer player) {
        var state = progress.shared();
        var message = state.gold() ? (progress.personal(player.getUUID()).recordClaimed()
                ? Component.translatable("message.gensokyou.inverse_rain.record_taken")
                : Component.translatable("message.gensokyou.inverse_rain.gold"))
                : !Control.BRIDGE.calibrated(state.calibrated()) ? Component.translatable("message.gensokyou.inverse_rain.find_bridge")
                : !Control.LENS.calibrated(state.calibrated()) ? Component.translatable("message.gensokyou.inverse_rain.find_lens")
                : Component.translatable("message.gensokyou.inverse_rain.guards", 2 - Integer.bitCount(state.cleared()));
        player.displayClientMessage(message, true);
    }

    private void returnToWell(ServerPlayer player) {
        // Face the first rising tread towards (8, 32, -10), through the gap in the trunk.
        if (!crossing.land(player, InverseRainWell.ENTRY, 153)) {
            player.displayClientMessage(Component.translatable("message.gensokyou.inverse_rain.return_blocked"), true);
            return;
        }
        player.displayClientMessage(Component.translatable("message.gensokyou.inverse_rain.returned"), true);
    }

    public boolean claimRecord(ServerPlayer player, BlockPos pos) {
        return control(player, pos) == Control.ARCHIVE && giveRecord(player, pos);
    }

    private boolean giveRecord(ServerPlayer player, BlockPos pos) {
        if (!progress.claimRecord(player.getUUID(), () -> deliverRecord(player))) return false;
        level.playSound(null, pos, SoundEvents.CHISELED_BOOKSHELF_PICKUP, SoundSource.BLOCKS, 1F, 1F);
        return true;
    }

    private boolean deliverRecord(ServerPlayer player) {
        var chart = survey.copy(level, tree.origin());
        if (player.getInventory().getFreeSlot() < 0 || !player.getInventory().add(chart)) {
            var drop = new ItemEntity(level, player.getX(), player.getY(), player.getZ(), chart);
            drop.setDeltaMovement(Vec3.ZERO);
            drop.setExtendedLifetime();
            drop.setTarget(player.getUUID());
            if (!level.addFreshEntity(drop)) return false;
            player.displayClientMessage(Component.translatable("message.gensokyou.inverse_rain.record_dropped"), true);
        } else player.displayClientMessage(Component.translatable("message.gensokyou.inverse_rain.record_taken"), true);
        return true;
    }

    void changed(ChunkPos pos) {
        if (tree.intersects(pos, 0)) watchesChanged = true;
    }

    void loaded(ChunkPos pos) {
        if (!tree.intersects(pos, 0)) return;
        changed(pos);
        crossing.loaded(pos);
        for (var base : gaugeBases) if (pos.x == (base.getX() >> 4) && pos.z == (base.getZ() >> 4)) projected = null;
    }

    void forget(ServerPlayer player) {
        encounter.forget(player);
        crossing.forget(player);
        sent.remove(player);
        watchesChanged = true;
    }

    /** Coalesce placement, watch events and both branches before publishing the tick's final view. */
    void tick() {
        long previous = encounter.epoch();
        encounter.tick();
        boolean trialChanged = crossing.tick(sent.keySet());
        if (!trialChanged && !watchesChanged && progress.revision() == revision && previous == encounter.epoch()) return;
        watchesChanged = false;
        revision = progress.revision();
        var shared = progress.shared();
        if (!gold && shared.gold()) {
            gold = true;
            var pos = tree.origin().offset(station.bridge());
            level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1F, 1.3F);
            for (var player : level.players()) if (player.distanceToSqr(Vec3.atCenterOf(pos)) < 32 * 32) hint(player);
        }
        projectWater(shared.water());
        var viewers = new HashSet<ServerPlayer>();
        var source = level.getChunkSource();
        for (var pos : footprint) {
            if (viewers.size() == level.players().size()) break;
            if (receipts.placed(pos.toLong()) && source.getChunkNow(pos.x, pos.z) != null)
                viewers.addAll(source.chunkMap.getPlayers(pos, false)); // excludes pending sends
        }
        sent.keySet().removeIf(player -> {
            boolean valid = player.serverLevel() == level && !player.hasDisconnected() && !player.isRemoved();
            if (valid && viewers.contains(player)) return false;
            crossing.forget(player);
            if (valid) PacketDistributor.sendToPlayer(player, new InverseRainSyncPayload(tree.origin(), Optional.empty()));
            return true;
        });
        if (viewers.isEmpty()) return;
        if (sent.isEmpty() || shared.phase() != phase) {
            phase = shared.phase();
            epoch = level.getGameTime();
        }
        for (var player : viewers) {
            if (player.serverLevel() != level || player.hasDisconnected() || player.isRemoved()) continue;
            var view = new View(shared, progress.personal(player.getUUID()), epoch, Mth.getSeed(tree.origin()), gates, station,
                    encounter.epoch(), crossing.trial(player));
            if (!view.equals(sent.put(player, view)))
                PacketDistributor.sendToPlayer(player, new InverseRainSyncPayload(tree.origin(), Optional.of(view)));
        }
    }
}
