package com.bitsson.gensokyou.worldgen.human_village;

import java.util.List;

/** The original candidate is the stable id. U runs along the lane, V across it. */
public record VillageDistrict(long id, int x, int z, boolean quarter, int gap, int columns,
                              double outward, List<Integer> homes) {
    public VillageDistrict { homes = List.copyOf(homes); }

    public int worldX(int u, int v) { return x + (quarter ? v : u); }
    public int worldZ(int u, int v) { return z + (quarter ? u : v); }
    public int along(int px, int pz) { return quarter ? pz - z : px - x; }
    public int across(int px, int pz) { return quarter ? px - x : pz - z; }
    public int end() { return columns * 7 + 3; }
    public boolean peripheral() { return Math.hypot(x + 200, z - 100) > 200; }
}
