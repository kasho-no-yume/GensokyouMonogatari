package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.content.BossProgramCards;
import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Versioned development contracts. A motion profile is experimental until measured in game. */
public final class PlaytestTypes {
    public static final int VERSION = 1;
    public static final String RUNTIME_VERSION = "playtest-runtime-1";
    public static final String DIMENSION = "playtest:arena";
    public static final UUID OWNER = new UUID(0x504c4159, 1);
    public static final UUID PLAYER = new UUID(0x504c4159, 2);
    public static final int MAX_STEP_TICKS = 40;
    public static final int MAX_RUN_TICKS = 12000;
    public static final int MAX_REQUESTS = 512;
    public static final int MAX_HUMAN_REQUESTS = MAX_RUN_TICKS;
    public static final int MAX_EVENTS = 200000;

    private PlaytestTypes() {}

    public enum Role { PLAYER_VIEW, VISIBLE_ASSIST, DIAGNOSTIC }
    public enum Controller { AI, HUMAN, PAUSED }
    public enum Status { ACTIVE, PAUSED, CLOSED, INCOMPLETE, INVALID, FIRST_CONTACT }
    public enum EndPolicy { CONTINUE, FIRST_CONTACT }

    public static UUID playerId(int index) {
        if (index < 0 || index >= 5) throw new Failure("INVALID_SCENARIO", "invalid player index");
        return new UUID(PLAYER.getMostSignificantBits(), PLAYER.getLeastSignificantBits() + index);
    }

    /** Scripts decide only at joint observations. JOINT consumes an explicit input from the same writer. */
    public enum Script { HOLD, STRAFE_V1, VERTICAL_V1, JOINT }
    public record Companion(Body initial, Script script) {
        public Companion { Objects.requireNonNull(initial); Objects.requireNonNull(script); }
    }

    /** Synthetic world facts, sampled by absolute simulation time, independent of BossSteering. */
    public enum BossPath {
        STATIONARY, SWAY_160_V1;

        public Vec3 position(Vec3 origin, long tick) {
            if (this == STATIONARY) return origin;
            int phase = Math.floorMod(tick, 160);
            int offset = phase <= 40 ? phase : phase <= 120 ? 80 - phase : phase - 160;
            return origin.add(Vec3.X.multiply(offset * .15));
        }
    }

    public record Input(double forward, double right, double up, boolean sprint,
                        double yawRate, double pitchRate) {
        public static final Input NEUTRAL = new Input(0, 0, 0, false, 0, 0);
        public Input {
            axis(forward); axis(right); axis(up);
            finite(yawRate); finite(pitchRate);
            if (Math.abs(yawRate) > 18 || Math.abs(pitchRate) > 18)
                throw new Failure("INVALID_INPUT", "turn rate must be within 18 degrees/tick");
            // JSON and Vec3 use one semantic zero; keep direct Java reference inputs identical after replay.
            forward = forward == 0 ? 0 : forward; right = right == 0 ? 0 : right; up = up == 0 ? 0 : up;
            yawRate = yawRate == 0 ? 0 : yawRate; pitchRate = pitchRate == 0 ? 0 : pitchRate;
        }
    }

    public record Evaluation(String id, int reactionTicks, int minimumHoldTicks, int maximumHoldTicks) {
        public Evaluation {
            if (id == null || id.isBlank() || reactionTicks < 0 || reactionTicks > 6
                    || minimumHoldTicks < 1 || maximumHoldTicks < minimumHoldTicks || maximumHoldTicks > 20)
                throw new Failure("INVALID_PROFILE", "invalid evaluation profile");
        }
        public static Evaluation named(String id) {
            return switch (id) {
                case "restricted-v1" -> new Evaluation(id, 4, 4, 20);
                case "restricted-latency2-v1" -> new Evaluation(id, 2, 4, 20);
                case "restricted-latency6-v1" -> new Evaluation(id, 6, 4, 20);
                case "diagnostic-v1" -> new Evaluation(id, 0, 1, 20);
                case "human-realtime-v1" -> new Evaluation(id, 0, 1, 1);
                default -> throw new Failure("INVALID_PROFILE", "unknown evaluation profile");
            };
        }
        public int minimumDecisionTicks() { return id.startsWith("restricted") ? 4 : 1; }
    }

    public record MotionProfile(String id, boolean inertia, String calibration,
                                float flyingSpeed, float inputScale, float horizontalDrag,
                                double verticalDrag, double halfWidth, double height, double eyeHeight) {
        public MotionProfile {
            Objects.requireNonNull(id); Objects.requireNonNull(calibration);
            finite(flyingSpeed); finite(inputScale); finite(horizontalDrag); finite(verticalDrag);
            finite(halfWidth); finite(height); finite(eyeHeight);
            if (!calibration.equals("EXPERIMENTAL") && !calibration.equals("CALIBRATED_OPEN_AIR_V1"))
                throw new Failure("INVALID_PROFILE", "unknown calibration status");
            if (flyingSpeed <= 0 || inputScale <= 0 || horizontalDrag <= 0 || horizontalDrag >= 1
                    || verticalDrag <= 0 || verticalDrag >= 1 || halfWidth <= 0 || height <= 0
                    || eyeHeight <= 0 || eyeHeight > height)
                throw new Failure("INVALID_PROFILE", "invalid motion parameters");
        }
        public static MotionProfile airborne(boolean inertia) {
            var experimental = new MotionProfile("mc1211-air-v1-inertia-" + inertia, inertia, "EXPERIMENTAL",
                    .05F, .98F, .91F, .6, .3, 1.8, 1.62);
            String status = PlaytestCalibrationEvidence.status(experimental);
            return new MotionProfile(experimental.id(), inertia, status, experimental.flyingSpeed(), experimental.inputScale(),
                    experimental.horizontalDrag(), experimental.verticalDrag(), experimental.halfWidth(), experimental.height(), experimental.eyeHeight());
        }
    }

    public record Body(Vec3 feet, Vec3 velocity, double yaw, double pitch, boolean sprinting) {
        public Body(Vec3 feet, Vec3 velocity, double yaw, double pitch) { this(feet, velocity, yaw, pitch, false); }
        public Body {
            Objects.requireNonNull(feet); Objects.requireNonNull(velocity);
            finite(yaw); finite(pitch);
            if (Math.abs(pitch) > 90) throw new Failure("INVALID_INPUT", "pitch outside -90..90");
        }
        public Vec3 eyes(MotionProfile profile) { return feet.add(Vec3.Y.multiply(profile.eyeHeight())); }
        public AABB box(MotionProfile profile) {
            return new AABB(feet.x() - profile.halfWidth(), feet.y(), feet.z() - profile.halfWidth(),
                    feet.x() + profile.halfWidth(), feet.y() + profile.height(), feet.z() + profile.halfWidth());
        }
    }

    public record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        public Box {
            for (double value : new double[]{minX, minY, minZ, maxX, maxY, maxZ}) finite(value);
            if (minX >= maxX || minY >= maxY || minZ >= maxZ)
                throw new Failure("INVALID_SCENARIO", "box must have positive volume");
        }
        public Box(AABB box) { this(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ); }
        public AABB aabb() { return new AABB(minX, minY, minZ, maxX, maxY, maxZ); }
    }

    public record Scenario(int version, String owner, int card, Body initial, Vec3 boss,
                           double groundTop, MotionProfile motion, Evaluation evaluation,
                           Role role, EndPolicy endPolicy, int maxTicks, List<Box> obstacles, BossPath bossPath,
                           List<Companion> companions) {
        public Scenario(int version, String owner, int card, Body initial, Vec3 boss, double groundTop,
                        MotionProfile motion, Evaluation evaluation, Role role, EndPolicy endPolicy, int maxTicks, List<Box> obstacles) {
            this(version, owner, card, initial, boss, groundTop, motion, evaluation, role, endPolicy, maxTicks, obstacles, BossPath.STATIONARY, List.of());
        }
        public Scenario {
            if (bossPath == null) bossPath = BossPath.STATIONARY; // legacy read-only manifests
            companions = companions == null ? List.of() : List.copyOf(companions);
            if (!List.of(0, 1, 4).contains(companions.size()))
                throw new Failure("INVALID_SCENARIO", "synthetic runs require 1, 2 or 5 players");
            if (version != VERSION) throw new Failure("UNSUPPORTED_VERSION", "scenario version must be 1");
            if (owner == null || !owner.matches("[a-z0-9_]+") || card < 1)
                throw new Failure("INVALID_SCENARIO", "invalid card identity");
            Objects.requireNonNull(initial); Objects.requireNonNull(boss); Objects.requireNonNull(motion);
            Objects.requireNonNull(evaluation); Objects.requireNonNull(role); Objects.requireNonNull(endPolicy);
            finite(groundTop);
            if (groundTop != Math.floor(groundTop) || maxTicks < 1 || maxTicks > MAX_RUN_TICKS)
                throw new Failure("INVALID_SCENARIO", "integer floor and maxTicks within 1..12000 required");
            obstacles = List.copyOf(obstacles);
            if (obstacles.size() > 64) throw new Failure("INVALID_SCENARIO", "at most 64 obstacle boxes");
            validatePoint(boss);
            validatePlayer(initial, groundTop, motion, obstacles);
            for (var companion : companions) validatePlayer(companion.initial(), groundTop, motion, obstacles);
        }
        private static void validatePoint(Vec3 point) {
            if (Math.abs(point.x()) > 100000 || Math.abs(point.y()) > 100000 || Math.abs(point.z()) > 100000)
                throw new Failure("INVALID_SCENARIO", "scene coordinates exceed development bounds");
        }
        private static void validatePlayer(Body initial, double groundTop, MotionProfile motion, List<Box> obstacles) {
            validatePoint(initial.feet());
            if (initial.velocity().length() > 2)
                throw new Failure("INVALID_SCENARIO", "initial velocity exceeds development bounds");
            if (initial.feet().y() <= groundTop)
                throw new Failure("OUTSIDE_MOTION_PROFILE", "airborne scene must start above the floor");
            for (Box box : obstacles) if (box.aabb().intersects(initial.box(motion)))
                throw new Failure("INVALID_SCENARIO", "player starts inside an obstacle");
        }
        public static Scenario standard(String owner, int card) {
            return new Scenario(VERSION, owner, card,
                    new Body(new Vec3(0, 80, 14), Vec3.ZERO, 180, 0), new Vec3(0, 80, 0), 64,
                    MotionProfile.airborne(true), Evaluation.named("restricted-v1"),
                    Role.DIAGNOSTIC, EndPolicy.CONTINUE, MAX_RUN_TICKS, List.of());
        }
        public BossProgramCards.Card formalCard() {
            var deck = BossProgramCards.forOwner(owner)
                    .orElseThrow(() -> new Failure("UNKNOWN_CARD", "owner is not registered"));
            if (card > deck.cards().size()) throw new Failure("UNKNOWN_CARD", "card is not registered");
            return deck.card(card);
        }
    }

    public record Step(String requestId, String observationId, long expectedTick, long controlEpoch,
                       Input input, int holdTicks, Controller controller, String frameId, List<Input> companionInputs) {
        public Step(String requestId, String observationId, long expectedTick, long controlEpoch,
                    Input input, int holdTicks, Controller controller, String frameId) {
            this(requestId, observationId, expectedTick, controlEpoch, input, holdTicks, controller, frameId, List.of());
        }
        public Step(String requestId, String observationId, long expectedTick, long controlEpoch, Input input, int holdTicks) {
            this(requestId, observationId, expectedTick, controlEpoch, input, holdTicks, Controller.AI, "");
        }
        public Step {
            companionInputs = companionInputs == null ? List.of() : List.copyOf(companionInputs);
            if (companionInputs.size() > 4) throw new Failure("INVALID_ACTION", "at most four joint inputs");
            identifier(requestId); identifier(observationId); Objects.requireNonNull(input);
            Objects.requireNonNull(controller); Objects.requireNonNull(frameId);
            if (controller == Controller.PAUSED) throw new Failure("INVALID_ACTION", "paused controller cannot step");
            if (!frameId.isEmpty()) identifier(frameId);
            if (expectedTick < 0 || controlEpoch < 1 || holdTicks < 1 || holdTicks > 20)
                throw new Failure("INVALID_ACTION", "invalid tick, epoch or hold duration");
        }
    }

    /** Confirmation of an explicitly rendered and captured first-person frame, never an rAF timestamp. */
    public record Frame(String frameId, String observationId, long expectedTick, long controlEpoch,
                        long projectionRevision, int width, int height, double fov, String captureHash, String kind) {
        public Frame(String frameId, String observationId, long expectedTick, long controlEpoch,
                     long projectionRevision, int width, int height, double fov, String captureHash) {
            this(frameId, observationId, expectedTick, controlEpoch, projectionRevision, width, height, fov, captureHash, "CAPTURED_PNG");
        }
        public Frame {
            identifier(frameId); identifier(observationId); finite(fov);
            if (expectedTick < 0 || controlEpoch < 1 || projectionRevision < 0 || width < 1 || height < 1
                    || width > 3840 || height > 2160 || fov != 70 || captureHash == null || kind == null
                    || !(kind.equals("CAPTURED_PNG") && captureHash.matches("[a-f0-9]{64}")
                    || kind.equals("RENDERED_HUMAN") && captureHash.isEmpty()))
                throw new Failure("INVALID_FRAME", "bounded viewport, FOV 70 and captured PNG hash required");
        }
    }

    public static final class Failure extends IllegalArgumentException {
        private final String code;
        public Failure(String code, String message) { super(message); this.code = code; }
        public String code() { return code; }
    }

    public static void identifier(String value) {
        if (value == null || !value.matches("[A-Za-z0-9_.:@-]{1,128}"))
            throw new Failure("INVALID_ACTION", "bounded identifier required");
    }
    public static void finite(double value) {
        if (!Double.isFinite(value)) throw new Failure("INVALID_INPUT", "finite number required");
    }
    private static void axis(double value) {
        finite(value);
        if (Math.abs(value) > 1) throw new Failure("INVALID_INPUT", "movement axes must be within -1..1");
    }
}
