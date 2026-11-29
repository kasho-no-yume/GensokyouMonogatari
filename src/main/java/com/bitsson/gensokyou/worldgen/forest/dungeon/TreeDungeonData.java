package com.bitsson.gensokyou.worldgen.forest.dungeon;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Dimension-local durable progress, independent of whether either reward chunk is loaded. */
public final class TreeDungeonData extends SavedData {
    private static final Factory<TreeDungeonData> FACTORY = new Factory<>(TreeDungeonData::new, TreeDungeonData::load, null);
    private final Map<Long, TreeDungeonProgress> trees = new HashMap<>();

    public static TreeDungeonData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, "gensokyou_tree_dungeons");
    }

    public TreeDungeonProgress tree(BlockPos origin) {
        return trees.computeIfAbsent(origin.asLong(), ignored -> new TreeDungeonProgress());
    }

    public void defeated(BlockPos origin, int slot, UUID guard) {
        if (slot < 0 || slot >= TreeDungeonLayout.GUARD_COUNT) return;
        TreeDungeonProgress state = tree(origin);
        if (guard.equals(state.guards[slot])) {
            state.defeated |= 1 << slot;
            setDirty();
        }
    }

    static TreeDungeonData load(CompoundTag tag, HolderLookup.Provider registries) {
        TreeDungeonData data = new TreeDungeonData();
        ListTag list = tag.getList("Trees", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            TreeDungeonProgress state = new TreeDungeonProgress();
            readPlayers(entry, "Trial", state.trialComplete);
            readPlayers(entry, "Main", state.mainClaims);
            readPlayers(entry, "Records", state.recordClaims);
            state.puzzleSolved = entry.getBoolean("Solved");
            state.defeated = entry.getInt("Defeated") & ((1 << TreeDungeonLayout.GUARD_COUNT) - 1);
            for (int slot = 0; slot < state.guards.length; slot++) {
                if (entry.hasUUID("Guard" + slot)) state.guards[slot] = entry.getUUID("Guard" + slot);
            }
            data.trees.put(entry.getLong("Origin"), state);
        }
        return data;
    }

    private static void readPlayers(CompoundTag tag, String key, Set<UUID> target) {
        ListTag players = tag.getList(key, Tag.TAG_COMPOUND);
        for (int i = 0; i < players.size(); i++) {
            CompoundTag entry = players.getCompound(i);
            if (entry.hasUUID("Player")) target.add(entry.getUUID("Player"));
        }
    }

    private static void writePlayers(CompoundTag tag, String key, Set<UUID> players) {
        ListTag list = new ListTag();
        for (UUID player : players) {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Player", player);
            list.add(entry);
        }
        tag.put(key, list);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        trees.forEach((origin, state) -> {
            CompoundTag entry = new CompoundTag();
            entry.putLong("Origin", origin);
            entry.putBoolean("Solved", state.puzzleSolved);
            entry.putInt("Defeated", state.defeated);
            writePlayers(entry, "Trial", state.trialComplete);
            writePlayers(entry, "Main", state.mainClaims);
            writePlayers(entry, "Records", state.recordClaims);
            for (int slot = 0; slot < state.guards.length; slot++) {
                if (state.guards[slot] != null) entry.putUUID("Guard" + slot, state.guards[slot]);
            }
            list.add(entry);
        });
        tag.put("Trees", list);
        return tag;
    }
}
