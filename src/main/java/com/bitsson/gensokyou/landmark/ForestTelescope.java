package com.bitsson.gensokyou.landmark;

import com.bitsson.gensokyou.worldgen.forest.ForestSites;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.Optional;
import java.util.function.Function;

/** Fixed forest telescope geometry. Site lookup is metadata only, never a world/chunk query. */
public final class ForestTelescope {
    public static final String MARISA_SITE = "marisa";
    public static final String TREE_SITE = "tree";
    public static final double HALF_FIELD_DEGREES = 14.0;
    public static final double MAX_USE_DISTANCE_SQUARED = 64.0;

    private ForestTelescope() {}

    public static BlockPos position(BlockPos marisaOrigin) {
        return marisaOrigin.offset(3, 7, 0);
    }

    /** Only the original attic marker may reveal the already validated, same-forest tree. */
    public static Optional<BlockPos> target(BlockPos telescope,
                                             Function<String, Optional<BlockPos>> origins) {
        return origins.apply(MARISA_SITE)
                .filter(origin -> position(origin).equals(telescope))
                .flatMap(origin -> origins.apply(TREE_SITE));
    }

    /** The eye and its silhouette come from one confirmed instance, even before the first tree chunk loads. */
    public static Optional<Sight> observe(ServerLevel level, BlockPos telescope) {
        return target(telescope, id -> ForestSites.origin(level, id)).map(origin -> ForestSites.inverseRainAnchors(level)
                .map(anchors -> new Sight(origin.offset(anchors.fx().get("bearing")), true))
                .orElseGet(() -> legacySight(origin)));
    }

    public record Sight(BlockPos focus, boolean inverseRain) {}

    private static Sight legacySight(BlockPos origin) { return new Sight(origin.above(75), false); }

    public static Bearing bearing(BlockPos telescope, BlockPos treeOrigin) {
        return bearing(telescope, legacySight(treeOrigin));
    }

    public static Bearing bearing(BlockPos telescope, Sight sight) {
        var focus = sight.focus();
        double dx = (double) focus.getX() - telescope.getX();
        double dz = (double) focus.getZ() - telescope.getZ();
        double dy = focus.getY() - (telescope.getY() + 0.5);
        return new Bearing(wrap(Math.toDegrees(Math.atan2(-dx, dz))),
                -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
    }

    public static double wrap(double angle) {
        double result = angle % 360.0;
        return result >= 180.0 ? result - 360.0 : result < -180.0 ? result + 360.0 : result;
    }

    public record Bearing(double yaw, double pitch) {
        public double yawOffset(double viewYaw) { return wrap(yaw - viewYaw); }
        public double pitchOffset(double viewPitch) { return pitch - viewPitch; }

        public boolean visible(double viewYaw, double viewPitch) {
            return Double.isFinite(viewYaw) && Double.isFinite(viewPitch)
                    && Math.abs(yawOffset(viewYaw)) < HALF_FIELD_DEGREES
                    && Math.abs(pitchOffset(viewPitch)) < HALF_FIELD_DEGREES;
        }
    }
}
