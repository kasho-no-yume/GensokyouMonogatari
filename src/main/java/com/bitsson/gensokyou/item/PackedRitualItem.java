package com.bitsson.gensokyou.item;

import com.bitsson.gensokyou.registry.ModDataComponents;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import javax.annotation.Nullable;

import java.util.List;

public final class PackedRitualItem extends BlockItem {
    public PackedRitualItem(Block block, Properties properties) { super(block, properties); }

    /** Appearance only: the world ledger still owns the representation, version and restore permission. */
    @Nullable public static ModelRitualLayout displayLayout(ItemStack stack) {
        if (!(stack.getItem() instanceof PackedRitualItem)) return null;
        var token = stack.get(ModDataComponents.RITUAL_MIGRATION.get());
        if (token == null) return null;
        var destination = stack.get(ModDataComponents.MODEL_RITUAL_LAYOUT.get());
        if (destination != null) return com.bitsson.gensokyou.ritual.migration.RitualCoreUpgrade.targetLayout(token, destination);
        return ModelRitualLayout.all().stream()
                .filter(layout -> layout.pattern().equals(token.pattern()) && layout.level() == token.level())
                .findFirst().orElse(null);
    }

    @Override public String getDescriptionId(ItemStack stack) {
        var layout = displayLayout(stack);
        return layout == null ? super.getDescriptionId(stack) : "item." + layout.id().getNamespace() + "." + layout.id().getPath();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, context, lines, flag);
        var token = stack.get(ModDataComponents.RITUAL_MIGRATION.get());
        if (token != null) {
            lines.add(Component.translatable("tooltip.gensokyou.packed_ritual.contents",
                    Component.translatable("jei." + token.pattern().getNamespace() + ".ritual." + token.pattern().getPath()),
                    displayLayout(stack) == null ? token.level() : displayLayout(stack).level()));
        }
    }
}
