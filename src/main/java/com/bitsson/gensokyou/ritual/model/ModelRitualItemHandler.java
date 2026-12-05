package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.block.ModelRitualAssembly;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.IItemHandler;

/** Cached connections stay live views of the one core, and become inert on removal/unload/migration. */
public final class ModelRitualItemHandler implements IItemHandler {
    private final BlockEntity part;
    public ModelRitualItemHandler(BlockEntity part) { this.part = part; }
    private record Endpoint(IItemHandler handler, int singleSlot) {}
    private Endpoint endpoint() {
        var level = part.getLevel(); var pos = part.getBlockPos();
        if (part.isRemoved() || level == null || !level.hasChunkAt(pos) || level.getBlockEntity(pos) != part) return null;
        var core = ModelRitualAssembly.core(level, pos);
        var link = ModelRitualAssembly.link(level, pos);
        if (core == null || link == null || core.activeMatch() == null || !core.activeMatch().isModel()
                || ModelRitualLayout.forMatch(core.activeMatch()) != link.layout()) return null;
        if (!link.layout().chunksLoaded(level, core.getBlockPos())) return null;
        int authoredSlot = link.layout().cells().get(link.offset()).slot();
        return authoredSlot < 0 ? new Endpoint(core.itemHandler(), -1)
                : new Endpoint(core.pedestalItemHandler(), link.layout().logicalSlot(authoredSlot));
    }
    private static int index(Endpoint endpoint, int slot) {
        if (endpoint == null || slot < 0) return -1;
        if (endpoint.singleSlot() >= 0) return slot == 0 ? endpoint.singleSlot() : -1;
        // Whole-body endpoints retain the original handler's validation. A custom
        // warehouse can accept its first item while its aggregate view is empty.
        return slot;
    }
    @Override public int getSlots() { var e = endpoint(); return e == null ? 0 : e.singleSlot() >= 0 ? 1 : e.handler().getSlots(); }
    @Override public ItemStack getStackInSlot(int slot) { var e = endpoint(); int i = index(e, slot); return i < 0 ? ItemStack.EMPTY : e.handler().getStackInSlot(i); }
    @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) { var e = endpoint(); int i = index(e, slot); return i < 0 ? stack : e.handler().insertItem(i, stack, simulate); }
    @Override public ItemStack extractItem(int slot, int amount, boolean simulate) { var e = endpoint(); int i = index(e, slot); return i < 0 ? ItemStack.EMPTY : e.handler().extractItem(i, amount, simulate); }
    @Override public int getSlotLimit(int slot) { var e = endpoint(); int i = index(e, slot); return i < 0 ? 0 : e.handler().getSlotLimit(i); }
    @Override public boolean isItemValid(int slot, ItemStack stack) { var e = endpoint(); int i = index(e, slot); return i >= 0 && e.handler().isItemValid(i, stack); }
}
