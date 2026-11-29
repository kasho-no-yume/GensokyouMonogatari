package com.bitsson.gensokyou.worldgen.forest;

import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.function.Predicate;

/** Pure, deterministic siting; the height sampler must query terrain, never request chunks. */
public final class ForestSitePlan {
    public static final int APRON = 5;
    public static final int VEGETATION_MARGIN = 5;
    private static final int SITING_MARGIN = 24;
    private ForestSitePlan() {}

    @FunctionalInterface public interface GroundHeight { int at(int x, int z); }

    public static List<Placement> resolve(long seed, GensokyoLayout layout, List<ForestSiteManifest.Site> sites,
                                           GroundHeight terrain, int minY, int maxY) {
        return resolve(seed, layout, sites, terrain, minY, maxY, p -> true);
    }

    public static List<Placement> resolve(long seed, GensokyoLayout layout, List<ForestSiteManifest.Site> sites,
                                           GroundHeight terrain, int minY, int maxY, Predicate<Placement> verifyTerrain) {
        var placements = new ArrayList<Placement>();
        var heights = new HashMap<Long, Integer>();
        GroundHeight cached = (x, z) -> heights.computeIfAbsent(ChunkPos.asLong(x, z), k -> terrain.at(x, z));
        // A stable order makes manifest order immaterial. The former forest anchor remains Marisa's neighborhood.
        for (var site : sites.stream().sorted(Comparator.comparing(ForestSiteManifest.Site::id)).toList()) {
            int anchorX = switch (site.id()) { case "alice" -> -2160; case "marisa" -> -2500; default -> -2832; };
            int anchorZ = switch (site.id()) { case "alice" -> -784; case "marisa" -> -900; default -> -1008; };
            var candidates = new ArrayList<Candidate>();
            int search = site.id().equals("tree") ? 256 : 96;
            for (int dx = -search; dx <= search; dx += 32) for (int dz = -search; dz <= search; dz += 32) {
                int x = anchorX + dx, z = anchorZ + dz;
                var b = site.bounds();
                if (!inForest(layout, x + b.minX() - SITING_MARGIN, z + b.minZ() - SITING_MARGIN,
                        x + b.maxX() + SITING_MARGIN, z + b.maxZ() + SITING_MARGIN)) continue;
                int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
                var samples = new ArrayList<Integer>();
                for (int sx = 0; sx <= 4; sx++) for (int sz = 0; sz <= 4; sz++) {
                    int y = cached.at(x + b.minX() + (b.sizeX() - 1) * sx / 4,
                            z + b.minZ() + (b.sizeZ() - 1) * sz / 4);
                    low = Math.min(low, y); high = Math.max(high, y); samples.add(y);
                }
                samples.sort(Integer::compareTo);
                int floor = samples.get(samples.size() / 2);
                int cutFill = Math.max(floor - low, high - floor);
                if (low <= GensokyoLayout.SEA_LEVEL + 2 || cutFill > (site.id().equals("tree") ? 18 : 12)
                        || floor + b.minY() < minY || floor + b.maxY() >= maxY) continue;
                var candidate = new Placement(site, new BlockPos(x, floor, z));
                if (placements.stream().anyMatch(p -> p.overlaps(candidate, VEGETATION_MARGIN * 2))) continue;
                long mixed = mix(seed ^ ((long) x << 32) ^ (z & 0xFFFFFFFFL) ^ site.id().hashCode());
                double score = (high - low) * 4 + cutFill * 2 + Math.hypot(dx, dz) * .035
                        + (mixed & 0xFFFF) / 65536.0;
                candidates.add(new Candidate(candidate, score));
            }
            // Real generator verification can reject an analytic approximation without losing the site:
            // try the next ranked candidate instead of publishing an invalid target or silently omitting it.
            candidates.stream().sorted(Comparator.comparingDouble(Candidate::score)).map(Candidate::placement)
                    .filter(verifyTerrain).findFirst().ifPresent(placements::add);
        }
        return List.copyOf(placements);
    }

    private record Candidate(Placement placement, double score) {}

    private static long mix(long value) {
        value = (value ^ (value >>> 30)) * 0xBF58476D1CE4E5B9L;
        value = (value ^ (value >>> 27)) * 0x94D049BB133111EBL;
        return value ^ (value >>> 31);
    }

    private static boolean inForest(GensokyoLayout layout, int minX, int minZ, int maxX, int maxZ) {
        int nx = (maxX - minX + 15) / 16, nz = (maxZ - minZ + 15) / 16;
        for (int ix = 0; ix <= nx; ix++)
            for (int iz = 0; iz <= nz; iz++) {
                int x = Math.min(maxX, minX + ix * 16), z = Math.min(maxZ, minZ + iz * 16);
                if (layout.regionAt(x, z) != GensokyoLayout.Region.MAGIC_FOREST || layout.coastDistance(x, z) < 48) return false;
            }
        return layout.regionAt(maxX, maxZ) == GensokyoLayout.Region.MAGIC_FOREST;
    }

    public record Placement(ForestSiteManifest.Site site, BlockPos origin) {
        public Placement { origin = origin.immutable(); }
        public int minX() { return origin.getX() + site.bounds().minX(); }
        public int minY() { return origin.getY() + site.bounds().minY(); }
        public int minZ() { return origin.getZ() + site.bounds().minZ(); }
        public int maxX() { return origin.getX() + site.bounds().maxX(); }
        public int maxY() { return origin.getY() + site.bounds().maxY(); }
        public int maxZ() { return origin.getZ() + site.bounds().maxZ(); }
        public boolean column(int x, int z, int margin) {
            return x >= minX() - margin && x <= maxX() + margin && z >= minZ() - margin && z <= maxZ() + margin;
        }
        public boolean contains(BlockPos pos) {
            return column(pos.getX(), pos.getZ(), 0) && pos.getY() >= minY() && pos.getY() <= maxY();
        }
        public boolean intersects(ChunkPos chunk, int margin) {
            return chunk.getMinBlockX() <= maxX() + margin && chunk.getMaxBlockX() >= minX() - margin
                    && chunk.getMinBlockZ() <= maxZ() + margin && chunk.getMaxBlockZ() >= minZ() - margin;
        }
        public BoundingBox box() { return new BoundingBox(minX(), minY(), minZ(), maxX(), maxY(), maxZ()); }
        private boolean overlaps(Placement other, int margin) {
            return minX() - margin <= other.maxX() && maxX() + margin >= other.minX()
                    && minZ() - margin <= other.maxZ() && maxZ() + margin >= other.minZ();
        }
    }
}
