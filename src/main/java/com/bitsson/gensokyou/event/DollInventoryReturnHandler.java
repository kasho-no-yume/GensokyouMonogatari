package com.bitsson.gensokyou.event;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.item.DollItem;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;

/** Server-authoritative retrieval of an idle doll's carried inventory. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class DollInventoryReturnHandler {
    private DollInventoryReturnHandler() {}

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getLevel().isClientSide || event.isCanceled()
                || !event.getEntity().isShiftKeyDown()
                || !(event.getEntity() instanceof ServerPlayer player)
                || player.hasInfiniteMaterials()) {
            return;
        }

        ItemStack doll = player.getItemInHand(event.getHand());
        if (doll.isEmpty() || doll.getCount() != 1 || !(doll.getItem() instanceof DollItem)) return;

        var items = player.getInventory().items;
        var originalPlayerInventory = items.stream()
                .map(stack -> stack.isEmpty() ? ItemStack.EMPTY : stack.copy()).toList();
        var originalDollInventory = DollItem.inventory(doll);
        DollInventoryReturnPlan plan = DollInventoryReturnPlan.create(
                originalDollInventory, originalPlayerInventory);
        if (plan.movedCount() == 0) return;

        try {
            // Commit source and destination on the server thread as one staged operation.
            DollItem.saveInventory(doll, plan.dollInventory());
            var updated = new ArrayList<>(plan.playerInventory());
            // For a main-hand doll the source stack aliases a slot in this inventory.
            // Keep its newly-cleared data component when committing the staged snapshot.
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i) == doll) updated.set(i, doll.copy());
            }
            for (int i = 0; i < items.size(); i++) items.set(i, updated.get(i));
            player.getInventory().setChanged();
        } catch (RuntimeException commitFailure) {
            // Restore both sides if a commit unexpectedly fails; never drop overflow.
            DollItem.saveInventory(doll, originalDollInventory);
            for (int i = 0; i < items.size(); i++) items.set(i, originalPlayerInventory.get(i));
            player.getInventory().setChanged();
            throw commitFailure;
        }

        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }
}
