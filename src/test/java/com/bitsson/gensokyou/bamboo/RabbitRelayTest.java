package com.bitsson.gensokyou.bamboo;

import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.bamboo.BambooExitRoute;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan;
import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Cell;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class RabbitRelayTest {
    private static final BambooPlan CUT = new BambooPlan(1, List.of(), List.of(
            new BambooPlan.Swap(BambooPlan.Axis.X, new Cell(1, 0), new Cell(65, 32), 1)), false);
    private static final BambooExitRoute ROUTE = new BambooExitRoute(new GensokyoLayout(424242),
            new BambooPlan(1, List.of(), List.of(), false));

    private static final class Field implements RabbitTrail.Ground, RabbitView.Sight {
        final Set<BlockPos> blocked = new HashSet<>();
        boolean ready = true, woods = true;
        @Override public BlockPos landing(BlockPos p) { return blocked.contains(p) ? null : p; }
        @Override public boolean ready(int face) { return ready; }
        @Override public boolean inGrove(BlockPos p) { return woods; }
        @Override public boolean clear(Vec3 start, Vec3 end) { return true; }
        @Override public boolean covered(Vec3 eye, Vec3 center) { return false; }
    }

    private static RabbitView view(Field field, BambooPlan plan, Vec3 eye, double dx, double dz) {
        var camera = new Matrix4f().lookAt(0, 0, 0, (float) dx, -.12f, (float) dz, 0, 1, 0);
        var frustum = new Frustum(camera, new Matrix4f().perspective((float) Math.toRadians(70), 16f / 9, .05f, 128));
        return new RabbitView(plan, eye, new Vector3f((float) dx, 0, (float) dz), frustum,
                plan == null ? List.of() : FoldSight.layers(plan, eye.x, eye.z, 28), 32, field);
    }

    @Test void remoteImageCountsAndPhysicalNeighbourIsHidden() {
        var field = new Field();
        var view = view(field, CUT, new Vec3(12, 81.62, 8), 1, 0);
        var remote = new Vec3(1045, 80, 520);
        assertFalse(view.blind(remote));
        assertTrue(view.seen(remote));
        assertFalse(view.seen(new Vec3(21, 80, 8)));
        assertTrue(view.blind(new Vec3(6, 80, 8)));
        assertFalse(view.blind(new Vec3(16, 80, 13)), "a sliver of the body is in frame");
    }

    @Test void orbitingCameraNeverReplacesAnOnScreenRunner() {
        var viewer = new BlockPos(2104, 80, 2600);
        var field = new Field();
        var relay = new RabbitRelay(ROUTE, null, field, new SplittableRandom(19));
        int births = 0, departures = 0;
        for (int tick = 0; tick < 440; tick++) {
            double yaw = tick * .1;
            double dx = Math.cos(yaw), dz = Math.sin(yaw);
            var eye = Vec3.atBottomCenterOf(viewer).add(-4 * dx, 2, -4 * dz);
            var view = view(field, null, eye, dx, dz);
            relay.tick();
            var previous = List.copyOf(relay.runners);
            relay.observe(viewer, view, .2f);
            for (var r : relay.runners) if (!previous.contains(r)) {
                assertTrue(view.blind(r.position(.2f)));
                births++;
            }
            for (var r : previous) if (!relay.runners.contains(r)) {
                assertTrue(view.blind(r.position(.2f)));
                departures++;
            }
        }
        assertTrue(births > 2 && departures > 1);
    }

    @Test void jumpsAroundTrunksAndWaitsAtAColdFold() {
        var field = new Field();
        var start = new BlockPos(9, 80, 8);
        for (int z = 4; z <= 10; z++) field.blocked.add(new BlockPos(12, 80, z));
        var east = new BambooExitRoute.Step(BambooPlan.Axis.X, 1, 2);
        var trail = RabbitTrail.leg(CUT, field, start, east, 8);
        var jump = trail.getLast();
        assertTrue(trail.stream().allMatch(h -> h.clear(field)));
        assertEquals(1040, jump.to().getX());
        assertEquals(15.99, jump.sample(.79).x, 1e-6);
        assertEquals(1040.01, jump.sample(.81).x, 1e-6);
        assertEquals(512, jump.sample(.81).z - jump.sample(.79).z, 1e-6);
        var back = RabbitTrail.leg(CUT, field, jump.to(), new BambooExitRoute.Step(BambooPlan.Axis.X, -1, 1), 8).getFirst();
        for (int i = 0; i <= 100; i++) {
            double t = i / 100.0;
            assertEquals(0, jump.sample(t).distanceTo(back.sample(1 - t)), 1e-6);
        }
        field.ready = false;
        assertFalse(jump.clear(field));
        assertTrue(RabbitTrail.leg(CUT, field, jump.from(), east, 8).isEmpty());
        field.blocked.add(trail.getFirst().to());
        assertFalse(trail.getFirst().clear(field));
    }

    @Test void theFirstDryCellAcrossACutCanBeADeadEnd() {
        var field = new Field();
        field.blocked.add(new BlockPos(1040, 80, 519));
        field.blocked.add(new BlockPos(1040, 80, 521));
        field.blocked.add(new BlockPos(1041, 80, 520));
        var trail = RabbitTrail.leg(CUT, field, new BlockPos(15, 80, 8), new BambooExitRoute.Step(BambooPlan.Axis.X, 1, 2), 8);
        assertEquals(1040, trail.getLast().to().getX());
        assertNotEquals(520, trail.getLast().to().getZ());
    }

    @Test void aWalkingViewerCanPickUpTheTrailAtTheGateAndKeepFollowing() {
        var field = new Field();
        var relay = new RabbitRelay(ROUTE, null, field, new SplittableRandom(208));
        var seen = new HashSet<RabbitRelay.Runner>();
        var feet = new Vec3(1650.5, 81, 2520.5);
        int first = -1, last = 0, worst = 0;
        for (int tick = 1; tick <= 560; tick++) {
            var viewer = BlockPos.containing(feet);
            var step = ROUTE.step(viewer.getX(), viewer.getZ());
            var view = view(field, null, feet.add(0, 1.62, 0), step.dx(), step.dz());
            relay.tick();
            relay.observe(viewer, view, .5f);
            for (var runner : relay.runners) {
                if (!view.seen(runner.position(.5f))) continue;
                if (first == -1) first = tick;
                seen.add(runner);
                last = tick;
            }
            feet = feet.add(.215 * step.dx(), 0, .215 * step.dz());
            worst = Math.max(worst, tick - last);
        }
        assertTrue(first > 0 && first < 80 && seen.size() >= 3 && worst <= 80,
                "first " + first + " seen " + seen.size() + " longest gap " + worst);
    }

    @Test void visibleRelaysFromAllHeadingsIncludingLookingBackIntoTheForest() {
        var viewer = new BlockPos(2104, 80, 2600);
        var field = new Field();
        var direction = ROUTE.step(viewer.getX(), viewer.getZ());
        var eye = Vec3.atBottomCenterOf(viewer).add(0, 1.62, 0);
        var failures = new ArrayList<String>();
        for (int i = 0; i < 8; i++) {
            double angle = i * Math.PI / 4;
            var view = view(field, null, eye, Math.cos(angle), Math.sin(angle));
            var relay = new RabbitRelay(ROUTE, null, field, new SplittableRandom(71 + i));
            var appeared = new HashSet<RabbitRelay.Runner>();
            var seen = new HashSet<RabbitRelay.Runner>();
            int last = 0, worst = 0;
            for (int tick = 1; tick <= 300; tick++) {
                relay.tick();
                relay.observe(viewer, view, .5f);
                assertTrue(relay.runners.size() <= 4);
                for (var r : relay.runners) {
                    var pos = r.position(.5f);
                    if (appeared.add(r)) assertTrue(view.blind(pos));
                    if (view.seen(pos)) { seen.add(r); last = tick; }
                }
                worst = Math.max(worst, tick - last);
            }
            if (seen.size() < 2 || worst > 80) failures.add("heading " + i + " route " + direction + " sightings " + seen.size() + " longest wait " + worst);
            field.woods = false;
            var away = view(field, null, eye.add(100, 0, 0), 1, 0);
            for (int tick = 0; tick < 200; tick++) {
                relay.tick();
                relay.observe(viewer.offset(100, 0, 0), away, .5f);
            }
            assertTrue(relay.runners.isEmpty());
            field.woods = true;
        }
        assertTrue(failures.isEmpty(), failures.toString());
    }
}
