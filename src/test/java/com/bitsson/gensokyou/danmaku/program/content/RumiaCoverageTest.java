package com.bitsson.gensokyou.danmaku.program.content;

import com.bitsson.gensokyou.danmaku.program.author.*;
import com.bitsson.gensokyou.danmaku.program.math.*;
import com.bitsson.gensokyou.danmaku.program.ops.*;
import com.bitsson.gensokyou.danmaku.program.server.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Real-runtime geometric & budget probes for Rumia v6. */
class RumiaCoverageTest {
    private static final Set<String> FIELD = Set.of("moonWeb", "birdShell", "borderSphere",
            "innerMoon", "midMoon", "outerMoon", "starRing");
    private static final int[] PEAK = {0, 52, 900, 1470, 790, 1004};
    private static final UUID OWNER = new UUID(0, 1);

    private static class World implements DecisionProvider {
        Vec3 point;
        World(Vec3 point) { this.point = point; }
        public List<Player> players() {
            return List.of(new Player(new UUID(0, 2), point, point, 1.8, true, false, false, .3));
        }
        public Optional<Actions.Pose> entity(UUID id) {
            return id.equals(OWNER) ? Optional.of(new Actions.Pose(Frame.IDENTITY, Vec3.ZERO)) : Optional.empty();
        }
        public boolean loaded(Vec3 p) { return true; }
        public Block block(int x, int y, int z) { return new Block(true, true, false, 0); }
    }

    private static double segmentDistance(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 d = b.subtract(a);
        double length = d.dot(d);
        double u = length == 0 ? 0 : Math.max(0, Math.min(1, p.subtract(a).dot(d) / length));
        return p.subtract(a.add(d.multiply(u))).length();
    }

    private record Probe(int fieldTicks, int personalTicks, int peak, int nearPeak) {}

    private Probe runCard(int card, java.util.function.IntFunction<Vec3> route, int until) {
        var world = new World(route.apply(0));
        var runtime = new DanmakuWorldRuntime("test:rumia-v6",
                new DanmakuWorldRuntime.Limits(8192, 512, 512, 512, 40000), world);
        var session = new ProgramSession(runtime, StandardProgramOperations.execution());
        var controller = new BossProgramController(session, OWNER);
        controller.card(RumiaPrograms.deck().card(card).program(), 0);
        int fieldTicks = 0, personalTicks = 0, peakAlive = 0, nearPeak = 0;
        for (int t = 0; t <= until; t++) {
            world.point = route.apply(t);
            session.advance(t, 40000);
            for (var event : runtime.drainEvents()) {
                assertFalse(event.kind().name().contains("REJECT"), card + ": " + event.reason());
            }
            boolean field = false, personal = false;
            int near = 0;
            for (var group : runtime.checkpoint().groups()) {
                for (var member : group.members()) {
                    if (!runtime.damaging(member.id(), t)) continue;
                    Vec3 a = runtime.state(member.id(), t).position();
                    var profile = member.plan().program().collisionProfile();
                    if (!(profile instanceof CollisionProfile.Laser) && a.subtract(world.point).length() > 8) continue;
                    Vec3 b = profile instanceof CollisionProfile.Laser laser
                            ? a.add(runtime.direction(member.id(), t).multiply(laser.maxLength()))
                            : runtime.state(member.id(), t + 1).position();
                    double distance = segmentDistance(world.point, a, b);
                    if (distance < 6) near++;
                    if (distance <= member.template().style().hitRadius(profile) + .3) {
                        if (Collections.disjoint(FIELD, member.template().tags())) personal = true;
                        else field = true;
                    }
                }
            }
            if (field) fieldTicks++;
            if (personal) personalTicks++;
            peakAlive = Math.max(peakAlive, runtime.liveMembers());
            nearPeak = Math.max(nearPeak, near);
        }
        controller.close();
        var result = new Probe(fieldTicks, personalTicks, peakAlive, nearPeak);
        System.out.println("card=" + card + " start=" + route.apply(0) + " " + result);
        return result;
    }

    @Test
    void stationaryPlayerIsThreatenedWithinTwoCycleBudget() {
        for (int card = 1; card <= 5; card++) {
            var res = runCard(card, t -> new Vec3(0, 0, 14), RumiaPrograms.deck().card(card).cycleTicks() * 2);
            assertTrue(res.peak > 0 && res.peak <= PEAK[card] && res.nearPeak <= 160, card + ": " + res);
            assertTrue(res.personalTicks > 0, "no aimed pressure: " + card);
        }
    }

    @Test
    void outerOrbitNeedsMoreThanIgnoringTheField() {
        var misses = new ArrayList<String>();
        for (int card = 1; card <= 5; card++) {
            for (int sign : new int[]{-1, 1}) {
                var res = runCard(card, t -> {
                    double angle = sign * (.7 + t * .035);
                    return new Vec3(30 * Math.sin(angle), 0, 30 * Math.cos(angle));
                }, RumiaPrograms.deck().card(card).cycleTicks() * 2);
                if (res.fieldTicks == 0) misses.add(card + ":" + sign);
            }
        }
        assertTrue(misses.isEmpty(), "unopposed orbits: " + misses);
    }

    @Test
    void card4PublicShellsDoNotDuplicateForFivePlayers() {
        var world = new World(new Vec3(0, 0, 18)) {
            @Override
            public List<Player> players() {
                List<Player> result = new ArrayList<>();
                for (int i = 0; i < 5; i++) {
                    Vec3 p = new Vec3(18 * Math.cos(i * Math.PI * 2 / 5), 2,
                            18 * Math.sin(i * Math.PI * 2 / 5));
                    result.add(new Player(new UUID(0, 2 + i), p, p, 1.8, true, false, false, .3));
                }
                return result;
            }
        };
        var runtime = new DanmakuWorldRuntime("test:rumia-v4-mp",
                new DanmakuWorldRuntime.Limits(8192, 512, 512, 512, 40000), world);
        var session = new ProgramSession(runtime, StandardProgramOperations.execution());
        var controller = new BossProgramController(session, OWNER);
        controller.card(RumiaPrograms.deck().card(4).program(), 0);
        for (int t = 0; t <= 40; t++) {
            session.advance(t, 40000);
            for (var e : runtime.drainEvents()) {
                assertFalse(e.kind().name().contains("REJECT"), e.reason());
            }
        }
        int shells = 0;
        int seeds = 0;
        for (var g : session.checkpoint().runtime().groups()) {
            for (var m : g.members()) {
                if (m.template().tags().contains("innerMoon") || m.template().tags().contains("midMoon") || m.template().tags().contains("outerMoon")) shells++;
                if (m.template().tags().contains("seed")) seeds++;
            }
        }
        assertEquals(140 + 234 + 352, shells, "three public shells must stay shared across 5 players");
        assertEquals(15, seeds, "five players x 3 eclipse seeds");
        controller.close();
    }
}
