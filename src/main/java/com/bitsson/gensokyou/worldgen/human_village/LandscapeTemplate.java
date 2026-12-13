package com.bitsson.gensokyou.worldgen.human_village;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Versioned, registry-free colored voxels. Standing pads are real surface blocks in the template. */
public record LandscapeTemplate(String kind, int width, int height, int depth, List<Cell> cells) {
    public static final String FILE = "village_landscape/v1/templates.json";
    public record Cell(int x, int y, int z, String part, boolean solid) {}
    record Bounds(int minX, int minZ, int maxX, int maxZ) {}

    public LandscapeTemplate {
        cells = List.copyOf(cells);
        if (width < 1 || depth < 1 || height < 1 || cells.isEmpty()) throw new IllegalArgumentException("Empty " + kind);
        var seen = new HashSet<Integer>();
        for (var c : cells) {
            int u = c.x + width/2, v = c.z + depth/2;
            if (u < 0 || v < 0 || u >= width || v >= depth || c.y < 0 || c.y >= height
                    || !seen.add((c.y * depth + v) * width + u)) throw new IllegalArgumentException("Invalid " + kind + " " + c);
        }
    }

    Bounds bounds(VillageLandscape.Piece p) {
        int x1 = p.worldX(-width/2, -depth/2), z1 = p.worldZ(-width/2, -depth/2);
        int x2 = p.worldX((width-1)/2, (depth-1)/2), z2 = p.worldZ((width-1)/2, (depth-1)/2);
        return new Bounds(Math.min(x1,x2), Math.min(z1,z2), Math.max(x1,x2), Math.max(z1,z2));
    }

    public boolean tree() { return kind.equals("tree") || kind.equals("rest_tree"); }
    public boolean node() { return switch (kind) { case "well", "jizo", "rest_tree", "stall" -> true; default -> false; }; }
    int layer() { return switch (kind) { case "household" -> 1; case "plants" -> 2; default -> 0; }; }

    private static final class Library {
        static final Map<String, LandscapeTemplate> V1 = load();
        static Map<String, LandscapeTemplate> load() {
            try (var stream = LandscapeTemplate.class.getResourceAsStream("/data/gensokyou/" + FILE);
                 var reader = new InputStreamReader(Objects.requireNonNull(stream), StandardCharsets.UTF_8)) {
                return read(reader);
            } catch (IOException ex) { throw new IllegalStateException(ex); }
        }
    }

    static Map<String, LandscapeTemplate> read(Reader reader) {
        return new Gson().fromJson(reader, new TypeToken<Map<String, LandscapeTemplate>>() {}.getType());
    }

    public static LandscapeTemplate get(String key) {
        var template = Library.V1.get(key);
        if (template == null) throw new IllegalArgumentException("Unknown landscape template " + key);
        return template;
    }
}
