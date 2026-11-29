package com.bitsson.gensokyou.event;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.item.JobMarker;
import com.bitsson.gensokyou.item.JobMarkerItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Captures container-face clicks without opening or changing the container. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class JobMarkerEvents {
    private JobMarkerEvents() {
    }

    @SubscribeEvent
    public static void onContainerRightClick(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        InteractionHand markerHand = markerHand(player, event.getHand());
        if (markerHand == null) {
            return;
        }

        BlockPos pos = event.getPos();
        BlockEntity blockEntity = event.getLevel().getBlockEntity(pos);
        if (!(blockEntity instanceof Container)) {
            return;
        }

        Direction face = event.getFace();
        if (face == null) {
            return;
        }

        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (event.getLevel().isClientSide()) {
            return;
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }

        var stack = player.getItemInHand(markerHand);
        JobMarker current = JobMarkerItem.marker(stack);
        if (current != null && !player.isShiftKeyDown()) {
            player.displayClientMessage(
                    Component.translatable("msg.gensokyou.job_marker.already_marked"), true);
            return;
        }

        JobMarkerItem.setMarker(stack, new JobMarker(
                event.getLevel().dimension().location(), pos, face));
        String message = current == null
                ? "msg.gensokyou.job_marker.saved"
                : "msg.gensokyou.job_marker.overwritten";
        serverPlayer.displayClientMessage(Component.translatable(message,
                event.getLevel().dimension().location(), pos.getX(), pos.getY(), pos.getZ(),
                Component.translatable("msg.gensokyou.job_marker.face." + face.getSerializedName())), true);
    }

    private static InteractionHand markerHand(Player player, InteractionHand eventHand) {
        if (player.getItemInHand(eventHand).getItem() instanceof JobMarkerItem) {
            return eventHand;
        }
        InteractionHand otherHand = eventHand == InteractionHand.MAIN_HAND
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        return player.getItemInHand(otherHand).getItem() instanceof JobMarkerItem
                ? otherHand : null;
    }
}
