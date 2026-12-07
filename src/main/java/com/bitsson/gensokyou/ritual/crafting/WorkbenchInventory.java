package com.bitsson.gensokyou.ritual.crafting;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeInput;
import net.neoforged.neoforge.items.ItemStackHandler;

/** Only input slots are visible to recipe matching. Slot 81 is persistent output. */
public class WorkbenchInventory extends ItemStackHandler implements RecipeInput {
    public static final int RESULT = 81;
    public WorkbenchInventory() { super(82); }
    @Override public ItemStack getItem(int index) { return getStackInSlot(index); }
    @Override public int size() { return 81; }
    @Override public int getSlotLimit(int slot) { return slot == RESULT ? super.getSlotLimit(slot) : 1; }
    @Override public boolean isItemValid(int slot, ItemStack stack) { return slot != RESULT; }
}
