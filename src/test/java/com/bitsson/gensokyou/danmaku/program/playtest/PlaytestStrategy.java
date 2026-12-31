package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;

/** Input-only planners. This layer receives own facts and explicitly scoped threats, never a program runtime. */
final class PlaytestStrategy {
    static final List<String> ROUTES = List.of("stationary", "straight", "orbit", "vertical", "radial", "boss_back");
    static final List<String> ADAPTIVE = List.of("visible_reactive", "local_2m");
    static final List<String> DIAGNOSTIC = List.of("personal_only");
    static final int CANDIDATES = 125;
    record Config(int version, String kind, double radius, double height, double phase, double heading,
                  int direction, double speed, boolean sprint, double amplitude, int period, int holdTicks) {
        Config {
            if (version != 1 || !ROUTES.contains(kind) && !ADAPTIVE.contains(kind) && !DIAGNOSTIC.contains(kind)) throw new Failure("INVALID_STRATEGY", "known strategy version/kind required");
            for (double value : new double[]{radius, height, phase, heading, speed, amplitude}) finite(value);
            if (radius < 0 || radius > 64 || Math.abs(height) > 128 || Math.abs(phase) > 360 || Math.abs(heading) > 360
                    || Math.abs(direction) != 1 || speed < 0 || speed > 1 || amplitude < 0 || amplitude > 32
                    || period < 0 || period > MAX_RUN_TICKS || holdTicks < 1 || holdTicks > 20
                    || (kind.equals("orbit") || kind.equals("boss_back")) && radius < .5
                    || kind.equals("radial") && amplitude > radius)
                throw new Failure("INVALID_STRATEGY", "strategy parameters exceed the declared bounds");
        }
        static Config defaults(String kind, Scenario scenario) {
            Vec3 delta = scenario.initial().feet().subtract(scenario.boss());
            return new Config(1, kind, Math.max(.5, Math.hypot(delta.x(), delta.z())), delta.y(),
                    Math.toDegrees(Math.atan2(delta.x(), delta.z())), scenario.initial().yaw(), 1, .25, false,
                    kind.equals("radial") ? Math.min(4, Math.hypot(delta.x(), delta.z())) : 4,
                    160, Math.max(4, scenario.evaluation().minimumHoldTicks()));
        }
    }
    record Own(long tick, Body player, Input input, Body initial, Vec3 boss,
               MotionProfile motion, Evaluation evaluation, double groundTop, List<Box> obstacles) {
        Own { obstacles = List.copyOf(obstacles); }
        static Own current(Scenario scenario, PlaytestSession.Observation observation) {
            return current(scenario, observation, scenario.boss());
        }
        static Own current(Scenario scenario, PlaytestSession.Observation observation, Vec3 anchor) {
            return new Own(observation.tick(), observation.player(), observation.input(), scenario.initial(), anchor,
                    scenario.motion(), scenario.evaluation(), scenario.groundTop(), scenario.obstacles());
        }
    }
    record Candidate(int id, Input input, double routeError, double terminalError, double maxLocalDistance,
                     boolean airborne, boolean withinLocal, Double visualMargin, double score, String reason) {}
    record Decision(int version, Config strategy, long observationTick, Input input, int holdTicks,
                    int selected, String scope, String reason, List<Candidate> candidates) {
        Decision { candidates = List.copyOf(candidates); }
    }
    private PlaytestStrategy() {}

    static Config parse(JsonObject object, Scenario scenario) {
        PlaytestJson.fields(object, "version", "kind", "radius", "height", "phase", "heading", "direction", "speed", "sprint", "amplitude", "period", "holdTicks");
        String kind = PlaytestJson.string(object, "kind");
        var defaults = Config.defaults(kind, scenario);
        return new Config(PlaytestJson.integer(object, "version"), kind,
                PlaytestJson.number(object, "radius", defaults.radius()), PlaytestJson.number(object, "height", defaults.height()),
                PlaytestJson.number(object, "phase", defaults.phase()), PlaytestJson.number(object, "heading", defaults.heading()),
                object.has("direction") ? PlaytestJson.integer(object, "direction") : defaults.direction(),
                PlaytestJson.number(object, "speed", defaults.speed()), PlaytestJson.bool(object, "sprint", defaults.sprint()),
                PlaytestJson.number(object, "amplitude", defaults.amplitude()),
                object.has("period") ? PlaytestJson.integer(object, "period") : defaults.period(),
                object.has("holdTicks") ? PlaytestJson.integer(object, "holdTicks") : defaults.holdTicks());
    }

    static Decision decide(Config config, Own own) { return decide(config, own, null); }
    static Decision decide(Config config, Own own, PlaytestPerception.Visible visible) {
        if (DIAGNOSTIC.contains(config.kind())) throw new Failure("ROLE_REQUIRED", "personal-only threats require the diagnostic adapter");
        boolean adaptive = ADAPTIVE.contains(config.kind());
        if (adaptive && (visible == null || visible.current().tick() != own.tick()))
            throw new Failure("PERCEPTION_REQUIRED", "adaptive controller requires the current sampled visible primitives");
        if (!adaptive && visible != null) throw new Failure("INVALID_PERCEPTION", "blind route controller accepts own/declared scene facts only");
        var estimates = adaptive ? PlaytestPerception.estimates(visible) : List.<PlaytestPerception.Estimate>of();
        return plan(config, own, estimates, adaptive ? "SAMPLED_VISUAL_PROXY_LINEAR_HISTORY_V1" : "OWN_STATE_ROUTE_FOLLOWING_V1");
    }
    static Decision personal(Config config, Own own, List<PlaytestPerception.Estimate> estimates) {
        if (!config.kind().equals("personal_only")) throw new Failure("INVALID_STRATEGY", "personal-only diagnostic strategy required");
        return plan(config, own, estimates, "DIAGNOSTIC_REVIEWED_PERSONAL_CURRENT_V1");
    }
    private static Decision plan(Config config, Own own, List<PlaytestPerception.Estimate> estimates, String scope) {
        boolean adaptive = !ROUTES.contains(config.kind());
        if (config.holdTicks() < own.evaluation().minimumHoldTicks() || config.holdTicks() > own.evaluation().maximumHoldTicks())
            throw new Failure("INVALID_STRATEGY", "strategy holdTicks is outside the active evaluation profile");
        int delay = own.evaluation().reactionTicks();
        int horizon = config.holdTicks() + delay;
        Body delayed = own.player();
        double delayedLocal = delayed.feet().subtract(own.initial().feet()).length();
        boolean delayAirborne = true;
        for (int i = 0; i < delay; i++) {
            delayed = PlaytestMotion.advance(delayed, own.input(), own.motion());
            delayedLocal = Math.max(delayedLocal, delayed.feet().subtract(own.initial().feet()).length());
            delayAirborne &= airborne(delayed, own);
        }
        double yaw = config.kind().equals("straight") ? config.heading()
                : Math.toDegrees(Math.atan2(own.player().feet().x() - own.boss().x(), own.boss().z() - own.player().feet().z()));
        if (config.kind().equals("stationary") || config.kind().equals("vertical")) yaw = own.initial().yaw();
        double yawRate = Math.clamp(wrap(yaw - delayed.yaw()) / config.holdTicks(), -18, 18);
        double pitchRate = Math.clamp(-delayed.pitch() / config.holdTicks(), -18, 18);
        var candidates = new ArrayList<Candidate>();
        Candidate best = null;
        for (double forward : new double[]{0, -.5, .5, -1, 1})
            for (double right : new double[]{0, -.5, .5, -1, 1}) for (double up : new double[]{0, -.5, .5, -1, 1}) {
            var input = new Input(forward, right, up, config.sprint(), yawRate, pitchRate);
            Body body = delayed;
            double error = 0, terminal = 0, local = delayedLocal, risk = 0, margin = 1.0E9;
            boolean airborne = delayAirborne;
            // The next observation's reaction window also keeps this input. Include it when braking.
            for (int i = 1; i <= horizon; i++) {
                body = PlaytestMotion.advance(body, input, own.motion());
                terminal = distanceSquared(body.feet(), target(config, own, own.tick() + delay + i));
                error += terminal;
                local = Math.max(local, body.feet().subtract(own.initial().feet()).length());
                if (adaptive) {
                    var measured = PlaytestPerception.risk(body, own.motion(), delay + i, estimates);
                    risk += measured.penalty(); margin = Math.min(margin, measured.margin());
                }
                airborne &= airborne(body, own);
            }
            double outsideLocal = config.kind().equals("local_2m") ? Math.max(0, local - PlaytestEvaluation.LOCAL_RADIUS) : 0;
            double score = (adaptive ? .02 : 1) * (terminal + .05 * error / horizon) + risk
                    + (outsideLocal > 0 ? 1.0E6 + 1.0E4 * outsideLocal * outsideLocal : 0) + (airborne ? 0 : 1.0E12);
            var candidate = new Candidate(candidates.size(), input, error / horizon, terminal, local,
                    airborne, local <= PlaytestEvaluation.LOCAL_RADIUS, estimates.isEmpty() ? null : margin, score,
                    !airborne ? "LEAVES_AIRBORNE_PROFILE" : outsideLocal > 0 ? "PREDICTED_LOCAL_EXIT"
                             : config.kind().equals("personal_only") ? "REVIEWED_PERSONAL_CURRENT_PROXY"
                             : adaptive ? "SAMPLED_VISUAL_PROXY" : "ROUTE_TRACKING");
            candidates.add(candidate);
            if (best == null || preferable(candidate, best, config.kind().equals("local_2m"))) best = candidate;
        }
        return new Decision(1, config, own.tick(), best.input(), config.holdTicks(), best.id(), scope,
                config.kind().equals("personal_only") ? "125 legal candidates; reviewed personal current state; constant-velocity endpoints; visual/body bounding spheres; stable tie-break"
                        : config.kind().equals("local_2m") ? "125 legal candidates; airborne and full-horizon local feasibility before visual risk; linear sampled endpoints; stable tie-break"
                        : adaptive ? "125 legal candidates; own motion prediction; linear sampled endpoints; visual/body bounding spheres; stable tie-break"
                        : "finite legal inputs; exact motion prediction; stable candidate order", candidates);
    }

    private static boolean preferable(Candidate candidate, Candidate best, boolean local) {
        if (candidate.airborne() != best.airborne()) return candidate.airborne();
        if (local && candidate.withinLocal() != best.withinLocal()) return candidate.withinLocal();
        return candidate.score() < best.score() - 1.0E-12;
    }

    private static boolean airborne(Body body, Own own) {
        return body.feet().y() > own.groundTop() && own.obstacles().stream().noneMatch(b -> b.aabb().intersects(body.box(own.motion())));
    }

    /** Desired route only. Actual positions are always produced by PlaytestMotion and the ordinary step protocol. */
    static Vec3 target(Config c, Own own, long tick) {
        double time = tick, phase = Math.toRadians(c.phase());
        return switch (c.kind()) {
            case "stationary", "local_2m", "visible_reactive", "personal_only" -> own.initial().feet();
            case "straight" -> {
                double angle = Math.toRadians(c.heading()), distance = c.direction() * c.speed() * time;
                yield own.initial().feet().add(new Vec3(-Math.sin(angle) * distance, 0, Math.cos(angle) * distance));
            }
            case "vertical" -> own.initial().feet().add(Vec3.Y.multiply(c.period() == 0 ? c.direction() * c.speed() * time
                    : c.direction() * c.amplitude() * (Math.sin(phase + 2 * Math.PI * time / c.period()) - Math.sin(phase))));
            case "radial" -> {
                double radius = c.radius() + c.direction() * c.amplitude() * Math.sin(2 * Math.PI * time / Math.max(1, c.period()));
                yield own.boss().add(new Vec3(Math.sin(phase) * radius, c.height(), Math.cos(phase) * radius));
            }
            case "orbit", "boss_back" -> {
                double advance = c.speed() * time / c.radius();
                if (c.kind().equals("boss_back")) advance = Math.min(advance, positive(c.direction() * (Math.PI - phase)));
                double angle = phase + c.direction() * advance;
                yield own.boss().add(new Vec3(Math.sin(angle) * c.radius(), c.height(), Math.cos(angle) * c.radius()));
            }
            default -> throw new Failure("INVALID_STRATEGY", "unknown route");
        };
    }
    private static double positive(double angle) { return (angle % (2 * Math.PI) + 2 * Math.PI) % (2 * Math.PI); }
    private static double wrap(double angle) { return (angle % 360 + 540) % 360 - 180; }
    static double distanceSquared(Vec3 a, Vec3 b) { Vec3 d = a.subtract(b); return d.dot(d); }
}
