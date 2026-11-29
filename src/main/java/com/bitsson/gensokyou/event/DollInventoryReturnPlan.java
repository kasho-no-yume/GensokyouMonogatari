package com.bitsson.gensokyou.event;

import com.bitsson.gensokyou.item.DollInventory;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Pure staged transfer so inventory and doll contents can be committed together. */
final class DollInventoryReturnPlan {
    private static final int PLAYER_SLOT_LIMIT = 64;

    private final DollInventory dollInventory;
    private final List<ItemStack> playerInventory;
    private final int movedCount;

    private DollInventoryReturnPlan(DollInventory dollInventory, List<ItemStack> playerInventory,
                                    int movedCount) {
        this.dollInventory = dollInventory;
        this.playerInventory = copy(playerInventory);
        this.movedCount = movedCount;
    }

    static DollInventoryReturnPlan create(DollInventory doll, List<ItemStack> playerInventory) {
        ArrayList<ItemStack> stagedPlayer = new ArrayList<>(copy(playerInventory));
        DollInventory stagedDoll = doll;
        int moved = 0;

        for (int dollSlot = 0; dollSlot < DollInventory.SLOT_COUNT; dollSlot++) {
            ItemStack original = stagedDoll.get(dollSlot);
            if (original.isEmpty()) continue;

            ItemStack remaining = original.copy();
            // Prefer merging into compatible partial stacks, preserving components.
            for (int playerSlot = 0; playerSlot < stagedPlayer.size() && !remaining.isEmpty(); playerSlot++) {
                ItemStack present = stagedPlayer.get(playerSlot);
                if (present.isEmpty() || !ItemStack.isSameItemSameComponents(present, remaining)) continue;
                int limit = Math.min(PLAYER_SLOT_LIMIT, present.getMaxStackSize());
                int count = Math.min(remaining.getCount(), Math.max(0, limit - present.getCount()));
                if (count == 0) continue;
                stagedPlayer.set(playerSlot, present.copyWithCount(present.getCount() + count));
                remaining.shrink(count);
                moved += count;
            }

            // Then use empty player-inventory slots. Anything that still does not
            // fit remains in this doll slot; nothing is dropped or discarded.
            for (int playerSlot = 0; playerSlot < stagedPlayer.size() && !remaining.isEmpty(); playerSlot++) {
                if (!stagedPlayer.get(playerSlot).isEmpty()) continue;
                int count = Math.min(remaining.getCount(),
                        Math.min(PLAYER_SLOT_LIMIT, remaining.getMaxStackSize()));
                stagedPlayer.set(playerSlot, remaining.copyWithCount(count));
                remaining.shrink(count);
                moved += count;
            }

            stagedDoll = stagedDoll.with(dollSlot, remaining);
        }
        return new DollInventoryReturnPlan(stagedDoll, stagedPlayer, moved);
    }

    DollInventory dollInventory() {
        return dollInventory;
    }

    List<ItemStack> playerInventory() {
        return copy(playerInventory);
    }

    int movedCount() {
        return movedCount;
    }

    private static List<ItemStack> copy(List<ItemStack> items) {
        return items.stream().map(stack -> stack.isEmpty() ? ItemStack.EMPTY : stack.copy()).toList();
    }
}
