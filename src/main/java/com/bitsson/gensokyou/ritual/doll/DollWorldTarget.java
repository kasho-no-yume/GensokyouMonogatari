package com.bitsson.gensokyou.ritual.doll;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** A world address. Layout transforms must never be applied to this value. */
public record DollWorldTarget(ResourceLocation dimension, BlockPos pos, @Nullable Direction face) {
    public DollWorldTarget {
        if (dimension == null || dimension.toString().length() > 128 || pos == null
                || Math.abs((long) pos.getX()) > 30_000_000 || Math.abs((long) pos.getZ()) > 30_000_000
                || pos.getY() < -2048 || pos.getY() > 2047) {
            throw new IllegalArgumentException("target_range");
        }
        pos = pos.immutable();
    }

    public JsonObject json() {
        JsonObject value = new JsonObject();
        value.addProperty("dimension", dimension.toString());
        value.addProperty("x", pos.getX());
        value.addProperty("y", pos.getY());
        value.addProperty("z", pos.getZ());
        if (face != null) value.addProperty("face", face.getName());
        return value;
    }

    public static DollWorldTarget read(JsonObject value) {
        Direction face = value.has("face") ? Direction.byName(value.get("face").getAsString()) : null;
        if (value.has("face") && face == null) throw new IllegalArgumentException("target_face");
        return new DollWorldTarget(ResourceLocation.parse(value.get("dimension").getAsString()),
                new BlockPos(integer(value, "x"), integer(value, "y"), integer(value, "z")), face);
    }

    public static DollWorldTarget input(String text, ResourceLocation dimension) {
        String[] parts = text.trim().split("\\s*,\\s*|\\s+");
        if (parts.length != 3) throw new IllegalArgumentException("target_format");
        try {
            return new DollWorldTarget(dimension, new BlockPos(Integer.parseInt(parts[0]),
                    Integer.parseInt(parts[1]), Integer.parseInt(parts[2])), null);
        } catch (NumberFormatException error) { throw new IllegalArgumentException("target_format"); }
    }

    public String coordinates() { return pos.getX() + ", " + pos.getY() + ", " + pos.getZ(); }

    public Vec3 feet() {
        return Vec3.atBottomCenterOf(pos);
    }

    /** Execution-only checks. Neither check resolves a chunk. */
    public void validateMovement(ServerLevel level, String nodeId) {
        if (!dimension.equals(level.dimension().location())) throw new IllegalArgumentException("target_cross_dimension:" + nodeId);
        if (level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)) {
            throw new IllegalArgumentException("target_range:" + nodeId);
        }
    }

    private static int integer(JsonObject object, String key) {
        if (!object.get(key).isJsonPrimitive() || !object.get(key).getAsJsonPrimitive().isNumber())
            throw new IllegalArgumentException("target_format");
        var number = object.get(key).getAsBigDecimal();
        try { return number.intValueExact(); }
        catch (ArithmeticException error) { throw new IllegalArgumentException("target_range"); }
    }
}
