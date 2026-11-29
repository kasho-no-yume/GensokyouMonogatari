package com.bitsson.gensokyou.worldgen.forest.dungeon;

import com.bitsson.gensokyou.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.Filterable;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class TreeCacheBlockEntity extends BlockEntity {
    private final Map<UUID, TreeBeamTrial.Run> runs = new HashMap<>();
    private final Map<UUID, Long> lastHit = new HashMap<>();
    // Intentionally absent from disk NBT. Every reload restarts with a complete warning.
    private boolean active;
    private long epoch;

    public TreeCacheBlockEntity(BlockPos pos, BlockState state) {
        super(TreeDungeonBlocks.CACHE_ENTITY.get(), pos, state);
    }

    public boolean isMain() { return getBlockState().getBlock() instanceof TreeCacheBlock cache && cache.isMain(); }
    public BlockPos origin() { return TreeDungeonLayout.originFromCache(worldPosition, isMain()); }
    public boolean active() { return active; }
    public long epoch() { return epoch; }
    public TreeDungeonProgress progress(ServerLevel server) { return TreeDungeonData.get(server).tree(origin()); }

    public boolean isDial(BlockPos pos) {
        BlockPos first = origin().offset(TreeDungeonLayout.FIRST_DIAL);
        return pos.getY() == first.getY() && pos.getZ() == first.getZ()
                && pos.getX() >= first.getX() && pos.getX() <= first.getX() + 2;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, TreeCacheBlockEntity cache) {
        if (!(level instanceof ServerLevel server)) return;
        if (cache.isMain()) {
            cache.tickTrial(server);
            if (server.getGameTime() % 20 == 0) cache.tickEncounters(server);
        } else if (server.getGameTime() % 20 == 0) {
            cache.checkPuzzle(server);
        }
    }

    private void tickTrial(ServerLevel server) {
        BlockPos origin = origin();
        Set<UUID> present = new HashSet<>();
        for (ServerPlayer player : server.players()) {
            if (player.isSpectator() || !player.isAlive()) continue;
            TreeBeamTrial.Point point = localFeet(player, origin);
            if (TreeBeamTrial.inRoom(point, player.getBbWidth() / 2, player.getBbHeight())) present.add(player.getUUID());
        }
        if (active != !present.isEmpty()) {
            active = !present.isEmpty();
            epoch = server.getGameTime();
            runs.clear();
            lastHit.clear();
            server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
        runs.keySet().retainAll(present);
        lastHit.keySet().retainAll(present);
        if (!active) return;
        TreeDungeonData data = TreeDungeonData.get(server);
        TreeDungeonProgress progress = data.tree(origin);
        TreeBeamTrial.Phase phase = TreeBeamTrial.phase(active, epoch, server.getGameTime());
        for (ServerPlayer player : server.players()) {
            UUID id = player.getUUID();
            if (!present.contains(id)) continue;
            TreeBeamTrial.Step step = runs.computeIfAbsent(id, ignored -> new TreeBeamTrial.Run())
                    .step(localFeet(player, origin), player.getBbWidth() / 2, player.getBbHeight(), phase);
            if (step.hit() && server.getGameTime() - lastHit.getOrDefault(id, Long.MIN_VALUE / 2) >= TreeDungeonNumbers.BEAM_HIT_COOLDOWN) {
                lastHit.put(id, server.getGameTime());
                player.hurt(server.damageSources().magic(), TreeDungeonNumbers.BEAM_DAMAGE);
                player.displayClientMessage(Component.translatable("message.gensokyou.tree.retry"), true);
            }
            if (step.completed() && progress.completeTrial(id)) {
                data.setDirty();
                player.displayClientMessage(Component.translatable("message.gensokyou.tree.trial_clear"), true);
            }
        }
    }

    private static TreeBeamTrial.Point localFeet(ServerPlayer player, BlockPos origin) {
        return new TreeBeamTrial.Point(player.getX() - origin.getX(), player.getY() - origin.getY(), player.getZ() - origin.getZ());
    }

    private void tickEncounters(ServerLevel server) {
        if (server.getDifficulty() == Difficulty.PEACEFUL) return;
        TreeDungeonData data = TreeDungeonData.get(server);
        TreeDungeonProgress progress = data.tree(origin());
        for (int slot = 0; slot < TreeDungeonLayout.GUARD_COUNT; slot++) {
            if (!progress.canSpawn(slot)) continue;
            var zone = TreeDungeonLayout.zone(slot, origin());
            boolean occupied = server.players().stream().anyMatch(p -> p.isAlive() && !p.isSpectator()
                    && !p.hasInfiniteMaterials() && zone.contains(p.position()));
            BlockPos home = origin().offset(TreeDungeonLayout.perch(slot));
            if (!occupied || !server.hasChunkAt(home)) continue;
            TreeGuardEntity guard = TreeDungeonBlocks.GUARD.get().create(server);
            if (guard == null) continue;
            guard.configure(origin(), slot);
            // Do not spawn a defender into incomplete cross-chunk geometry or a solid perch.
            if (!server.noCollision(guard, guard.getBoundingBox())) continue;
            if (server.addFreshEntity(guard)) {
                progress.guards[slot] = guard.getUUID();
                data.setDirty();
            }
        }
    }

    public void checkPuzzle(ServerLevel server) {
        if (isMain()) return;
        TreeDungeonData data = TreeDungeonData.get(server);
        TreeDungeonProgress progress = data.tree(origin());
        if (!progress.puzzleSolved()) {
            int[] marks = new int[3];
            BlockPos first = origin().offset(TreeDungeonLayout.FIRST_DIAL);
            for (int i = 0; i < marks.length; i++) {
                BlockPos dial = first.offset(i, 0, 0);
                if (!server.hasChunkAt(dial)) return;
                BlockState state = server.getBlockState(dial);
                if (!state.is(TreeDungeonBlocks.WATER_DIAL.get())) return;
                marks[i] = state.getValue(TreeWaterDialBlock.MARK);
            }
            if (progress.trySolve(marks[0], marks[1], marks[2])) data.setDirty();
        }
        if (progress.puzzleSolved() && !getBlockState().getValue(TreeCacheBlock.OPEN)) {
            server.setBlock(worldPosition, getBlockState().setValue(TreeCacheBlock.OPEN, true), 3);
        }
    }

    public void interact(ServerPlayer player) {
        if (!(level instanceof ServerLevel server)) return;
        // Block interaction reach is also checked here for direct/modded invocations.
        if (player.distanceToSqr(Vec3.atCenterOf(worldPosition)) > 36) return;
        TreeDungeonData data = TreeDungeonData.get(server);
        TreeDungeonProgress progress = data.tree(origin());
        UUID id = player.getUUID();
        if (isMain()) {
            if (progress.claimedMain(id)) { message(player, "claimed"); return; }
            if (!progress.puzzleSolved()) { message(player, "water_hint"); return; }
            boolean peaceful = server.getDifficulty() == Difficulty.PEACEFUL;
            int floor = progress.nextGuardFloor();
            if (!peaceful && floor >= 0) {
                message(player, "guard_floor_" + floor); return;
            }
            if (!progress.claimMain(id, peaceful)) { message(player, "main_locked"); return; }
            server.setBlock(worldPosition, getBlockState().setValue(TreeCacheBlock.OPEN, true), 3);
            // Commit before giving items: a second interaction in the same tick cannot duplicate loot.
            data.setDirty();
            give(player, new ItemStack(ModItems.MEMORY_FRAGMENT.get(), TreeDungeonNumbers.MAIN_MEMORY_FRAGMENTS));
            give(player, new ItemStack(ModItems.YEN.get(), TreeDungeonNumbers.MAIN_YEN));
        } else {
            checkPuzzle(server);
            if (progress.claimedRecord(id)) { message(player, "claimed"); return; }
            if (!progress.claimRecord(id)) { message(player, "water_hint"); return; }
            data.setDirty();
            ItemStack record = new ItemStack(Items.WRITTEN_BOOK);
            record.set(DataComponents.CUSTOM_NAME, Component.translatable("item.gensokyou.tree_survey_record"));
            record.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(
                    Filterable.passThrough("Survey record"), "", 0,
                    List.of(Filterable.passThrough(Component.translatable("book.gensokyou.tree_survey_record.1")),
                            Filterable.passThrough(Component.translatable("book.gensokyou.tree_survey_record.2"))), true));
            give(player, record);
        }
        message(player, "reward");
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }

    private static void message(ServerPlayer player, String suffix) {
        player.displayClientMessage(Component.translatable("message.gensokyou.tree." + suffix), true);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("BeamActive", active);
        tag.putLong("BeamEpoch", epoch);
        return tag;
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        active = tag.getBoolean("BeamActive");
        epoch = tag.getLong("BeamEpoch");
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
