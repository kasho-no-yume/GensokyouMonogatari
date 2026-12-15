package com.bitsson.gensokyou.ritual.doll;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.Function;

/** Graph v6 signatures and prices. Only an executing step receives a live resolver. */
public final class DollSensors {
    private DollSensors() { }

    public static final String SELF = "sensor_self", WORKSHOP = "sensor_workshop", BAG = "sensor_bag",
            COUNT = "sensor_count", CHESTS = "sensor_chests";
    public static final List<String> KINDS = List.of(SELF, WORKSHOP, BAG, COUNT, CHESTS);
    public static final int DEFAULT_RADIUS = 4, DEFAULT_LIMIT = 8, MAX_RADIUS = 16, MAX_LIMIT = 32;

    public static String output(String kind) {
        return switch (kind) {
            case SELF, WORKSHOP -> "position";
            case BAG -> "list<item>";
            case COUNT -> "number";
            case CHESTS -> "list<position>";
            default -> "";
        };
    }

    public static String input(String kind, String key) {
        if (kind.equals(COUNT) && key.equals("type")) return "item_type";
        if (!kind.equals(CHESTS)) return "";
        return switch (key) {
            case "center" -> "position";
            case "radius", "limit" -> "number";
            default -> "";
        };
    }

    public static int positive(DollValue value, String key) {
        int max = key.equals("radius") ? MAX_RADIUS : MAX_LIMIT;
        if (value instanceof DollValue.Numeric n) {
            try {
                int v = n.number().intValueExact();
                if (v > 0 && v <= max) return v;
            } catch (ArithmeticException ignored) { }
        }
        throw new IllegalArgumentException("sensor_" + key);
    }

    static int candidates(int radius) {
        int side = 2 * radius + 1;
        return side * side * side;
    }

    public static int price(int radius) { return radius == 0 ? 1 : 1 + Math.ceilDiv(candidates(radius), 512); }

    static DollValue.Numeric number(int value) { return new DollValue.Numeric(BigDecimal.valueOf(value)); }

    static DollValue.Position position(ResourceLocation dimension, BlockPos pos) {
        return new DollValue.Position(dimension, number(pos.getX()), number(pos.getY()), number(pos.getZ()));
    }

    @FunctionalInterface
    interface Resolver {
        DollValue read(DollTaskGraph.Node node, Function<String, DollValue> input);
    }

    static final Resolver OFFLINE = (node, input) -> { throw new IllegalArgumentException("sensor_pending:" + node.id()); };
}
