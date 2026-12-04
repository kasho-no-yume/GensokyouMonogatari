package com.bitsson.gensokyou.client.renderer;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

import java.util.List;

/** Local finite envelopes, independent of the current on/off mask (including fades). */
final class ModelRitualRenderBounds {
    static AABB lanterns(List<BlockPos> offsets, double haloHalf, double beaconHeight,
                         double goldRadius, double goldY) {
        // Ground glow is centered locally; an extra block also covers the core and rounding.
        AABB box = new AABB(-goldRadius - 1, Math.min(-1, goldY - 1), -goldRadius - 1,
                goldRadius + 1, Math.max(1, goldY + 1), goldRadius + 1);
        double halo = Math.sqrt(2) * haloHalf;
        for (BlockPos off : offsets) {
            double x = off.getX() + .5, y = off.getY(), z = off.getZ() + .5;
            box = box.minmax(new AABB(x - halo, y + .5 - halo, z - halo,
                    x + halo, Math.max(y + .5 + halo, y + .15 + beaconHeight), z + halo));
        }
        return box.inflate(.01);
    }

    private ModelRitualRenderBounds() {}
}
