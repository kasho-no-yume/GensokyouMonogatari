package com.bitsson.gensokyou.item;

import com.bitsson.gensokyou.registry.ModBlocks;
import com.bitsson.gensokyou.registry.ModDataComponents;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import javax.annotation.Nullable;
import java.util.Map;

/** Craftable ritual identity; upgrades retain item components and packages retain world-ledger state. */
public final class ModelRitualCoreItem extends BlockItem {
    public ModelRitualCoreItem(Properties properties) { super(ModBlocks.PACKED_RITUAL.get(), properties); }
    /** Read-only compatibility registrations for the formerly separate core item IDs. */
    public ModelRitualCoreItem(String layoutId, Properties properties) {
        this(properties.component(ModDataComponents.MODEL_RITUAL_LAYOUT.get(), ResourceLocation.fromNamespaceAndPath("gensokyou", layoutId)));
    }
    @Nullable public static ModelRitualLayout layout(ItemStack stack) {
        if (!(stack.getItem() instanceof ModelRitualCoreItem) || stack.has(ModDataComponents.RITUAL_MIGRATION.get())) return null;
        var id = stack.get(ModDataComponents.MODEL_RITUAL_LAYOUT.get());
        return id == null ? null : ModelRitualLayout.byId(id.toString());
    }
    @Override public String getDescriptionId() { return "item.gensokyou.model_ritual_core"; }
    @Override public String getDescriptionId(ItemStack stack) {
        var layout = layout(stack);
        return layout == null ? getDescriptionId() : "item." + layout.id().getNamespace() + "." + layout.id().getPath();
    }
    public static float modelVariant(ResourceLocation id) {
        return Integer.toUnsignedLong(id.toString().hashCode()) % 0xffffff + 1;
    }
    @Nullable @Override protected BlockState getPlacementState(BlockPlaceContext context) {
        return layout(context.getItemInHand()) == null ? null : super.getPlacementState(context);
    }
    @Override public void registerBlocks(Map<Block, Item> blockToItemMap, Item item) { /* Do not replace packed_ritual's vanilla block-item mapping. */ }
}
