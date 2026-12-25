package com.bitsson.gensokyou.worldgen.scarlet;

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

/** The fixed, unrotated GLC2 instance. Both sides use the same packaged interaction marks. */
public final class ScarletMansion {
    private static final GensokyoLayout.Region REGION = GensokyoLayout.Region.SCARLET_MANSION;
    public static final BlockPos ORIGIN = new BlockPos(REGION.landmarkX(), REGION.landmarkY(), REGION.landmarkZ());
    static final Plan PLAN = readPlan();
    static final BlockPos MIN = world(PLAN.minimum);
    private static final List<BoundingBox> CELLARS = PLAN.excavations.stream().map(c -> bounds(c).inflatedBy(1)).toList();

    record Plan(int[] origin, int[] minimum, int[] size, int tile, List<int[]> excavations,
                Map<String, int[]> arenas, List<Gate> gates, List<Key> keys, List<TiledLandmarkFeature.Chest> chests) {}
    record Key(int x, int y, int z, String puzzle, int value) {}
    record Gate(String name, int tier, int[] front, int[] back, String requires) {}

    private ScarletMansion() {}

    public static TiledLandmarkFeature feature() {
        return new TiledLandmarkFeature("scarlet", ORIGIN, MIN, PLAN.size, PLAN.tile, PLAN.excavations, PLAN.chests);
    }

    private static Plan readPlan() {
        try (var reader = new InputStreamReader(Objects.requireNonNull(ScarletMansion.class.getResourceAsStream(
                "/data/gensokyou/scarlet_mansion/layout.json")), StandardCharsets.UTF_8)) {
            Plan plan = new Gson().fromJson(reader, Plan.class);
            var min = world(plan.minimum);
            if (!new BlockPos(plan.origin[0], plan.origin[1], plan.origin[2]).equals(ORIGIN)
                    || min.getX() != GensokyoLayout.SCARLET_MIN_X || min.getZ() != GensokyoLayout.SCARLET_MIN_Z
                    || min.getX() + plan.size[0] - 1 != GensokyoLayout.SCARLET_MAX_X
                    || min.getZ() + plan.size[2] - 1 != GensokyoLayout.SCARLET_MAX_Z
                    || plan.tile <= 0 || plan.tile % 16 != 0 || plan.size[0] % plan.tile != 0 || plan.size[2] % plan.tile != 0) {
                throw new IllegalStateException("Scarlet Mansion: terrain, template and GLC2 origins must match");
            }
            return plan;
        } catch (IOException e) {
            throw new IllegalStateException("Could not read Scarlet Mansion", e);
        }
    }

    static BlockPos world(int[] pos) {
        return ORIGIN.offset(pos[0], pos[1], pos[2]);
    }

    static BoundingBox bounds(int[] b) {
        return BoundingBox.fromCorners(world(b), ORIGIN.offset(b[3], b[4], b[5]));
    }

    /** Inclusive, obstruction-free encounter volume; the first block layer is at player feet. */
    public static BoundingBox arena(String id) {
        return bounds(Objects.requireNonNull(PLAN.arenas.get(id), id));
    }

    public static BlockPos threshold(String id) {
        return world(PLAN.gates.stream().filter(g -> g.name.equals(id)).findFirst().orElseThrow().front).south(3).above();
    }

    public static boolean inBounds(Level level, BlockPos pos) {
        return HakureiShrineLandmark.isGensokyo(level) && GensokyoLayout.inScarletCourt(pos.getX(), pos.getZ(), 0)
                && pos.getY() >= MIN.getY() && pos.getY() < MIN.getY() + PLAN.size[1];
    }

    /** Every generated column has a continuous landmark floor. Leave older, natural chunks editable. */
    public static boolean protects(Level level, BlockPos pos) {
        if (!inBounds(level, pos) || !level.hasChunkAt(pos)) return false;
        if (pos.getY() < ORIGIN.getY() && CELLARS.stream().noneMatch(b -> b.isInside(pos))) {
            return false;
        }
        return LandmarkBlocks.contains(level.getBlockState(pos.atY(ORIGIN.getY())));
    }
}
