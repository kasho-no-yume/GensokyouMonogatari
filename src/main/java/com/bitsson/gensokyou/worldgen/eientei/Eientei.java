package com.bitsson.gensokyou.worldgen.eientei;

import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.registry.LandmarkBlocks;
import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.bitsson.gensokyou.worldgen.TiledLandmarkFeature;
import com.google.gson.Gson;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Shared local coordinates for the terrain, interaction targets and story encounter volumes. */
public final class Eientei {
    private static final GensokyoLayout.Region REGION = GensokyoLayout.Region.BAMBOO;
    public static final BlockPos ORIGIN = new BlockPos(REGION.landmarkX(), REGION.landmarkY(), REGION.landmarkZ());
    public static final BlockPos SOUTH_GATE = ORIGIN.south(218);
    public static final BlockPos APPROACH = SOUTH_GATE.south(20);
    static final Plan PLAN = readPlan();
    private static final BlockPos MIN = world(PLAN.minimum);
    private static final List<BoundingBox> TRIALS = PLAN.excavations.stream().map(c -> bounds(c).inflatedBy(1)).toList();

    record Plan(int[] origin, int[] minimum, int[] size, int tile, List<int[]> excavations,
                Map<String, int[]> arenas, Map<String, int[]> outdoors, List<Gate> gates,
                List<Key> keys, List<TiledLandmarkFeature.Chest> chests) {}
    record Gate(String name, int tier, int[] front, int[] back, String requires) {}
    record Key(int x, int y, int z, String puzzle, int value) {}

    private Eientei() {}

    private static Plan readPlan() {
        try (var reader = new InputStreamReader(Objects.requireNonNull(Eientei.class.getResourceAsStream(
                "/data/gensokyou/eientei/layout.json")), StandardCharsets.UTF_8)) {
            var plan = new Gson().fromJson(reader, Plan.class);
            var min = world(plan.minimum);
            if (!new BlockPos(plan.origin[0], plan.origin[1], plan.origin[2]).equals(ORIGIN)
                    || min.getX() != GensokyoLayout.EIENTEI_MIN_X || min.getZ() != GensokyoLayout.EIENTEI_MIN_Z
                    || min.getX()+plan.size[0]-1 != GensokyoLayout.EIENTEI_MAX_X
                    || min.getZ()+plan.size[2]-1 != GensokyoLayout.EIENTEI_MAX_Z
                    || plan.tile <= 0 || plan.tile % 16 != 0 || plan.size[0] % plan.tile != 0 || plan.size[2] % plan.tile != 0) {
                throw new IllegalStateException("Eientei: terrain, structure tiles and GLC2 must align");
            }
            return plan;
        } catch (IOException e) {
            throw new IllegalStateException("Could not read Eientei plan", e);
        }
    }

    public static TiledLandmarkFeature feature() {
        return new TiledLandmarkFeature("eientei", ORIGIN, MIN, PLAN.size, PLAN.tile, PLAN.excavations, PLAN.chests);
    }

    static BlockPos world(int[] a) {
        return ORIGIN.offset(a[0], a[1], a[2]);
    }

    private static BoundingBox bounds(int[] a) {
        return BoundingBox.fromCorners(world(a), ORIGIN.offset(a[3], a[4], a[5]));
    }

    /** Inclusive air volume, first layer at the players' feet. */
    public static BoundingBox arena(String id) {
        return bounds(Objects.requireNonNull(PLAN.arenas.getOrDefault(id, PLAN.outdoors.get(id)), id));
    }

    /** Four disjoint side panels and a lid just outside the playable air; floor is permanent. */
    public static List<BoundingBox> barrierPanels(String id) {
        var b = bounds(Objects.requireNonNull(PLAN.outdoors.get(id), id));
        int x = b.minX()-1, z = b.minZ()-1, y = b.minY();
        int u = b.maxX()+1, v = b.maxZ()+1, h = b.maxY();
        return List.of(new BoundingBox(x, y, z, u, h, z), new BoundingBox(x, y, v, u, h, v),
                new BoundingBox(x, y, z+1, x, h, v-1), new BoundingBox(u, y, z+1, u, h, v-1),
                new BoundingBox(x, h+1, z, u, h+1, v));
    }

    public static BlockPos threshold(String id) {
        return world(PLAN.gates.stream().filter(g -> g.name.equals(id)).findFirst().orElseThrow().front).south(3).above();
    }

    static boolean inBounds(Level level, BlockPos pos) {
        return HakureiShrineLandmark.isGensokyo(level) && GensokyoLayout.inEientei(pos.getX(), pos.getZ(), 0)
                && pos.getY() >= MIN.getY() && pos.getY() < MIN.getY()+PLAN.size[1];
    }

    /** The continuous garden pavement distinguishes generated columns from old natural bamboo. */
    public static boolean protects(Level level, BlockPos pos) {
        if (!inBounds(level, pos) || !level.hasChunkAt(pos)) return false;
        if (pos.getY() < ORIGIN.getY() && TRIALS.stream().noneMatch(b -> b.isInside(pos))) return false;
        return LandmarkBlocks.contains(level.getBlockState(pos.atY(ORIGIN.getY())));
    }
}
