package com.bitsson.gensokyou.ritual;

import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import net.minecraft.core.BlockPos;
import java.util.List;

/** Candle positions share the model slot order used by the server mask and client animation. */
public final class BousenLanterns {
    private BousenLanterns() {}
    public static List<BlockPos> positions(RitualMatch match) {
        return offsets(ModelRitualLayout.forMatch(match)).stream().map(match.anchorPos()::offset).toList();
    }
    /** Model candles occupy the block directly above each authored support slot, in logical slot order. */
    public static List<BlockPos> offsets(ModelRitualLayout layout) {
        return layout.slotOrder().stream()
                .map(layout::slot)
                .map(slot -> slot.cell().above())
                .toList();
    }

}
