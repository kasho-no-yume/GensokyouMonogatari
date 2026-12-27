package com.bitsson.gensokyou.worldgen.forest;

import com.bitsson.gensokyou.registry.MechanismBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;

/** The three usable faces of the survey house, in site coordinates on both sides. */
public record InverseRainStation(BlockPos bridge, BlockPos lens, BlockPos archive) {
    public enum Control {
        BRIDGE, LENS, ARCHIVE;

        public Block block() {
            return switch (this) {
                case BRIDGE -> MechanismBlocks.BRIDGE.get();
                case LENS -> MechanismBlocks.LENS.get();
                case ARCHIVE -> MechanismBlocks.ARCHIVE.get();
            };
        }
        public boolean calibrated(int mask) { return this != ARCHIVE && (mask & (1 << ordinal())) != 0; }
    }

    public InverseRainStation {
        var bounds = ForestSiteManifest.INVERSE_RAIN_BOUNDS;
        for (var pos : new BlockPos[]{bridge, lens, archive})
            if (!bounds.contains(pos.getX(), pos.getY(), pos.getZ())) throw new IllegalArgumentException("Invalid station control");
        if (bridge.getX() >= lens.getX() || bridge.getZ() != lens.getZ() || bridge.getY() != lens.getY()
                || archive.getZ() >= bridge.getZ()) throw new IllegalArgumentException("Invalid survey station layout");
    }

    static InverseRainStation from(InverseRainAnchors anchors) {
        var controls = anchors.interact();
        var station = anchors.volumes().get("station");
        for (var key : new String[]{"bridge_calibration", "telescope", "archive", "guard_near", "guard_far", "station_return"}) {
            var p = controls.getOrDefault(key, anchors.feet().get(key));
            if (!station.contains(p.getX() + .5, p.getY(), p.getZ() + .5))
                throw new IllegalArgumentException("Anchor outside the survey station: " + key);
        }
        for (var lane : InverseRainSweep.values()) {
            if (!station.contains(lane.end - InverseRainSweep.RADIUS, lane.y - InverseRainSweep.RADIUS, lane.north)
                    || !station.contains(lane.start + InverseRainSweep.RADIUS, lane.y + InverseRainSweep.RADIUS, lane.south))
                throw new IllegalArgumentException("Sweep outside the survey station: " + lane);
        }
        var layout = new InverseRainStation(controls.get("bridge_calibration"), controls.get("telescope"), controls.get("archive"));
        if (anchors.feet().get("guard_near").getX() + .5 >= layout.split()
                || anchors.feet().get("guard_far").getX() + .5 <= layout.split())
            throw new IllegalArgumentException("Invalid survey guard perches");
        return layout;
    }

    double split() { return (bridge.getX() + lens.getX() + 1) * .5; }

    public Control control(BlockPos origin, BlockPos world) {
        var local = world.subtract(origin);
        if (local.equals(bridge)) return Control.BRIDGE;
        if (local.equals(lens)) return Control.LENS;
        return local.equals(archive) ? Control.ARCHIVE : null;
    }
}
