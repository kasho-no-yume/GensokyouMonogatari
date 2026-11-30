package com.bitsson.gensokyou.item;

import com.bitsson.gensokyou.registry.ModBlocks;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import java.util.Map;

/** A craftable, stateless layout selector. Placement creates the shared preview package only. */
public final class ModelRitualCoreItem extends BlockItem {
    private final String layoutId;
    public ModelRitualCoreItem(int tier, Properties properties) { this(tier == 1 ? "chinkon_monument" : "chinkon_monument_t" + tier, properties); }
    public ModelRitualCoreItem(String layoutId, Properties properties) { super(ModBlocks.PACKED_RITUAL.get(), properties); this.layoutId = layoutId; }
    public ModelRitualLayout layout() { return java.util.Objects.requireNonNull(ModelRitualLayout.byId("gensokyou:" + layoutId)); }
    @Override public String getDescriptionId() { return "item.gensokyou." + layoutId; }
    @Override public void registerBlocks(Map<Block, Item> blockToItemMap, Item item) { /* Do not replace packed_ritual's vanilla block-item mapping. */ }
}
