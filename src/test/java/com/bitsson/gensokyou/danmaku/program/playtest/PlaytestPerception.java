package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;

/** Sampled visible geometry only. Linear history estimates are controller hypotheses, not authority futures. */
final class PlaytestPerception {
    static final int MAX_PRIMITIVES = 128;
    static final String VISIBILITY = "GPU_NEAREST_FRAGMENT_PROXY_V1";
    record Primitive(String token, String kind, Vec3 position, double visualHalf, Vec3 direction, double beamLength) {
        Primitive {
            if (token == null || token.length() > 128 || !List.of("body", "beam", "warning", "beam-warning").contains(kind))
                throw new Failure("INVALID_PERCEPTION", "bounded visible primitive identity required");
            finite(visualHalf); finite(beamLength);
            if (visualHalf < 0 || visualHalf > 128 || beamLength < 0 || beamLength > 1024
                    || position.length() > 200000 || direction.length() > 2)
                throw new Failure("INVALID_PERCEPTION", "visible primitive exceeds geometry bounds");
        }
        Vec3 end() { return direction.length() < 1.0E-9 ? position : position.add(direction.multiply(beamLength / direction.length())); }
    }
    record Sample(long tick, String frameId, List<Primitive> primitives) {
        Sample {
            if (tick < 0 || tick > MAX_RUN_TICKS) throw new Failure("INVALID_PERCEPTION", "bounded sampled tick required");
            identifier(frameId); primitives = List.copyOf(primitives);
            if (primitives.size() > MAX_PRIMITIVES) throw new Failure("CONTROLLER_OBSERVATION_BUDGET", "reference controller supports at most 128 visible primitives per sample");
            var tokens = new HashSet<String>();
            for (var primitive : primitives) if (!primitive.token().isEmpty() && !tokens.add(primitive.token()))
                throw new Failure("INVALID_PERCEPTION", "visible sample contains duplicate nonempty tokens");
        }
    }
    record Visible(int version, String visibility, Sample current, Sample previous) {
        Visible {
            if (version != 1 || !VISIBILITY.equals(visibility) || current == null
                    || previous != null && (previous.tick() >= current.tick() || current.tick() - previous.tick() > MAX_STEP_TICKS * 8L))
                throw new Failure("INVALID_PERCEPTION", "current and bounded earlier captured samples required");
        }
    }
    record Estimate(Primitive primitive, Vec3 velocity, Vec3 endVelocity, boolean historyMatched) {}
    record Risk(double margin, double penalty) {}
    private PlaytestPerception() {}

    static Visible parse(JsonObject object) {
        PlaytestJson.fields(object, "version", "visibility", "current", "previous");
        return new Visible(PlaytestJson.integer(object, "version"), PlaytestJson.string(object, "visibility"),
                sample(PlaytestJson.child(object, "current")), object.has("previous") && !object.get("previous").isJsonNull()
                ? sample(PlaytestJson.child(object, "previous")) : null);
    }
    private static Sample sample(JsonObject object) {
        PlaytestJson.fields(object, "tick", "frameId", "primitives");
        if (!object.has("primitives") || !object.get("primitives").isJsonArray()) throw new Failure("INVALID_PERCEPTION", "visible primitives array required");
        var values = object.getAsJsonArray("primitives");
        if (values.size() > MAX_PRIMITIVES) throw new Failure("CONTROLLER_OBSERVATION_BUDGET", "reference controller supports at most 128 visible primitives per sample");
        var primitives = new ArrayList<Primitive>();
        for (JsonElement value : values) {
            if (!value.isJsonObject()) throw new Failure("INVALID_PERCEPTION", "visible primitive object required");
            var p = value.getAsJsonObject();
            PlaytestJson.fields(p, "token", "kind", "position", "visualHalf", "direction", "beamLength");
            primitives.add(new Primitive(PlaytestJson.string(p, "token"), PlaytestJson.string(p, "kind"), vector(p.get("position")),
                    PlaytestJson.number(p, "visualHalf", .5), p.has("direction") ? vector(p.get("direction")) : Vec3.ZERO,
                    PlaytestJson.number(p, "beamLength", 0)));
        }
        return new Sample(PlaytestJson.whole(object, "tick"), PlaytestJson.string(object, "frameId"), primitives);
    }
    private static Vec3 vector(JsonElement value) {
        if (value == null || !value.isJsonArray() || value.getAsJsonArray().size() != 3)
            throw new Failure("INVALID_PERCEPTION", "three finite coordinates required");
        var a = value.getAsJsonArray();
        for (var element : a) if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber())
            throw new Failure("INVALID_PERCEPTION", "numeric visible coordinates required");
        for (var element : a) finite(element.getAsDouble());
        return new Vec3(a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble());
    }
    static List<Estimate> estimates(Visible visible) {
        var previous = new HashMap<String, Primitive>();
        if (visible.previous() != null) for (var primitive : visible.previous().primitives())
            if (!primitive.token().isEmpty()) previous.put(primitive.token(), primitive);
        var estimates = new ArrayList<Estimate>();
        for (var current : visible.current().primitives()) {
            var before = previous.get(current.token());
            boolean matched = before != null && before.kind().equals(current.kind());
            double dt = matched ? visible.current().tick() - visible.previous().tick() : 1;
            estimates.add(new Estimate(current, matched ? current.position().subtract(before.position()).multiply(1 / dt) : Vec3.ZERO,
                    matched ? current.end().subtract(before.end()).multiply(1 / dt) : Vec3.ZERO, matched));
        }
        return List.copyOf(estimates);
    }
    static Risk risk(Body player, MotionProfile motion, int futureTicks, List<Estimate> estimates) {
        var center = player.feet().add(Vec3.Y.multiply(motion.height() / 2));
        double bodyRadius = Math.sqrt(2 * motion.halfWidth() * motion.halfWidth() + motion.height() * motion.height() / 4);
        double margin = 1.0E9;
        for (var estimate : estimates) {
            var p = estimate.primitive();
            Vec3 from = p.position().add(estimate.velocity().multiply(futureTicks));
            Vec3 until = p.end().add(estimate.endVelocity().multiply(futureTicks));
            Vec3 segment = until.subtract(from);
            double lengthSquared = segment.dot(segment);
            double weight = lengthSquared < 1.0E-12 ? 0 : Math.clamp(center.subtract(from).dot(segment) / lengthSquared, 0, 1);
            double distance = center.subtract(from.add(segment.multiply(weight))).length() - bodyRadius - p.visualHalf();
            margin = Math.min(margin, distance);
        }
        double near = Math.max(0, .75 - margin);
        return new Risk(margin, (margin <= 0 ? 1.0E8 : 0) + 1.0E4 * near * near);
    }
}
