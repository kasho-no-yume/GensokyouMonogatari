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

    private ForestSiteManifest() {}

    public static List<Site> read(Reader reader) {
        JsonArray sites = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("sites");
        if (sites == null || sites.size() != IDS.size()) throw new IllegalArgumentException("Expected three forest sites");
        var result = new ArrayList<Site>();
        var ids = new HashSet<String>();
        var templates = new HashSet<ResourceLocation>();
        for (var element : sites) {
            JsonObject object = element.getAsJsonObject();
            String id = object.get("id").getAsString();
            if (!ids.add(id)) throw new IllegalArgumentException("Duplicate forest site " + id);
            JsonArray b = object.getAsJsonArray("bounds");
            if (b == null || b.size() != 6) throw new IllegalArgumentException("Expected six inclusive bounds");
            Bounds bounds = new Bounds(b.get(0).getAsInt(), b.get(1).getAsInt(), b.get(2).getAsInt(),
                    b.get(3).getAsInt(), b.get(4).getAsInt(), b.get(5).getAsInt());
            var pieces = new ArrayList<Piece>();
            for (var item : object.getAsJsonArray("pieces")) {
                var piece = item.getAsJsonObject();
                var template = ResourceLocation.parse(piece.get("template").getAsString());
                if (!templates.add(template)) throw new IllegalArgumentException("Duplicate forest template " + template);
                pieces.add(new Piece(template, piece.get("x").getAsInt(), piece.get("y").getAsInt(), piece.get("z").getAsInt()));
            }
            result.add(new Site(id, bounds, pieces));
        }
        return List.copyOf(result);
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

    public record Site(String id, Bounds bounds, List<Piece> pieces) {
        public Site {
            if (!IDS.contains(id) || bounds == null || pieces.isEmpty() || pieces.size() > MAX_PIECES)
                throw new IllegalArgumentException("Invalid forest site " + id);
            pieces = List.copyOf(pieces);
            for (var p : pieces) if (!bounds.contains(p.x, p.y, p.z))
                throw new IllegalArgumentException("Forest piece starts outside site bounds");
        }
    }
}
