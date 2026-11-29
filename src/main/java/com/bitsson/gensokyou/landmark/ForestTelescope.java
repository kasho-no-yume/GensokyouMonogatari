package com.bitsson.gensokyou.landmark;

import net.minecraft.core.BlockPos;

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

    /** Aim at the broken upper bole, below the two lightning forks in the tree blueprint. */
    public static Bearing bearing(BlockPos telescope, BlockPos treeOrigin) {
        double dx = (double) treeOrigin.getX() - telescope.getX();
        double dz = (double) treeOrigin.getZ() - telescope.getZ();
        double dy = (double) treeOrigin.getY() + 75.0 - (telescope.getY() + 0.5);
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
