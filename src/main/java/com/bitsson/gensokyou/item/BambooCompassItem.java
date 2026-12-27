package com.bitsson.gensokyou.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

public final class BambooCompassItem extends Item {
    public BambooCompassItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.gensokyou.bamboo_compass.grove").withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.gensokyou.bamboo_compass.gate").withStyle(ChatFormatting.RED));
    }
}
