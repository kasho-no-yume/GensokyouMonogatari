package com.bitsson.gensokyou.item;

import com.bitsson.gensokyou.registry.ModBlocks;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import java.util.Map;

/** A craftable, stateless layout selector. Placement creates the shared preview package only. */
public final class ModelRitualCoreItem extends BlockItem {
    private final int tier;
    public ModelRitualCoreItem(int tier, Properties properties) { super(ModBlocks.PACKED_RITUAL.get(), properties); this.tier = tier; }
    public ModelRitualLayout layout() { return ModelRitualLayout.chinkon(tier); }
    @Override public String getDescriptionId() { return "item.gensokyou." + (tier == 1 ? "chinkon_monument" : "chinkon_monument_t" + tier); }
    @Override public void registerBlocks(Map<Block, Item> blockToItemMap, Item item) { /* Do not replace packed_ritual's vanilla block-item mapping. */ }
}
