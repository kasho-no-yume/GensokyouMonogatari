package com.bitsson.gensokyou.item;

import com.bitsson.gensokyou.registry.ModDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import javax.annotation.Nullable;
import java.util.List;

/** A creative-only utility item whose marked block position travels with the stack. */
public final class JobMarkerItem extends Item {
    public JobMarkerItem(Properties properties) {
        super(properties);
    }

    @Nullable
    public static JobMarker marker(ItemStack stack) {
        return stack.get(ModDataComponents.JOB_MARKER.get());
    }

    public static void setMarker(ItemStack stack, JobMarker marker) {
        stack.set(ModDataComponents.JOB_MARKER.get(), marker);
    }

    public static void clearMarker(ItemStack stack) {
        stack.remove(ModDataComponents.JOB_MARKER.get());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        tooltip.add(Component.translatable("tooltip.gensokyou.job_marker.instructions")
                .withStyle(ChatFormatting.GRAY));
        JobMarker marker = marker(stack);
        if (marker != null) {
            tooltip.add(Component.translatable("tooltip.gensokyou.job_marker.position",
                            marker.dimension(), marker.pos().getX(), marker.pos().getY(),
                            marker.pos().getZ(), Component.translatable(
                                    "msg.gensokyou.job_marker.face." + marker.face().getSerializedName()))
                    .withStyle(ChatFormatting.AQUA));
        }
    }
}
