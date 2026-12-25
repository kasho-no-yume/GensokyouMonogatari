package com.bitsson.gensokyou.worldgen.forest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.io.Reader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Author-owned templates and offsets. The origin is the site's local (0, 0, 0) floor. */
public final class ForestSiteManifest {
    public static final ResourceLocation RESOURCE = ResourceLocation.fromNamespaceAndPath("gensokyou", "forest_landmarks/layout.json");
    public static final Set<String> IDS = Set.of("alice", "marisa", "tree");
    public static final int MAX_PIECES = 128;
    public static final ResourceLocation INVERSE_RAIN_COLORS = ResourceLocation.parse("gensokyou:forest/inverse_rain_v2");
    public static final Bounds INVERSE_RAIN_BOUNDS = new Bounds(-56, -12, -44, 56, 103, 44);

    /** One layout revision selects all of its resources, terrain and interaction geometry. */
    public enum Version {
        V1("v1"), INVERSE_RAIN("inverse_rain_v2");

        public final String key;
        Version(String key) { this.key = key; }

        public static Version parse(String key) {
            for (var version : values()) if (version.key.equals(key)) return version;
            throw new IllegalArgumentException("Unsupported forest layout " + key);
        }
    }

    private ForestSiteManifest() {}

    public static List<Site> read(Reader reader) {
        JsonArray sites = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("sites");
        if (sites == null || sites.size() != IDS.size()) throw new IllegalArgumentException("Expected three forest sites");
        var result = new ArrayList<Site>();
        var ids = new HashSet<String>();
        var templates = new HashSet<ResourceLocation>();
        for (var element : sites) {
            var site = readSite(element.getAsJsonObject(), Version.V1);
            if (!ids.add(site.id())) throw new IllegalArgumentException("Duplicate forest site " + site.id());
            for (var piece : site.pieces()) if (!templates.add(piece.template()))
                throw new IllegalArgumentException("Duplicate forest template " + piece.template());
            result.add(site);
        }
        return List.copyOf(result);
    }

    public static Site readInverseRain(Reader reader) {
        return readSite(JsonParser.parseReader(reader).getAsJsonObject(), Version.INVERSE_RAIN);
    }

    private static Site readSite(JsonObject object, Version version) {
        JsonArray b = object.getAsJsonArray("bounds");
        if (b == null || b.size() != 6) throw new IllegalArgumentException("Expected six inclusive bounds");
        Bounds bounds = new Bounds(b.get(0).getAsInt(), b.get(1).getAsInt(), b.get(2).getAsInt(),
                b.get(3).getAsInt(), b.get(4).getAsInt(), b.get(5).getAsInt());
        var pieces = new ArrayList<Piece>();
        for (var item : object.getAsJsonArray("pieces")) {
            var p = item.getAsJsonObject();
            pieces.add(new Piece(ResourceLocation.parse(p.get("template").getAsString()),
                    p.get("x").getAsInt(), p.get("y").getAsInt(), p.get("z").getAsInt()));
        }
        return new Site(object.get("id").getAsString(), bounds, pieces, version);
    }

    public record Bounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        public Bounds {
            if (minX > 0 || minY > 0 || minZ > 0 || maxX < 0 || maxY < 0 || maxZ < 0
                    || minX < -64 || minY < -16 || minZ < -64 || maxX > 64 || maxY > 127 || maxZ > 64)
                throw new IllegalArgumentException("Invalid forest site bounds");
            if (maxX - minX >= 128 || maxY - minY >= 128 || maxZ - minZ >= 128)
                throw new IllegalArgumentException("Forest site dimensions exceed the GLC3 instance descriptor limit");
        }
        public int sizeX() { return maxX - minX + 1; }
        public int sizeY() { return maxY - minY + 1; }
        public int sizeZ() { return maxZ - minZ + 1; }
        public boolean contains(int x, int y, int z) {
            return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
        }
    }

    public record Piece(ResourceLocation template, int x, int y, int z) {
        public Piece {
            if (!template.getNamespace().equals("gensokyou") || !template.getPath().startsWith("forest/")
                    || Math.abs(x) > 64 || y < -16 || y > 127 || Math.abs(z) > 64)
                throw new IllegalArgumentException("Invalid forest template or offset");
        }
        public BlockPos pivot(BlockPos origin) { return origin.offset(x, y, z); }
    }

    public record Site(String id, Bounds bounds, List<Piece> pieces, Version version) {
        public Site {
            if (!IDS.contains(id) || bounds == null || pieces.isEmpty() || pieces.size() > MAX_PIECES || version == null)
                throw new IllegalArgumentException("Invalid forest site " + id);
            pieces = List.copyOf(pieces);
            boolean inverseRain = version == Version.INVERSE_RAIN;
            if (inverseRain && (!id.equals("tree") || !bounds.equals(INVERSE_RAIN_BOUNDS) || pieces.size() != 49))
                throw new IllegalArgumentException("Incomplete inverse rain layout");
            var names = new HashSet<ResourceLocation>();
            for (var p : pieces) {
                if (!bounds.contains(p.x, p.y, p.z) || !names.add(p.template))
                    throw new IllegalArgumentException("Duplicate or out-of-bounds piece " + p.template);
                if (inverseRain != p.template.getPath().startsWith("forest/inverse_rain/"))
                    throw new IllegalArgumentException("Forest piece belongs to a different layout: " + p.template);
            }
        }

        public ResourceLocation colorKey() {
            return version == Version.INVERSE_RAIN ? INVERSE_RAIN_COLORS : ResourceLocation.parse("gensokyou:forest/" + id);
        }
    }
}
