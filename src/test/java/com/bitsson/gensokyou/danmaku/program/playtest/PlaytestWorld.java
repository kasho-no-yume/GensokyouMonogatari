package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.math.Frame;
import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import com.bitsson.gensokyou.danmaku.program.ops.Actions;
import com.bitsson.gensokyou.danmaku.program.server.DecisionProvider;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;

/** Mutable facts sampled only at completed simulation boundaries. */
public final class PlaytestWorld implements DecisionProvider {
    private final Scenario scenario;
    private Body body;
    private List<Body> companions;
    private List<Player> sampled;
    private Actions.Pose boss;

    public PlaytestWorld(Scenario scenario) {
        this.scenario = scenario;
        sample(0, scenario.initial(), scenario.companions().stream().map(Companion::initial).toList());
    }
    public Scenario scenario() { return scenario; }
    public Body body() { return body; }
    public List<Body> companions() { return companions; }
    void sample(long tick, Body value, List<Body> others) {
        body = value;
        companions = List.copyOf(others);
        var players = new ArrayList<Player>();
        players.add(player(0, value));
        for (int i = 0; i < others.size(); i++) players.add(player(i + 1, others.get(i)));
        sampled = List.copyOf(players);
        Vec3 center = scenario.bossPath().position(scenario.boss(), tick);
        Vec3 previous = scenario.bossPath().position(scenario.boss(), Math.max(0, tick - 1));
        boss = new Actions.Pose(new Frame(center, Vec3.X, Vec3.Y, Vec3.Z), center.subtract(previous));
    }
    public Actions.Pose boss() { return boss; }

    @Override public List<Player> players() { return sampled; }
    private Player player(int index, Body body) {
        var profile = scenario.motion();
        return new Player(playerId(index), body.feet(), body.eyes(profile), profile.height(),
                true, false, false, profile.halfWidth());
    }

    @Override public Optional<Actions.Pose> entity(UUID id) {
        return OWNER.equals(id) ? Optional.of(boss) : Optional.empty();
    }

    @Override public boolean loaded(Vec3 point) { return true; }

    @Override public Block block(int x, int y, int z) {
        if (y < scenario.groundTop()) return new Block(true, false, true, 1);
        AABB voxel = new AABB(x, y, z, x + 1, y + 1, z + 1);
        double top = 0;
        for (Box box : scenario.obstacles()) if (box.aabb().intersects(voxel))
            top = Math.max(top, Math.min(1, box.maxY() - y));
        return new Block(true, top == 0, top != 0, top);
    }

    public List<AABB> solids(AABB query) {
        List<AABB> result = new ArrayList<>();
        if (query.minY <= scenario.groundTop())
            result.add(new AABB(query.minX - 1, Math.min(query.minY - 1, scenario.groundTop() - 1),
                    query.minZ - 1, query.maxX + 1, scenario.groundTop(), query.maxZ + 1));
        for (Box box : scenario.obstacles()) if (box.aabb().intersects(query)) result.add(box.aabb());
        return result;
    }

    /** Ground/obstacle contact leaves this first airborne model's calibration domain. */
    public boolean airborne(Body candidate) {
        if (candidate.feet().y() <= scenario.groundTop()) return false;
        return scenario.obstacles().stream().noneMatch(box -> box.aabb().intersects(candidate.box(scenario.motion())));
    }

    public boolean inArena() { return inArena(body); }
    public boolean inArena(Body body) {
        Vec3 center = body.feet().add(Vec3.Y.multiply(scenario.motion().height() / 2));
        return center.subtract(boss.frame().origin()).length() <= PlaytestEvaluation.ARENA_RADIUS;
    }
}
