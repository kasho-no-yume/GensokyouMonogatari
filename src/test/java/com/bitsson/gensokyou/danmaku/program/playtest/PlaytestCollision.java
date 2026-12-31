package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.gameplay.ProgramCollisionSweep;
import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import com.bitsson.gensokyou.danmaku.program.network.ReplicaState;
import com.bitsson.gensokyou.danmaku.program.ops.CollisionProfile;
import com.bitsson.gensokyou.danmaku.program.ops.Path;
import com.bitsson.gensokyou.danmaku.program.server.DanmakuWorldRuntime;
import com.bitsson.gensokyou.danmaku.program.server.DecisionProvider;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;

/** Development sink using the production narrow phase, radius policy and sampled-player timing. */
public final class PlaytestCollision implements DanmakuWorldRuntime.CollisionSink {
    public static final double NEAR_MISS_BAND = PlaytestEvaluation.NEAR_MISS_BAND;
    public record Segment(Vec3 from, Vec3 until) {}
    public record Contact(long tick, DanmakuWorldRuntime.MemberId member, String player,
                          String kind, String profile, boolean damaging, boolean hitOpportunity, long episode, boolean continued,
                          double radius, Box targetBox, Vec3 point, List<Segment> segments, List<String> tags) {
        public Contact { segments = List.copyOf(segments); tags = List.copyOf(tags); }
    }
    public record Episode(DanmakuWorldRuntime.MemberId member, String player, long tick, long episode) {}
    public record Beam(DanmakuWorldRuntime.MemberId member, double length) {}
    public record State(long nextEpisode, List<Episode> episodes, List<Beam> beams, List<Contact> contacts) {
        public State { episodes = List.copyOf(episodes); beams = List.copyOf(beams); contacts = List.copyOf(contacts); }
    }
    private final PlaytestWorld world;
    private final Map<DanmakuWorldRuntime.MemberId, Double> beamLengths = new HashMap<>();
    private final Map<DanmakuWorldRuntime.MemberId, Episode> episodes = new HashMap<>();
    private final List<Contact> contacts = new ArrayList<>();
    private final Map<java.util.UUID, PlaytestMargin> margins = new HashMap<>();
    private long nextEpisode = 1;

    public PlaytestCollision(PlaytestWorld world) {
        this.world = world;
        for (var player : world.players()) margins.put(player.uuid(), new PlaytestMargin());
    }

    public void beginTick() { contacts.clear(); margins.values().forEach(PlaytestMargin::clear); }
    public List<Contact> contacts() { return List.copyOf(contacts); }
    PlaytestMargin.Sample margin() { return margin(PLAYER); }
    PlaytestMargin.Sample margin(java.util.UUID player) { return margins.get(player).sample(); }

    public State checkpoint() {
        var order = Comparator.comparing((DanmakuWorldRuntime.MemberId id) -> id.group())
                .thenComparingLong(DanmakuWorldRuntime.MemberId::batch).thenComparingInt(DanmakuWorldRuntime.MemberId::index);
        return new State(nextEpisode, episodes.entrySet().stream().sorted(Map.Entry.comparingByKey(order))
                .map(Map.Entry::getValue).toList(),
                beamLengths.entrySet().stream().sorted(Map.Entry.comparingByKey(order))
                        .map(e -> new Beam(e.getKey(), e.getValue())).toList(), contacts());
    }

    public void restore(State state) {
        if (state.nextEpisode() < 1) throw new Failure("INVALID_CHECKPOINT", "invalid contact episode cursor");
        episodes.clear(); beamLengths.clear(); contacts.clear(); nextEpisode = state.nextEpisode();
        for (var e : state.episodes()) {
            if (e.episode() < 1 || e.episode() >= nextEpisode || world.players().stream().noneMatch(p -> p.uuid().toString().equals(e.player()))
                    || episodes.put(e.member(), e) != null)
                throw new Failure("INVALID_CHECKPOINT", "invalid or repeated episode");
        }
        for (var b : state.beams()) {
            finite(b.length());
            if (b.length() < 0 || beamLengths.put(b.member(), b.length()) != null)
                throw new Failure("INVALID_CHECKPOINT", "invalid or repeated beam");
        }
        contacts.addAll(state.contacts());
    }

    @Override public void collide(DanmakuWorldRuntime runtime, DanmakuWorldRuntime.MemberId id,
                                  Path.State from, Path.State until) {
        var member = runtime.member(id).orElse(null);
        if (member == null || !runtime.damaging(id, runtime.tick())) return;
        var encounter = runtime.encounter(id).orElse(null);
        if (encounter == null || !runtime.active(encounter) || world.entity(encounter.owner()).isEmpty()) return;
        var profile = member.plan().program().collisionProfile();
        boolean laser = profile instanceof CollisionProfile.Laser;
        double radius = member.template().style().hitRadius(profile);
        var start = mc(from.position());
        var end = mc(until.position());
        if (profile instanceof CollisionProfile.Laser beam) {
            var direction = mc(runtime.direction(id, runtime.tick()));
            if (direction.lengthSqr() < 1.0E-12) return;
            end = start.add(direction.normalize().scale(beam.maxLength()));
            if (!beam.piercesBlocks()) {
                AABB query = new AABB(start, end).inflate(1.0E-7);
                var wall = ProgramCollisionSweep.nearest(List.of(new ProgramCollisionSweep.Segment(start, end)),
                        world.solids(query), box -> box, 0, true);
                if (wall.isPresent()) end = wall.orElseThrow().point();
            }
            beamLengths.put(id, start.distanceTo(end));
        }
        var sampled = laser ? java.util.Optional.of(List.of(new ProgramCollisionSweep.Segment(start, end)))
                : ProgramCollisionSweep.sample(t -> mc(runtime.state(id, t).position()), runtime.tick(),
                        runtime.tick() + 1D, start, end);
        if (sampled.isEmpty()) { margins.values().forEach(PlaytestMargin::unresolved); runtime.remove(id, "collision-curve-budget"); return; }
        var segments = sampled.orElseThrow();
        boolean blocked = false;
        if (profile instanceof CollisionProfile.Projectile projectile && !projectile.piercesBlocks()) {
            var clipped = new ArrayList<ProgramCollisionSweep.Segment>();
            for (var segment : segments) {
                var hit = ProgramCollisionSweep.nearest(List.of(segment),
                        world.solids(ProgramCollisionSweep.bounds(List.of(segment), radius)), box -> box, radius, false);
                if (hit.isPresent()) {
                    clipped.add(new ProgramCollisionSweep.Segment(segment.from(), hit.orElseThrow().point()));
                    blocked = true;
                    break;
                }
                clipped.add(segment);
            }
            segments = List.copyOf(clipped);
        }
        // The synthetic roster contains only eligible players, ordered by stable UUID.
        var players = world.players();
        for (var player : players) margins.get(player.uuid()).measure(id, player.uuid().toString(), box(player), radius, laser, segments);
        long age = runtime.tick() - member.plan().birthTick();
        boolean opportunity = !(profile instanceof CollisionProfile.Laser beam)
                || age >= 0 && age % beam.damageIntervalTicks() == 0;
        var hit = ProgramCollisionSweep.nearest(segments, players, PlaytestCollision::box, radius, laser);
        if (hit.isPresent()) {
            var contact = hit.orElseThrow();
            Episode previous = episodes.get(id);
            boolean continued = previous != null && previous.player().equals(contact.target().uuid().toString())
                    && previous.tick() == runtime.tick() - PlaytestEvaluation.EPISODE_GAP;
            long episode = continued ? previous.episode() : nextEpisode++;
            episodes.put(id, new Episode(id, contact.target().uuid().toString(), runtime.tick(), episode));
            contacts.add(new Contact(runtime.tick(), id, contact.target().uuid().toString(), "CONTACT", laser ? "LASER" : "PROJECTILE", true, opportunity,
                    episode, continued, radius, new Box(box(contact.target())), vector(contact.point()),
                    segments.stream().map(s -> new Segment(vector(s.from()), vector(s.until()))).toList(),
                    member.template().tags().stream().sorted().toList()));
            if (!laser) runtime.remove(id, "entity-hit");
        } else {
            var near = ProgramCollisionSweep.nearest(segments, players, PlaytestCollision::box,
                    radius + NEAR_MISS_BAND, laser);
            if (near.isPresent()) {
                var value = near.orElseThrow();
                contacts.add(new Contact(runtime.tick(), id, value.target().uuid().toString(), "NEAR_MISS", laser ? "LASER" : "PROJECTILE", true, false,
                        0, false, radius, new Box(box(value.target())), vector(value.point()),
                        List.of(), member.template().tags().stream().sorted().toList()));
            }
        }
        if (blocked) runtime.remove(id, "block-hit");
    }

    public ReplicaState.Projection project(ReplicaState.Projection projection) {
        var image = projection.image();
        beamLengths.keySet().removeIf(id -> !ReplicaState.hasMember(image, id));
        episodes.keySet().removeIf(id -> !ReplicaState.hasMember(image, id));
        Map<String, Record> entries = new java.util.TreeMap<>(image.entries());
        beamLengths.forEach((id, length) -> entries.put("l/" + ReplicaState.motionKey(id), new ReplicaState.Beam(id, length)));
        return new ReplicaState.Projection(new ReplicaState.Image(image.dimension(), image.tick(), image.revision(), entries),
                projection.descriptions(), projection.definitions());
    }

    static AABB box(DecisionProvider.Player player) {
        Vec3 p = player.feet();
        return new AABB(p.x() - player.halfWidth(), p.y(), p.z() - player.halfWidth(),
                p.x() + player.halfWidth(), p.y() + player.height(), p.z() + player.halfWidth());
    }
    static net.minecraft.world.phys.Vec3 mc(Vec3 p) { return new net.minecraft.world.phys.Vec3(p.x(), p.y(), p.z()); }
    static Vec3 vector(net.minecraft.world.phys.Vec3 p) { return new Vec3(p.x, p.y, p.z); }
}
