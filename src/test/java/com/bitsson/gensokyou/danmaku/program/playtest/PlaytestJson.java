package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.math.Vec3;
import com.google.gson.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;

import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;

/** Strict request parsing rather than Gson's permissive record deserialization. */
public final class PlaytestJson {
    public static final Gson GSON = new GsonBuilder().disableHtmlEscaping().serializeNulls().create();
    private PlaytestJson() {}

    public static JsonObject parse(String text) {
        return parse(text, 4096);
    }
    static JsonObject parseRecording(String text) { return parse(text, MAX_EVENTS); }
    private static JsonObject parse(String text, int maximumArray) {
        try {
            var reader = new com.google.gson.stream.JsonReader(new java.io.StringReader(text));
            reader.setLenient(false);
            var value = read(reader, 0, maximumArray);
            if (reader.peek() != com.google.gson.stream.JsonToken.END_DOCUMENT || !value.isJsonObject())
                throw new Failure("INVALID_JSON", "one JSON object required");
            return value.getAsJsonObject();
        } catch (JsonParseException | java.io.IOException | IllegalStateException | NumberFormatException failure) {
            throw new Failure("INVALID_JSON", "invalid JSON request");
        }
    }

    private static JsonElement read(com.google.gson.stream.JsonReader reader, int depth, int maximumArray) throws java.io.IOException {
        if (depth > 24) throw new Failure("INVALID_JSON", "JSON nesting exceeds 24 levels");
        return switch (reader.peek()) {
            case BEGIN_OBJECT -> {
                reader.beginObject();
                var result = new JsonObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    if (result.has(key)) throw new Failure("INVALID_JSON", "duplicate field: " + key);
                    result.add(key, read(reader, depth + 1, maximumArray));
                }
                reader.endObject();
                yield result;
            }
            case BEGIN_ARRAY -> {
                reader.beginArray();
                var result = new JsonArray();
                while (reader.hasNext()) {
                    if (result.size() >= maximumArray) throw new Failure("INVALID_JSON", "array exceeds request budget");
                    result.add(read(reader, depth + 1, maximumArray));
                }
                reader.endArray();
                yield result;
            }
            case STRING -> new JsonPrimitive(reader.nextString());
            case NUMBER -> new JsonPrimitive(new BigDecimal(reader.nextString()));
            case BOOLEAN -> new JsonPrimitive(reader.nextBoolean());
            case NULL -> { reader.nextNull(); yield JsonNull.INSTANCE; }
            default -> throw new Failure("INVALID_JSON", "JSON value required");
        };
    }

    public static Scenario scenario(JsonObject object) {
        fields(object, "version", "owner", "card", "initial", "boss", "bossPath", "groundTop", "inertia",
                "evaluation", "role", "endPolicy", "maxTicks", "obstacles", "priorKnowledge", "matrix", "companions");
        int version = integer(object, "version");
        String owner = string(object, "owner");
        int card = integer(object, "card");
        Scenario defaults = Scenario.standard(owner, card);
        Body initial = object.has("initial") ? body(child(object, "initial")) : defaults.initial();
        var companions = objects(object, "companions").stream().map(item -> {
            fields(item, "initial", "script");
            return new Companion(body(child(item, "initial")), enumeration(Script.class, string(item, "script")));
        }).toList();
        List<Box> obstacles = List.of();
        if (object.has("obstacles")) {
            if (!object.get("obstacles").isJsonArray()) throw new Failure("INVALID_JSON", "obstacles must be an array");
            if (object.getAsJsonArray("obstacles").size() > 64) throw new Failure("INVALID_SCENARIO", "too many obstacles");
            obstacles = object.getAsJsonArray("obstacles").asList().stream().map(value -> {
                if (!value.isJsonObject()) throw new Failure("INVALID_JSON", "obstacle must be an object");
                var box = value.getAsJsonObject();
                fields(box, "minX", "minY", "minZ", "maxX", "maxY", "maxZ");
                return new Box(number(box, "minX"), number(box, "minY"), number(box, "minZ"),
                        number(box, "maxX"), number(box, "maxY"), number(box, "maxZ"));
            }).toList();
        }
        return new Scenario(version, owner, card, initial,
                object.has("boss") ? vector(child(object, "boss")) : defaults.boss(),
                number(object, "groundTop", defaults.groundTop()), MotionProfile.airborne(bool(object, "inertia", true)),
                Evaluation.named(string(object, "evaluation", "restricted-v1")),
                enumeration(Role.class, string(object, "role", "DIAGNOSTIC")),
                enumeration(EndPolicy.class, string(object, "endPolicy", "CONTINUE")),
                object.has("maxTicks") ? integer(object, "maxTicks") : MAX_RUN_TICKS, obstacles,
                enumeration(BossPath.class, string(object, "bossPath", "STATIONARY")), companions);
    }

    private static List<JsonObject> objects(JsonObject object, String name) {
        if (!object.has(name)) return List.of();
        if (!object.get(name).isJsonArray() || object.getAsJsonArray(name).size() > 4)
            throw new Failure("INVALID_JSON", name + " requires an array of at most four objects");
        return object.getAsJsonArray(name).asList().stream().map(item -> {
            if (!item.isJsonObject()) throw new Failure("INVALID_JSON", name + " must contain objects");
            return item.getAsJsonObject();
        }).toList();
    }
    private static Body body(JsonObject body) {
        fields(body, "feet", "velocity", "yaw", "pitch");
        return new Body(vector(child(body, "feet")), body.has("velocity") ? vector(child(body, "velocity")) : Vec3.ZERO,
                number(body, "yaw", 180), number(body, "pitch", 0));
    }
    static Input input(JsonObject input) {
        fields(input, "forward", "right", "up", "sprint", "yawRate", "pitchRate");
        return new Input(number(input, "forward", 0), number(input, "right", 0), number(input, "up", 0),
                bool(input, "sprint", false), number(input, "yawRate", 0), number(input, "pitchRate", 0));
    }
    public static Step step(JsonObject object) {
        fields(object, "requestId", "observationId", "expectedTick", "controlEpoch", "input", "holdTicks", "controller", "frameId", "companionInputs");
        return new Step(string(object, "requestId"), string(object, "observationId"),
                whole(object, "expectedTick"), whole(object, "controlEpoch"), input(child(object, "input")),
                integer(object, "holdTicks"), enumeration(Controller.class, string(object, "controller", "AI")),
                string(object, "frameId", ""), objects(object, "companionInputs").stream().map(PlaytestJson::input).toList());
    }

    public static Frame frame(JsonObject object) {
        fields(object, "frameId", "observationId", "expectedTick", "controlEpoch", "projectionRevision", "width", "height", "fov", "captureHash", "kind");
        return new Frame(string(object, "frameId"), string(object, "observationId"), whole(object, "expectedTick"),
                whole(object, "controlEpoch"), whole(object, "projectionRevision"), integer(object, "width"),
                integer(object, "height"), number(object, "fov"), string(object, "captureHash"), string(object, "kind", "CAPTURED_PNG"));
    }

    public static JsonElement tree(Object value) { return GSON.toJsonTree(value); }
    public static String encode(Object value) { return GSON.toJson(sorted(tree(value))); }
    public static String digest(Object value) {
        try {
            byte[] bytes = encode(value).getBytes(java.nio.charset.StandardCharsets.UTF_8);
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException failure) { throw new IllegalStateException(failure); }
    }

    private static JsonElement sorted(JsonElement value) {
        if (value.isJsonObject()) {
            var result = new JsonObject();
            new TreeMap<>(value.getAsJsonObject().asMap()).forEach((key, child) -> result.add(key, sorted(child)));
            return result;
        }
        if (value.isJsonArray()) {
            var result = new JsonArray();
            value.getAsJsonArray().forEach(child -> result.add(sorted(child)));
            return result;
        }
        return value;
    }

    public static void fields(JsonObject object, String... names) {
        Set<String> allowed = Set.of(names);
        for (String key : object.keySet()) if (!allowed.contains(key))
            throw new Failure("UNKNOWN_FIELD", "unsupported field: " + key);
    }
    public static JsonObject child(JsonObject object, String key) {
        var value = required(object, key);
        if (!value.isJsonObject()) throw new Failure("INVALID_JSON", key + " must be an object");
        return value.getAsJsonObject();
    }
    public static String string(JsonObject object, String key) {
        var value = required(object, key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
            throw new Failure("INVALID_JSON", key + " must be a string");
        return value.getAsString();
    }
    public static String string(JsonObject object, String key, String fallback) {
        return object.has(key) ? string(object, key) : fallback;
    }
    public static long whole(JsonObject object, String key) {
        var value = required(object, key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
            throw new Failure("INVALID_JSON", key + " must be an integer");
        try { return new BigDecimal(value.getAsString()).longValueExact(); }
        catch (NumberFormatException | ArithmeticException failure) { throw new Failure("INVALID_JSON", key + " must be an integer"); }
    }
    public static int integer(JsonObject object, String key) {
        long value = whole(object, key);
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) throw new Failure("INVALID_JSON", key + " out of range");
        return (int)value;
    }
    public static double number(JsonObject object, String key) {
        var value = required(object, key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
            throw new Failure("INVALID_JSON", key + " must be a number");
        double result = value.getAsDouble();
        finite(result);
        return result;
    }
    public static double number(JsonObject object, String key, double fallback) {
        return object.has(key) ? number(object, key) : fallback;
    }
    public static boolean bool(JsonObject object, String key, boolean fallback) {
        if (!object.has(key)) return fallback;
        var value = required(object, key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean())
            throw new Failure("INVALID_JSON", key + " must be boolean");
        return value.getAsBoolean();
    }
    public static <T extends Enum<T>> T enumeration(Class<T> type, String value) {
        try { return Enum.valueOf(type, value); }
        catch (IllegalArgumentException failure) { throw new Failure("INVALID_JSON", "unsupported " + type.getSimpleName()); }
    }
    private static Vec3 vector(JsonObject object) {
        fields(object, "x", "y", "z");
        return new Vec3(number(object, "x"), number(object, "y"), number(object, "z"));
    }
    private static JsonElement required(JsonObject object, String key) {
        var value = object.get(key);
        if (value == null || value.isJsonNull()) throw new Failure("INVALID_JSON", "missing " + key);
        return value;
    }
}
