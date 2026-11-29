package com.bitsson.gensokyou.item;

import com.bitsson.gensokyou.registry.ModDataComponents;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Persistent eleven-slot loadout stored on a doll item: backpack slots 0-8,
 * main hand 9, and off hand 10. Values are copied at the API boundary so a
 * caller cannot mutate saved contents without producing and saving a new value.
 */
public final class DollInventory {
    public static final int BACKPACK_SIZE = 9;
    public static final int MAIN_HAND_SLOT = 9;
    public static final int OFF_HAND_SLOT = 10;
    public static final int SLOT_COUNT = 11;

    public static final DollInventory EMPTY = new DollInventory(
            java.util.Collections.nCopies(SLOT_COUNT, ItemStack.EMPTY));

    private static final Codec<List<ItemStack>> SLOTS_CODEC = ItemStack.OPTIONAL_CODEC.listOf()
            .validate(slots -> slots.size() == SLOT_COUNT
                    ? DataResult.success(slots)
                    : DataResult.error(() -> "Doll inventory must contain exactly " + SLOT_COUNT + " slots"));

    public static final Codec<DollInventory> CODEC = SLOTS_CODEC.xmap(DollInventory::new, DollInventory::copySlots);

    public static final StreamCodec<RegistryFriendlyByteBuf, DollInventory> STREAM_CODEC =
            ItemStack.OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list(SLOT_COUNT))
                    .map(DollInventory::new, DollInventory::copySlots);

    private final List<ItemStack> slots;

    private DollInventory(List<ItemStack> slots) {
        if (slots.size() != SLOT_COUNT) {
            throw new IllegalArgumentException("Doll inventory must contain exactly " + SLOT_COUNT + " slots");
        }
        this.slots = slots.stream().map(DollInventory::copyStack).toList();
    }

    public static boolean isLegalSlot(int slot) {
        return slot >= 0 && slot < SLOT_COUNT;
    }

    /** Reads the inventory from a doll item; an item without the component is empty. */
    public static DollInventory load(ItemStack doll) {
        requireDoll(doll);
        DollInventory inventory = doll.get(ModDataComponents.DOLL_INVENTORY.get());
        return inventory == null ? EMPTY : inventory;
    }

    /** Writes this immutable snapshot back to the doll item stack. */
    public void save(ItemStack doll) {
        requireDoll(doll);
        doll.set(ModDataComponents.DOLL_INVENTORY.get(), this);
    }

    public ItemStack get(int slot) {
        requireSlot(slot);
        return copyStack(slots.get(slot));
    }

    public DollInventory with(int slot, ItemStack stack) {
        requireSlot(slot);
        validateStack(stack);
        List<ItemStack> next = new ArrayList<>(copySlots());
        next.set(slot, copyStack(stack));
        return new DollInventory(next);
    }

    /** Exchanges a cursor/hand stack with one doll slot and reports the displaced stack. */
    public ExchangeResult exchange(int slot, ItemStack incoming) {
        return new ExchangeResult(with(slot, incoming), get(slot));
    }

    /** Swaps two doll slots. */
    public DollInventory swap(int first, int second) {
        requireSlot(first);
        requireSlot(second);
        if (first == second) {
            return this;
        }
        List<ItemStack> next = new ArrayList<>(copySlots());
        ItemStack temporary = next.get(first);
        next.set(first, next.get(second));
        next.set(second, temporary);
        return new DollInventory(next);
    }

    private List<ItemStack> copySlots() {
        return slots.stream().map(DollInventory::copyStack).toList();
    }

    private static ItemStack copyStack(ItemStack stack) {
        return stack == null || stack.isEmpty() ? ItemStack.EMPTY : stack.copy();
    }

    private static void validateStack(ItemStack stack) {
        if (stack == null) {
            throw new IllegalArgumentException("Doll inventory stack cannot be null");
        }
        if (!stack.isEmpty() && stack.getCount() > stack.getMaxStackSize()) {
            throw new IllegalArgumentException("Stack exceeds its maximum stack size");
        }
    }

    private static void requireSlot(int slot) {
        if (!isLegalSlot(slot)) {
            throw new IndexOutOfBoundsException("Illegal doll inventory slot: " + slot);
        }
    }

    private static void requireDoll(ItemStack doll) {
        if (doll == null || doll.isEmpty() || !(doll.getItem() instanceof DollItem)) {
            throw new IllegalArgumentException("Expected an orchestration doll item stack");
        }
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof DollInventory inventory)) {
            return false;
        }
        for (int i = 0; i < SLOT_COUNT; i++) {
            if (!ItemStack.matches(slots.get(i), inventory.slots.get(i))) {
                return false;
            }
        }
        return true;
    }

    @Override
    public int hashCode() {
        int hash = 1;
        for (ItemStack stack : slots) {
            int stackHash = stack.isEmpty() ? 0 : 31 * stack.getItem().hashCode()
                    + 17 * stack.getCount() + stack.getComponents().hashCode();
            hash = 31 * hash + stackHash;
        }
        return hash;
    }

    public record ExchangeResult(DollInventory inventory, ItemStack displaced) {
        public ExchangeResult {
            displaced = copyStack(displaced);
        }

        @Override
        public ItemStack displaced() {
            return copyStack(displaced);
        }
    }
}
