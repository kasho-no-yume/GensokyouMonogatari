package com.bitsson.gensokyou.item;

import com.bitsson.gensokyou.registry.ModDataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;

import java.util.List;

public final class PackedRitualItem extends BlockItem {
    public PackedRitualItem(Block block, Properties properties) { super(block, properties); }
    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, context, lines, flag);
        var token = stack.get(ModDataComponents.RITUAL_MIGRATION.get());
        if (token != null) {
            lines.add(Component.translatable("tooltip.gensokyou.packed_ritual.contents",
                    Component.translatable("jei." + token.pattern().getNamespace() + ".ritual." + token.pattern().getPath()), token.level()));
        }
    }
}
