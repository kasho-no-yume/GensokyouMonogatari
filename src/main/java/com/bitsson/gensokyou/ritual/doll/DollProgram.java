package com.bitsson.gensokyou.ritual.doll;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A bounded, immutable doll program compiled from its version-1 JSON form.
 * The upper bound is measured in work points: transfers and crafts cost their
 * declared count; wait, notify, and swap each cost one point. A repeat
 * multiplies both its expanded instruction count and work-point bound.
 */
public final class DollProgram {
    public static final int VERSION = 1;
    public static final int MAX_REPEAT_DEPTH = 16;
    public static final int MAX_INSTRUCTIONS = 4096;
    public static final int MAX_NAME_LENGTH = 64;
    public static final int MAX_TEXT_LENGTH = 256;
    public static final int MAX_ID_LENGTH = 256;

    private static final Pattern ITEM_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final Set<String> ROOT_KEYS = Set.of("version", "name", "steps");
    private static final Set<String> REPEAT_KEYS = Set.of("op", "times", "body");
    private static final Set<String> WAIT_KEYS = Set.of("op", "ticks");
    private static final Set<String> NOTIFY_KEYS = Set.of("op", "text");
    private static final Set<String> TRANSFER_KEYS = Set.of("op", "dx", "dy", "dz", "id", "count", "filter");
    private static final Set<String> MENU_TRANSFER_KEYS = Set.of("op", "dx", "dy", "dz", "id", "count", "slot");
    private static final Set<String> SWAP_KEYS = Set.of("op", "slot", "hand");
    private static final Set<String> CRAFT_KEYS = Set.of("op", "id", "count");

    private final int version;
    private final String name;
    private final List<Instruction> instructions;
    private final int upperBound;

    private DollProgram(int version, String name, List<Instruction> instructions, int upperBound) {
        this.version = version;
        this.name = name;
        this.instructions = List.copyOf(instructions);
        this.upperBound = upperBound;
    }

    /** Compile strict version-1 JSON, rejecting invalid input or a cost above {@code budget}. */
    public static DollProgram compile(JsonObject json, int budget) {
        if (json == null) throw new CompileException("program: must be an object");
        if (budget < 0) throw new CompileException("budget: must be non-negative");
        checkKeys(json, ROOT_KEYS, "program");

        int version = integer(json.get("version"), "version");
        if (version != VERSION) throw new CompileException("version: unsupported version " + version);
        String name = string(json.get("name"), "name", MAX_NAME_LENGTH);
        if (name.isBlank()) throw new CompileException("name: must not be blank");
        JsonArray steps = array(json.get("steps"), "steps");
        if (steps.isEmpty()) throw new CompileException("steps: must not be empty");

        ParseState state = new ParseState();
        List<Node> nodes = parseSteps(steps, 0, "steps", state);
        Stats stats = stats(nodes, "steps");
        if (stats.instructions() > MAX_INSTRUCTIONS) {
            throw new CompileException("steps: expanded instruction count exceeds " + MAX_INSTRUCTIONS);
        }
        if (stats.cost() > Integer.MAX_VALUE) {
            throw new CompileException("steps: upper bound exceeds integer range");
        }
        if (stats.cost() > budget) {
            throw new CompileException("steps: upper bound " + stats.cost() + " exceeds budget " + budget);
        }

        List<Instruction> instructions = new ArrayList<>((int) stats.instructions());
        expand(nodes, instructions);
        return new DollProgram(version, name, instructions, (int) stats.cost());
    }

    public int version() {
        return version;
    }

    public String name() {
        return name;
    }

    /** Flattened executable instructions; the returned list is immutable. */
    public List<Instruction> instructions() {
        return instructions;
    }

    /** Maximum work-point cost for this fully expanded program. */
    public int upperBound() {
        return upperBound;
    }

    /** Typed executable instruction variants emitted by the compiler. */
    public sealed interface Instruction permits Wait, Notify, Transfer, MenuTransfer, Swap, Craft {}

    public record Wait(int ticks) implements Instruction {
        public Wait {
            if (ticks < 1) throw new IllegalArgumentException("ticks must be positive");
        }
    }

    public record Notify(String text) implements Instruction {
        public Notify {
            Objects.requireNonNull(text, "text");
        }
    }

    public enum TransferDirection { TAKE, PUT }

    /** Atomic, sufficient-count transfer relative to the ritual core. */
    public record Transfer(TransferDirection direction, int dx, int dy, int dz,
                           String id, int count, String filter) implements Instruction {
        public Transfer(TransferDirection direction, int dx, int dy, int dz, String id, int count) {
            this(direction, dx, dy, dz, id, count, "");
        }
        public Transfer {
            Objects.requireNonNull(direction, "direction");
            Objects.requireNonNull(id, "id");
            if (count < 1) throw new IllegalArgumentException("count must be positive");
        }
    }

    /** Transfer through a vanilla furnace menu slot (0=input, 1=fuel, 2=output). */
    public record MenuTransfer(TransferDirection direction, int dx, int dy, int dz,
                               String id, int count, int slot) implements Instruction {
        public MenuTransfer {
            Objects.requireNonNull(direction, "direction");
            Objects.requireNonNull(id, "id");
            if (count < 1) throw new IllegalArgumentException("count must be positive");
            if (slot < 0 || slot > 2) throw new IllegalArgumentException("slot must be in 0..2");
        }
    }

    public enum Hand { LEFT, RIGHT }

    public record Swap(int slot, Hand hand) implements Instruction {
        public Swap {
            if (slot < 1 || slot > 9) throw new IllegalArgumentException("slot must be in 1..9");
            Objects.requireNonNull(hand, "hand");
        }
    }

    /** Craft {@code count} batches of the specified recipe/result id. */
    public record Craft(String id, int count) implements Instruction {
        public Craft {
            Objects.requireNonNull(id, "id");
            if (count < 1) throw new IllegalArgumentException("count must be positive");
        }
    }

    /** A malformed program or one exceeding a compiler limit/budget. */
    public static final class CompileException extends IllegalArgumentException {
        public CompileException(String message) {
            super(message);
        }
    }

    private sealed interface Node permits OpNode, RepeatNode {}

    private record OpNode(Instruction instruction) implements Node {}

    private record RepeatNode(int times, List<Node> body) implements Node {}

    private record Stats(long instructions, long cost) {}

    private static final class ParseState {
        private int nodes;
    }

    private static List<Node> parseSteps(JsonArray steps, int repeatDepth, String path, ParseState state) {
        List<Node> result = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++) {
            String at = path + "[" + i + "]";
            if (++state.nodes > MAX_INSTRUCTIONS) {
                throw new CompileException(at + ": source node count exceeds " + MAX_INSTRUCTIONS);
            }
            JsonObject step = object(steps.get(i), at);
            JsonElement opElement = step.get("op");
            String op = string(opElement, at + ".op", 16);
            switch (op) {
                case "repeat" -> {
                    checkKeys(step, REPEAT_KEYS, at);
                    int times = positiveInteger(step.get("times"), at + ".times");
                    if (repeatDepth >= MAX_REPEAT_DEPTH) {
                        throw new CompileException(at + ": repeat nesting exceeds " + MAX_REPEAT_DEPTH);
                    }
                    JsonArray bodyJson = array(step.get("body"), at + ".body");
                    if (bodyJson.isEmpty()) throw new CompileException(at + ".body: must not be empty");
                    result.add(new RepeatNode(times,
                            List.copyOf(parseSteps(bodyJson, repeatDepth + 1, at + ".body", state))));
                }
                case "wait" -> {
                    checkKeys(step, WAIT_KEYS, at);
                    result.add(new OpNode(new Wait(positiveInteger(step.get("ticks"), at + ".ticks"))));
                }
                case "notify" -> {
                    checkKeys(step, NOTIFY_KEYS, at);
                    String text = string(step.get("text"), at + ".text", MAX_TEXT_LENGTH);
                    if (text.isBlank()) throw new CompileException(at + ".text: must not be blank");
                    result.add(new OpNode(new Notify(text)));
                }
                case "take", "put" -> {
                    checkKeys(step, TRANSFER_KEYS, at);
                    int dx = integer(step.get("dx"), at + ".dx");
                    int dy = integer(step.get("dy"), at + ".dy");
                    int dz = integer(step.get("dz"), at + ".dz");
                    String id = itemId(step.get("id"), at + ".id");
                    int count = positiveInteger(step.get("count"), at + ".count");
                    TransferDirection direction = op.equals("take")
                            ? TransferDirection.TAKE : TransferDirection.PUT;
                    String filter = step.has("filter") ? string(step.get("filter"), at + ".filter", 4096) : "";
                    result.add(new OpNode(new Transfer(direction, dx, dy, dz, id, count, filter)));
                }
                case "menu_take", "menu_put" -> {
                    checkKeys(step, MENU_TRANSFER_KEYS, at);
                    int dx = integer(step.get("dx"), at + ".dx");
                    int dy = integer(step.get("dy"), at + ".dy");
                    int dz = integer(step.get("dz"), at + ".dz");
                    String id = itemId(step.get("id"), at + ".id");
                    int count = positiveInteger(step.get("count"), at + ".count");
                    int slot = integer(step.get("slot"), at + ".slot");
                    if (slot < 0 || slot > 2) throw new CompileException(at + ".slot: must be in 0..2");
                    TransferDirection direction = op.equals("menu_take")
                            ? TransferDirection.TAKE : TransferDirection.PUT;
                    result.add(new OpNode(new MenuTransfer(direction, dx, dy, dz, id, count, slot)));
                }
                case "swap" -> {
                    checkKeys(step, SWAP_KEYS, at);
                    int slot = integer(step.get("slot"), at + ".slot");
                    if (slot < 1 || slot > 9) throw new CompileException(at + ".slot: must be in 1..9");
                    String handValue = string(step.get("hand"), at + ".hand", 5);
                    Hand hand = switch (handValue) {
                        case "left" -> Hand.LEFT;
                        case "right" -> Hand.RIGHT;
                        default -> throw new CompileException(at + ".hand: must be 'left' or 'right'");
                    };
                    result.add(new OpNode(new Swap(slot, hand)));
                }
                case "craft" -> {
                    checkKeys(step, CRAFT_KEYS, at);
                    String id = itemId(step.get("id"), at + ".id");
                    int count = positiveInteger(step.get("count"), at + ".count");
                    result.add(new OpNode(new Craft(id, count)));
                }
                default -> throw new CompileException(at + ".op: unsupported operation '" + op + "'");
            }
        }
        return result;
    }

    private static Stats stats(List<Node> nodes, String path) {
        long instructionCount = 0;
        long cost = 0;
        for (int i = 0; i < nodes.size(); i++) {
            Node node = nodes.get(i);
            String at = path + "[" + i + "]";
            Stats next;
            if (node instanceof OpNode opNode) {
                Instruction instruction = opNode.instruction();
                long opCost = instruction instanceof Transfer transfer ? transfer.count()
                        : instruction instanceof MenuTransfer transfer ? transfer.count()
                        : instruction instanceof Craft craft ? craft.count() : 1L;
                next = new Stats(1, opCost);
            } else {
                RepeatNode repeat = (RepeatNode) node;
                Stats body = stats(repeat.body(), at + ".body");
                try {
                    next = new Stats(Math.multiplyExact(body.instructions(), (long) repeat.times()),
                            Math.multiplyExact(body.cost(), (long) repeat.times()));
                } catch (ArithmeticException overflow) {
                    throw new CompileException(at + ": repeat expansion length or cost overflows");
                }
            }
            try {
                instructionCount = Math.addExact(instructionCount, next.instructions());
                cost = Math.addExact(cost, next.cost());
            } catch (ArithmeticException overflow) {
                throw new CompileException(at + ": expanded length or cost overflows");
            }
            if (instructionCount > MAX_INSTRUCTIONS) {
                throw new CompileException(at + ": expanded instruction count exceeds " + MAX_INSTRUCTIONS);
            }
        }
        return new Stats(instructionCount, cost);
    }

    private static void expand(List<Node> nodes, List<Instruction> result) {
        for (Node node : nodes) {
            if (node instanceof OpNode opNode) {
                result.add(opNode.instruction());
            } else {
                RepeatNode repeat = (RepeatNode) node;
                for (int i = 0; i < repeat.times(); i++) expand(repeat.body(), result);
            }
        }
    }

    private static void checkKeys(JsonObject object, Set<String> allowed, String path) {
        if (object.size() > allowed.size()) {
            throw new CompileException(path + ": too many fields");
        }
        for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
            if (!allowed.contains(entry.getKey())) {
                throw new CompileException(path + ": unknown field '" + entry.getKey() + "'");
            }
        }
    }

    private static JsonObject object(JsonElement element, String path) {
        if (element == null || !element.isJsonObject()) {
            throw new CompileException(path + ": must be an object");
        }
        return element.getAsJsonObject();
    }

    private static JsonArray array(JsonElement element, String path) {
        if (element == null || !element.isJsonArray()) {
            throw new CompileException(path + ": must be an array");
        }
        return element.getAsJsonArray();
    }

    private static String string(JsonElement element, String path, int maxLength) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            throw new CompileException(path + ": must be a string");
        }
        String value = element.getAsString();
        if (value.length() > maxLength) {
            throw new CompileException(path + ": exceeds maximum length " + maxLength);
        }
        return value;
    }

    private static int positiveInteger(JsonElement element, String path) {
        int value = integer(element, path);
        if (value < 1) throw new CompileException(path + ": must be positive");
        return value;
    }

    private static int integer(JsonElement element, String path) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
            throw new CompileException(path + ": must be an integer");
        }
        JsonPrimitive primitive = element.getAsJsonPrimitive();
        try {
            return new BigDecimal(primitive.getAsString()).intValueExact();
        } catch (NumberFormatException | ArithmeticException invalid) {
            throw new CompileException(path + ": must be an in-range integer");
        }
    }

    private static String itemId(JsonElement element, String path) {
        String id = string(element, path, MAX_ID_LENGTH);
        if (!ITEM_ID.matcher(id).matches()) {
            throw new CompileException(path + ": must be a namespaced item id");
        }
        return id;
    }
}
