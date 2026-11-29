package com.bitsson.gensokyou.ritual.doll;

import java.util.function.Predicate;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/** Stage both inventories before writing either. Only use with synchronous, trusted storage. */
final class DollTransfer {
    private DollTransfer() {}

    static boolean move(Container source, int fromSlots, Container destination, int toSlots,
                        Predicate<ItemStack> filter, int amount) {
        if (amount < 1 || source == destination) return false;
        ItemStack[] from = snapshot(source, fromSlots), to = snapshot(destination, toSlots);
        int remaining = amount;
        for (int s = 0; s < from.length && remaining > 0; s++) {
            ItemStack input = from[s];
            if (input.isEmpty() || !filter.test(input)) continue;
            // Fill compatible partial stacks first; distinct components never get merged.
            for (int pass = 0; pass < 2; pass++) {
                for (int d = 0; d < to.length && remaining > 0 && !input.isEmpty(); d++) {
                    ItemStack dest = to[d];
                    if (dest.isEmpty() != (pass == 1) || !destination.canPlaceItem(d, input)) continue;
                    if (!dest.isEmpty() && !ItemStack.isSameItemSameComponents(dest, input)) continue;
                    int count = Math.min(Math.min(remaining, input.getCount()), destination.getMaxStackSize(input) - dest.getCount());
                    if (count <= 0) continue;
                    to[d] = input.copyWithCount(dest.getCount() + count);
                    input.shrink(count);
                    remaining -= count;
                }
            }
        }
        if (remaining != 0) return false;
        commit(source, from);
        commit(destination, to);
        return true;
    }

    private static ItemStack[] snapshot(Container c, int size) {
        ItemStack[] result = new ItemStack[size];
        for (int i = 0; i < size; i++) result[i] = c.getItem(i).copy();
        return result;
    }

    private static void commit(Container c, ItemStack[] staged) {
        for (int i = 0; i < staged.length; i++) {
            if (!ItemStack.matches(c.getItem(i), staged[i])) c.setItem(i, staged[i]);
        }
        c.setChanged();
    }
}
