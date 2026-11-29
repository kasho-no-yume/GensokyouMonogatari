package com.bitsson.gensokyou.worldgen.forest.dungeon;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TreeDungeonProgressTest {
    @Test void wrongPuzzleCanBeRetriedImmediatelyAndCorrectSolutionLatches() {
        var progress = new TreeDungeonProgress();
        assertFalse(progress.trySolve(1, 2, 3));
        assertFalse(progress.puzzleSolved());
        assertTrue(progress.trySolve(2, 3, 1));
        assertTrue(progress.puzzleSolved());
        assertFalse(progress.trySolve(3, 1, 2));
        assertTrue(progress.puzzleSolved());
    }

    @Test void mainRewardNeedsSharedSealsAndPersonalTrial() {
        var progress = new TreeDungeonProgress();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertFalse(progress.claimMain(a, true));
        assertTrue(progress.completeTrial(a));
        assertFalse(progress.claimMain(a, true));
        progress.trySolve(2, 3, 1);
        progress.defeated = 127;
        assertEquals(3, progress.nextGuardFloor());
        assertFalse(progress.claimMain(a, false));
        assertTrue(progress.claimMain(a, true));
        progress.defeated = 255;
        assertFalse(progress.claimMain(a, false));
        assertFalse(progress.claimMain(b, false));
        progress.completeTrial(b);
        assertTrue(progress.claimMain(b, false));
    }

    @Test void sideRewardNeedsOnlyPuzzleAndIsPersonal() {
        var progress = new TreeDungeonProgress();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertFalse(progress.claimRecord(a));
        progress.trySolve(2, 3, 1);
        assertTrue(progress.claimRecord(a));
        assertFalse(progress.claimRecord(a));
        assertTrue(progress.claimRecord(b));
        assertFalse(progress.completedTrial(a));
    }

    @Test void claimsPuzzleDefeatsAndSpawnCapsSurviveSaveReload() {
        var data = new TreeDungeonData();
        var origin = new BlockPos(100, 64, -200);
        var progress = data.tree(origin);
        UUID player = UUID.randomUUID(), guard = UUID.randomUUID();
        progress.completeTrial(player);
        progress.trySolve(2, 3, 1);
        assertTrue(progress.claimMain(player, true));
        progress.claimRecord(player);
        for (int i = 0; i < 6; i++) assertTrue(progress.canSpawn(i));
        progress.guards[2] = guard;
        assertFalse(progress.canSpawn(2));
        data.defeated(origin, 2, UUID.randomUUID());
        assertEquals(0, progress.defeated);
        data.defeated(origin, 2, guard);
        var loaded = TreeDungeonData.load(data.save(new CompoundTag(), null), null).tree(origin);
        assertTrue(loaded.puzzleSolved());
        assertTrue(loaded.completedTrial(player));
        assertFalse(loaded.claimMain(player, true));
        assertFalse(loaded.claimRecord(player));
        assertEquals(guard, loaded.guards[2]);
        assertEquals(4, loaded.defeated);
        assertFalse(loaded.canSpawn(2));
        assertTrue(loaded.canSpawn(3));
    }

    @Test void treeInstancesAndDimensionsHaveIndependentLedgers() {
        UUID player = UUID.randomUUID();
        var a = new TreeDungeonData();
        var b = new TreeDungeonData();
        a.tree(BlockPos.ZERO).completeTrial(player);
        assertFalse(a.tree(new BlockPos(100, 0, 0)).completedTrial(player));
        assertFalse(b.tree(BlockPos.ZERO).completedTrial(player));
    }

    @Test void hooksAndPerchesMatchTheGeometryContract() {
        var origin = new BlockPos(10, 80, -30);
        assertEquals(origin, TreeDungeonLayout.originFromCache(origin.offset(12, 40, 0), true));
        assertEquals(origin, TreeDungeonLayout.originFromCache(origin.offset(25, 57, 1), false));
        assertEquals(new BlockPos(-9, 4, 7), TreeDungeonLayout.perch(0));
        assertEquals(new BlockPos(34, 59, 1), TreeDungeonLayout.perch(5));
        assertEquals(new BlockPos(16, 80, 9), TreeDungeonLayout.perch(7));
        assertThrows(IllegalArgumentException.class, () -> TreeDungeonLayout.perch(8));
        assertEquals(origin.offset(25, 57, 1), TreeDungeonLayout.anchors(origin).get("observation_record"));
        assertEquals(origin.offset(-5, 27, -1), TreeDungeonLayout.anchors(origin).get("broken_bridge"));
    }
}
