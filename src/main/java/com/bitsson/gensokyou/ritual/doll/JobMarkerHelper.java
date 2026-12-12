package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.item.JobMarker;
import com.bitsson.gensokyou.item.JobMarkerItem;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;

import java.util.Optional;

/** Resolves the held job marker to a block offset relative to an editor core. */
public final class JobMarkerHelper {
    private JobMarkerHelper() {
    }

    /** Main hand wins when it has a marker for the current dimension; otherwise checks off hand. */
    public static Optional<BlockPos> heldOffset(Player player, BlockPos corePos) {
        return heldMarker(player).map(marker -> marker.pos().subtract(corePos).immutable());
    }

    public static Optional<DollWorldTarget> heldTarget(Player player) {
        if (player == null) return Optional.empty();
        JobMarker marker = JobMarkerItem.marker(player.getMainHandItem());
        if (marker == null) marker = JobMarkerItem.marker(player.getOffhandItem());
        return marker == null ? Optional.empty() : Optional.of(new DollWorldTarget(marker.dimension(), marker.pos(), marker.face()));
    }

    private static Optional<JobMarker> heldMarker(Player player) {
        var dimension = player.level().dimension().location();
        JobMarker main = JobMarkerItem.marker(player.getMainHandItem());
        if (main != null && main.dimension().equals(dimension)) {
            return Optional.of(main);
        }
        JobMarker off = JobMarkerItem.marker(player.getOffhandItem());
        if (off != null && off.dimension().equals(dimension)) {
            return Optional.of(off);
        }
        return Optional.empty();
    }
}
