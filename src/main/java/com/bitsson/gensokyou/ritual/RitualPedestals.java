package com.bitsson.gensokyou.ritual;

import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import net.minecraft.core.BlockPos;
import java.util.List;

/** Model offering positions in authored logical slot order, shared by business and automation. */
public final class RitualPedestals {
    private RitualPedestals() {}
    public static List<BlockPos> positions(RitualMatch match) {
        return ModelRitualLayout.forMatch(match).pedestalPositions(match.anchorPos());
    }
    public static List<BlockPos> offsets(ModelRitualLayout layout) {
        return layout.pedestalPositions(BlockPos.ZERO);
    }
}
