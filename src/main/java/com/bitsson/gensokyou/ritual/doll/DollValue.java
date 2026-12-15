package com.bitsson.gensokyou.ritual.doll;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** Immutable, typed data. An absent initial field is the only unfilled value. */
public sealed interface DollValue {
    List<String> SCALARS = List.of("number", "string", "position", "item_type", "item", "boolean");
    int MAX_ITEMS = 128;
    int MAX_TEXT = 2048;

    String type();
    JsonElement json();

    record Bool(boolean value) implements DollValue {
        public String type() { return "boolean"; }
        public JsonElement json() { return new JsonPrimitive(value); }
    }

    record Numeric(BigDecimal number) implements DollValue {
        public Numeric {
            if (number.precision() > 34 || number.scale() < -64 || number.scale() > 64)
                throw new IllegalArgumentException("value_number");
            number = number.stripTrailingZeros();
            if (number.scale() < 0 && number.precision() - number.scale() <= 34) number = number.setScale(0);
            if (number.scale() < -64) throw new IllegalArgumentException("value_number");
        }
        public String type() { return "number"; }
        public JsonElement json() { return new JsonPrimitive(number); }
    }

    record Text(String text) implements DollValue {
        public Text {
            if (text.length() > MAX_TEXT || !java.nio.charset.StandardCharsets.UTF_8.newEncoder().canEncode(text))
                throw new IllegalArgumentException("value_text");
        }
        public String type() { return "string"; }
        public JsonElement json() { return new JsonPrimitive(text); }
    }

    record Position(ResourceLocation dimension, Numeric x, Numeric y, Numeric z) implements DollValue {
        public Position {
            if (dimension.toString().length() > 128) throw new IllegalArgumentException("target_dimension");
        }
        public String type() { return "position"; }
        public JsonObject json() {
            JsonObject result = new JsonObject();
            result.addProperty("dimension", dimension.toString());
            result.add("x", x.json()); result.add("y", y.json()); result.add("z", z.json());
            return result;
        }
        public DollWorldTarget target() {
            return new DollWorldTarget(dimension, new BlockPos(axis(x, "x"), axis(y, "y"), axis(z, "z")), null);
        }
        private static int axis(Numeric value, String axis) {
            try { return value.number.intValueExact(); }
            catch (ArithmeticException error) { throw new IllegalArgumentException("value_axis_" + axis); }
        }
    }

    record ItemType(ResourceLocation id) implements DollValue {
        public boolean available() { return !id.equals(ResourceLocation.withDefaultNamespace("air")) && BuiltInRegistries.ITEM.containsKey(id); }
        public String type() { return "item_type"; }
        public JsonElement json() { return new JsonPrimitive(id.toString()); }
    }

    record Demand(ItemType item, int count) implements DollValue {
        public Demand { if (count <= 0) throw new IllegalArgumentException("value_count"); }
        public String type() { return "item"; }
        public JsonObject json() {
            var result = new JsonObject(); result.add("id", item.json()); result.addProperty("count", count); return result;
        }
    }

    record Sequence(String element, List<DollValue> items) implements DollValue {
        public Sequence {
            if (!SCALARS.contains(element)) throw new IllegalArgumentException("value_type");
            if (items.size() > MAX_ITEMS) throw new IllegalArgumentException("value_list");
            items = List.copyOf(items);
            for (int i = 0; i < items.size(); i++) if (!items.get(i).type().equals(element))
                throw new IllegalArgumentException("value_type:" + (i + 1));
        }
        public String type() { return "list<" + element + ">"; }
        public JsonArray json() {
            var result = new JsonArray(); items.forEach(item -> result.add(item.json())); return result;
        }
    }

    static String element(String type) {
        if (type.startsWith("list<") && type.endsWith(">") && SCALARS.contains(type.substring(5, type.length() - 1)))
            return type.substring(5, type.length() - 1);
        if (SCALARS.contains(type)) return "";
        throw new IllegalArgumentException("value_type");
    }

    static Numeric number(String text) {
        try {
            if (text.length() <= 80) return new Numeric(new BigDecimal(text));
        } catch (NumberFormatException ignored) { }
        throw new IllegalArgumentException("value_number");
    }

    private static Numeric numeric(JsonElement value) {
        if (!(value instanceof JsonPrimitive p) || !p.isNumber()) throw new IllegalArgumentException("value_number");
        return number(p.getAsString());
    }

    static String string(JsonElement value) {
        if (!(value instanceof JsonPrimitive p) || !p.isString()) throw new IllegalArgumentException("value_type");
        return p.getAsString();
    }

    private static ResourceLocation location(JsonElement value, String error) {
        String text = string(value);
        var id = ResourceLocation.tryParse(text);
        if (id == null || !id.toString().equals(text) || id.getPath().isEmpty()) throw new IllegalArgumentException(error);
        return id;
    }

    /** History can still display removed registry entries. Live edits and starts check the current registry. */
    static DollValue read(String type, JsonElement raw, boolean live, Predicate<ResourceLocation> dimensions) {
        return switch (type) {
            case "boolean" -> {
                if (!(raw instanceof JsonPrimitive p) || !p.isBoolean()) throw new IllegalArgumentException("value_type");
                yield new Bool(p.getAsBoolean());
            }
            case "number" -> numeric(raw);
            case "string" -> new Text(string(raw));
            case "position" -> {
                if (!(raw instanceof JsonObject o) || !o.keySet().equals(Set.of("dimension", "x", "y", "z")))
                    throw new IllegalArgumentException("value_type");
                var dim = location(o.get("dimension"), "target_dimension");
                if (!dimensions.test(dim)) throw new IllegalArgumentException("target_dimension");
                yield new Position(dim, numeric(o.get("x")), numeric(o.get("y")), numeric(o.get("z")));
            }
            case "item_type" -> {
                var item = new ItemType(location(raw, "value_item"));
                if (live && !item.available()) throw new IllegalArgumentException("value_item");
                yield item;
            }
            case "item" -> {
                if (!(raw instanceof JsonObject o) || !o.keySet().equals(Set.of("id", "count")))
                    throw new IllegalArgumentException("value_type");
                var item = (ItemType) read("item_type", o.get("id"), live, dimensions);
                try { yield new Demand(item, numeric(o.get("count")).number.intValueExact()); }
                catch (ArithmeticException error) { throw new IllegalArgumentException("value_count"); }
            }
            default -> {
                String element = element(type);
                if (!(raw instanceof JsonArray array) || array.size() > MAX_ITEMS) throw new IllegalArgumentException("value_list");
                var items = new ArrayList<DollValue>();
                for (var value : array) {
                    try { items.add(read(element, value, live, dimensions)); }
                    catch (IllegalArgumentException error) { throw new IllegalArgumentException(error.getMessage() + ":" + (items.size() + 1)); }
                }
                yield new Sequence(element, items);
            }
        };
    }
}
