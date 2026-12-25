package com.bitsson.gensokyou.worldgen.forest;

import com.bitsson.gensokyou.network.ForestSitesSyncPayload;
import com.bitsson.gensokyou.network.InverseRainSyncPayload;
import com.bitsson.gensokyou.worldgen.forest.InverseRainProgress.Personal;
import com.bitsson.gensokyou.worldgen.forest.InverseRainProgress.Phase;
import com.bitsson.gensokyou.worldgen.forest.InverseRainProgress.Water;
import com.bitsson.gensokyou.worldgen.forest.InverseRainWell.Trial;
import com.bitsson.gensokyou.worldgen.forest.dungeon.TreeDungeonData;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class InverseRainProgressTest {
    private static final BlockPos ORIGIN = new BlockPos(-2992, 75, -1232);
    private static final InverseRainGates GATES = new InverseRainGates(-26, -7, 7, 0, -7);
    private static final InverseRainStation STATION = new InverseRainStation(new BlockPos(32, 27, 12),
            new BlockPos(39, 27, 12), new BlockPos(40, 27, 6));
    private final UUID west = UUID.randomUUID(), east = UUID.randomUUID();
    private final InverseRainProgress tree = new InverseRainProgress(ORIGIN);

    private static InverseRainProgress reopen(InverseRainProgress tree) {
        return InverseRainProgress.load(ORIGIN, tree.save(new CompoundTag(), null));
    }

    private static void blue(InverseRainProgress tree) {
        assertTrue(tree.turn(1));
        assertTrue(tree.turn(0));
        assertTrue(tree.turn(1));
    }

    @Test void separateBranchesCanFinishInEitherOrderAndOnlyLatchOnce() {
        for (boolean goldFirst : List.of(true, false)) {
            var site = new InverseRainProgress(ORIGIN);
            assertTrue(site.turn(1));
            assertTrue(site.calibrate(0, true));
            assertTrue(site.turn(0));
            var resumed = reopen(site);
            assertEquals(new Water(1, 1, 1), resumed.shared().water());
            assertEquals(1, resumed.shared().calibrated());
            assertTrue(goldFirst ? resumed.calibrate(1, true) : resumed.turn(1));
            assertEquals(goldFirst ? Phase.GOLD : Phase.BLUE, resumed.shared().phase());
            assertFalse(resumed.completeTrial(west));
            assertEquals(goldFirst, resumed.claimRecord(east, () -> true));
            assertTrue(goldFirst ? resumed.turn(1) : resumed.calibrate(1, true));
            assertEquals(Phase.CONFLUENCE, resumed.shared().phase());
            var saved = reopen(resumed);
            assertEquals(resumed.shared(), saved.shared());
            assertFalse(saved.calibrate(1, false));
            assertFalse(saved.turn(2));
            assertFalse(saved.resetWater());
            assertFalse(saved.resolvePeaceful());
            assertFalse(saved.isDirty());
        }
    }

    @Test void blockedAndResetTurnsLeaveTheOtherBranchIntact() {
        assertFalse(tree.turn(2));
        assertFalse(tree.resetWater());
        assertFalse(tree.isDirty());
        assertTrue(tree.calibrate(1, false));
        assertTrue(tree.turn(0));
        assertFalse(tree.turn(0)); // B is full
        assertTrue(tree.resetWater());
        var saved = reopen(tree);
        assertEquals(2, saved.shared().calibrated());
        assertEquals(Water.INITIAL, saved.shared().water());
    }

    @Test void allSevenWaterStatesAreReachableAndSolvableWithoutReset() {
        var incoming = new HashMap<Water, List<Water>>();
        var seen = new HashSet<Water>();
        var queue = new ArrayDeque<InverseRainProgress>();
        queue.add(tree);
        seen.add(Water.INITIAL);
        while (!queue.isEmpty()) {
            var state = queue.removeFirst();
            var from = state.shared().water();
            for (int gate = 0; gate < 3; gate++) {
                var step = reopen(state);
                boolean moved = step.turn(gate);
                var to = step.shared().water();
                assertEquals(moved, step.isDirty());
                if (from.equals(Water.TARGET) || from.level(gate) == 0 || from.level((gate + 1) % 3) == 2) {
                    assertFalse(moved);
                    assertEquals(from, to);
                } else {
                    assertTrue(moved);
                    assertEquals(1, from.level(gate) - to.level(gate));
                    assertEquals(1, to.level((gate + 1) % 3) - from.level((gate + 1) % 3));
                    incoming.computeIfAbsent(to, k -> new java.util.ArrayList<>()).add(from);
                    if (seen.add(to)) queue.add(step);
                }
            }
            state.resetWater();
            assertEquals(from.equals(Water.TARGET) ? Water.TARGET : Water.INITIAL, state.shared().water());
        }
        var legal = new HashSet<Water>();
        for (int a = 0; a <= 2; a++) for (int b = 0; b <= 2; b++) for (int c = 0; c <= 2; c++)
            if (a + b + c == 3) legal.add(new Water(a, b, c));
        assertEquals(legal, seen);
        // Walk the actual reverse edges, excluding resets and blocked wheel turns.
        var distance = new HashMap<Water, Integer>();
        var work = new ArrayDeque<Water>();
        work.add(Water.TARGET);
        distance.put(Water.TARGET, 0);
        while (!work.isEmpty()) {
            var to = work.removeFirst();
            for (var from : incoming.getOrDefault(to, List.of()))
                if (distance.putIfAbsent(from, distance.get(to) + 1) == null) work.add(from);
        }
        assertEquals(legal, distance.keySet());
        assertEquals(3, distance.get(Water.INITIAL));
        assertEquals(3, java.util.Collections.max(distance.values()));
    }

    @Test void stationUsesVerifiedGuardIdentitiesAcrossUnloadAndPeacefulCanFinishIt() {
        var near = UUID.randomUUID();
        var far = UUID.randomUUID();
        assertTrue(tree.reserveGuard(0, near));
        assertFalse(tree.reserveGuard(1, near));
        assertTrue(tree.reserveGuard(1, far));
        assertTrue(tree.calibrate(1, false));
        assertTrue(tree.defeatGuard(0, near));
        var saved = reopen(tree);
        assertFalse(saved.reserveGuard(0, near));
        assertEquals(far, saved.guard(1));
        assertFalse(saved.reserveGuard(1, UUID.randomUUID()));
        assertFalse(saved.defeatGuard(1, near));
        assertTrue(saved.calibrate(0, false));
        assertFalse(saved.shared().gold());
        assertFalse(saved.claimRecord(west, () -> fail("Locked archive delivered")));
        var peaceful = reopen(saved);
        assertTrue(peaceful.resolvePeaceful());
        assertTrue(reopen(peaceful).shared().gold());
        assertTrue(saved.defeatGuard(1, far));
        assertFalse(saved.defeatGuard(1, far));
        assertTrue(reopen(saved).shared().gold());
    }

    @Test void retiringOrReplacingAMissingGuardCannotAwardItsKill() {
        assertTrue(tree.reserveGuard(0, west));
        assertTrue(tree.reserveGuard(1, east));
        assertTrue(tree.calibrate(0, false));
        var saved = reopen(tree);
        assertFalse(saved.releaseGuard(0, east));
        assertTrue(saved.releaseGuard(0, west));
        var replacement = UUID.randomUUID();
        assertTrue(saved.reserveGuard(0, replacement));
        assertFalse(saved.defeatGuard(0, west));
        assertTrue(saved.calibrate(1, false));
        assertTrue(saved.defeatGuard(1, east));
        assertFalse(saved.shared().gold());
        assertTrue(saved.resolvePeaceful());
        assertFalse(saved.defeatGuard(0, replacement));
        assertTrue(saved.releaseGuard(0, replacement));
        assertEquals(2, reopen(saved).shared().cleared());
        assertFalse(saved.reserveGuard(0, west));
    }

    @Test void crossingAndClaimsArePerVisitorEvenAfterBloomAndRestart() {
        blue(tree);
        tree.calibrate(0, true);
        tree.calibrate(1, true);
        assertTrue(tree.completeTrial(west));
        assertFalse(tree.claimMain(west));
        assertTrue(tree.claimRecord(east, () -> true));
        assertFalse(tree.finishFinale(east));
        assertTrue(tree.finishFinale(west));
        assertTrue(tree.claimMain(west));
        assertFalse(tree.claimMain(west));
        var saved = reopen(tree);
        assertEquals(Phase.BLOOM, saved.shared().phase());
        assertEquals(new Personal(true, false, true), saved.personal(west));
        assertEquals(new Personal(false, true, false), saved.personal(east));
        assertFalse(saved.finishFinale(west));
        assertFalse(saved.claimMain(west));
        assertFalse(saved.claimRecord(east, () -> fail("Delivered twice")));
        assertFalse(saved.claimMain(east));
        assertFalse(saved.isDirty());
        assertTrue(saved.completeTrial(east));
        assertTrue(saved.claimMain(east));
        assertTrue(saved.claimRecord(west, () -> true));
        assertTrue(saved.isDirty());
        assertEquals(Personal.NONE, reopen(saved).personal(UUID.randomUUID()));
    }

    @Test void aVetoedMapDropCanBeRetriedButAReentrantClickCannotDeliverTwice() {
        tree.calibrate(0, true);
        tree.calibrate(1, true);
        var ready = reopen(tree);
        assertFalse(ready.claimRecord(west, () -> false));
        assertFalse(ready.isDirty());
        assertEquals(Personal.NONE, reopen(ready).personal(west));
        assertTrue(ready.claimRecord(west, () -> {
            assertFalse(ready.claimRecord(west, () -> fail("Reentrant delivery")));
            return true;
        }));
        assertTrue(reopen(ready).personal(west).recordClaimed());
    }

    @Test void originLayoutAndLegacyDataCannotBeInterchanged() throws Exception {
        var legacy = new TreeDungeonData();
        legacy.tree(ORIGIN).completeTrial(west);
        legacy.tree(ORIGIN).trySolve(2, 3, 1);
        assertThrows(IllegalArgumentException.class, () -> InverseRainProgress.load(ORIGIN, legacy.save(new CompoundTag(), null)));
        var tag = tree.save(new CompoundTag(), null);
        assertThrows(IllegalArgumentException.class, () -> InverseRainProgress.load(ORIGIN.above(), tag));
        tag.putString("Layout", "v1");
        assertThrows(IllegalArgumentException.class, () -> InverseRainProgress.load(ORIGIN, tag));
        var old = new ForestSitePlan.Placement(ForestSitesTest.manifest().getLast(), ORIGIN);
        assertThrows(IllegalArgumentException.class, () -> InverseRainProgress.open(null, old));
        assertTrue(ForestSitesSyncPayload.of(List.of(old)).inverseRainOrigin().isEmpty());
        try (var reader = new InputStreamReader(getClass().getResourceAsStream(
                "/data/gensokyou/forest_landmarks/inverse_rain_v2/layout.json"), StandardCharsets.UTF_8)) {
            var site = new ForestSitePlan.Placement(ForestSiteManifest.readInverseRain(reader), ORIGIN);
            assertEquals(ORIGIN, ForestSitesSyncPayload.of(List.of(site)).inverseRainOrigin().orElseThrow());
        }
    }

    @Test void fixedSizeSnapshotsExposeOnlyTheRecipientAndIncludeAnExplicitClear() {
        var active = new InverseRainSyncPayload.View(tree.shared(), Personal.NONE, 15, 744, GATES, STATION, 954, Trial.OFF);
        assertThrows(IllegalArgumentException.class, () -> new InverseRainSyncPayload.View(tree.shared(),
                Personal.NONE, 15, 744, GATES, STATION, -1, new Trial(42, 0)));
        var started = new InverseRainSyncPayload(ORIGIN, Optional.of(active));
        assertEquals(started, roundTrip(started));
        blue(tree);
        tree.calibrate(0, true);
        tree.calibrate(1, true);
        tree.completeTrial(west);
        tree.claimRecord(east, () -> true);
        for (var player : List.of(west, east)) {
            var view = new InverseRainSyncPayload.View(tree.shared(), tree.personal(player), 87654, -7246, GATES, STATION, -1,
                    player.equals(west) ? Trial.OFF : new Trial(87777, 2));
            var packet = new InverseRainSyncPayload(ORIGIN, Optional.of(view));
            assertEquals(packet, roundTrip(packet));
            assertEquals(player.equals(west), view.personal().crossed());
            assertEquals(player.equals(east), view.personal().recordClaimed());
        }
        var clear = new InverseRainSyncPayload(ORIGIN, Optional.empty());
        assertEquals(clear, roundTrip(clear));
        assertThrows(IllegalArgumentException.class, () -> new Water(2, 2, 0));
        assertThrows(IllegalArgumentException.class, () -> new InverseRainProgress.Shared(Water.INITIAL, 4, 0, false, false));
        assertThrows(IllegalArgumentException.class, () -> new InverseRainSyncPayload.View(tree.shared(),
                new Personal(false, false, true), 0, 0, GATES, STATION, -1, Trial.OFF));
        assertThrows(IllegalArgumentException.class, () -> new InverseRainSyncPayload.View(tree.shared(),
                Personal.NONE, 0, 0, GATES, STATION, 10, Trial.OFF));
        assertThrows(IllegalArgumentException.class, () -> new InverseRainSyncPayload.View(tree.shared(),
                tree.personal(west), 0, 0, GATES, STATION, -1, new Trial(123, 1)));
    }

    private static InverseRainSyncPayload roundTrip(InverseRainSyncPayload packet) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            InverseRainSyncPayload.STREAM_CODEC.encode(buf, packet);
            assertEquals(packet.view().isPresent() ? 60 : 9, buf.readableBytes());
            var decoded = InverseRainSyncPayload.STREAM_CODEC.decode(buf);
            assertEquals(0, buf.readableBytes());
            return decoded;
        } finally { buf.release(); }
    }
}
