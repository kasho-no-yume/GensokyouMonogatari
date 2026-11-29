package com.bitsson.gensokyou.item;

import com.bitsson.gensokyou.registry.ModDataComponents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

/** Unique, portable orchestration doll with its own inventory and visual identity. */
public final class DollItem extends Item {
    public DollItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    @Override
    public ItemStack getDefaultInstance() {
        ItemStack stack = super.getDefaultInstance();
        identity(stack);
        DollInventory.EMPTY.save(stack);
        return stack;
    }

    /** Returns the stable id, lazily initializing legacy/command-created dolls. */
    public static UUID uuid(ItemStack doll) {
        return identity(doll).id();
    }

    /** Returns the persistent appearance seed, lazily initializing if absent. */
    public static long appearanceSeed(ItemStack doll) {
        return identity(doll).appearanceSeed();
    }

    public static DollInventory inventory(ItemStack doll) {
        return DollInventory.load(doll);
    }

    public static ItemStack getSlot(ItemStack doll, int slot) {
        return inventory(doll).get(slot);
    }

    public static void saveInventory(ItemStack doll, DollInventory inventory) {
        inventory.save(doll);
    }

    /** Replaces one slot and persists the updated inventory. */
    public static void setSlot(ItemStack doll, int slot, ItemStack contents) {
        inventory(doll).with(slot, contents).save(doll);
    }

    /** Exchanges an external cursor/hand stack with a doll slot and returns the displaced stack. */
    public static ItemStack exchangeSlot(ItemStack doll, int slot, ItemStack incoming) {
        DollInventory.ExchangeResult result = inventory(doll).exchange(slot, incoming);
        result.inventory().save(doll);
        return result.displaced();
    }

    /** Swaps two slots on the doll item and persists the result. */
    public static void swapSlots(ItemStack doll, int first, int second) {
        inventory(doll).swap(first, second).save(doll);
    }

    private static DollIdentity identity(ItemStack doll) {
        if (doll == null || doll.isEmpty() || !(doll.getItem() instanceof DollItem)) {
            throw new IllegalArgumentException("Expected an orchestration doll item stack");
        }
        DollIdentity identity = doll.get(ModDataComponents.DOLL_IDENTITY.get());
        if (identity == null) {
            identity = new DollIdentity(UUID.randomUUID(), java.util.concurrent.ThreadLocalRandom.current().nextLong());
            doll.set(ModDataComponents.DOLL_IDENTITY.get(), identity);
        }
        return identity;
    }
}
