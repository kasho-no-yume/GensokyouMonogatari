package com.bitsson.gensokyou.ritual.doll;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.BlastFurnaceMenu;
import net.minecraft.world.inventory.FurnaceMenu;
import net.minecraft.world.inventory.FurnaceResultSlot;
import net.minecraft.world.inventory.FurnaceFuelSlot;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.SmokerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BlastFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.entity.SmokerBlockEntity;

/** Whitelisted, synchronous access to the three vanilla furnace menu layouts. */
public final class DollFurnaceMenu {
    private static final int MACHINE_SLOTS = 3;
    private static final int PLAYER_MENU_SLOTS = 39;

    private DollFurnaceMenu() {}

    /**
     * Transfers exactly {@code count} items through the selected real furnace slot (0=input,
     * 1=fuel, 2=result). An empty string means success; otherwise nothing is transferred and
     * the returned Chinese message describes why.
     */
    public static String transfer(ServerLevel level, ServerPlayer owner, BlockPos target,
                                   SimpleContainer bag, int slot, boolean put,
                                   ResourceLocation item, int count) {
        if (level == null || owner == null || target == null || bag == null || item == null) return "参数无效";
        if (count < 1 || slot < 0 || slot >= MACHINE_SLOTS) return "参数无效";
        if (level.getServer() == null || !level.getServer().isSameThread()) return "必须在服务端主线程操作";
        if (owner.serverLevel() != level || owner.isSpectator() || !owner.mayBuild()
                || !level.hasChunkAt(target) || !level.mayInteract(owner, target)) return "无权访问或目标区块未加载";

        var state = level.getBlockState(target);
        var blockEntity = level.getBlockEntity(target);
        if (!(blockEntity instanceof AbstractFurnaceBlockEntity furnace)
                || !supportedFurnace(state, furnace) || !furnace.canOpen(owner) || !furnace.stillValid(owner)) {
            return "目标不是受支持的原版熔炉";
        }

        AbstractFurnaceMenu menu = supportedOpenMenu(owner.containerMenu, furnace);
        if (menu == null || !menu.stillValid(owner)) return "当前未打开目标熔炉的受支持菜单";
        if (!bag.stillValid(owner)) return "人形背包不可访问";

        ItemStack[] bagBefore = snapshot(bag);
        ItemStack[] furnaceBefore = snapshot(furnace);
        ItemStack[] bagAfter = copyStacks(bagBefore);
        ItemStack[] furnaceAfter = copyStacks(furnaceBefore);

        if (put) {
            String failure = stagePut(bag, furnace, menu, bagAfter, furnaceAfter, slot, item, count);
            if (failure != null) return failure;
        } else {
            String failure = stageTake(owner, bag, furnace, menu, bagAfter, furnaceAfter, slot, item, count);
            if (failure != null) return failure;
        }

        // Recheck both sides immediately before the same-tick commit.
        if (!matches(bag, bagBefore) || !matches(furnace, furnaceBefore)
                || owner.containerMenu != menu || level.getBlockEntity(target) != furnace
                || !level.hasChunkAt(target) || !level.mayInteract(owner, target)
                || !furnace.canOpen(owner) || !menu.stillValid(owner) || !bag.stillValid(owner)) {
            return "库存或访问权限已变化";
        }
        commit(bag, bagAfter);
        if (put) {
            commit(furnace, furnaceAfter);
        } else {
            // Keep result extraction on the real vanilla Slot path so removeCount and its
            // onTake hook award recipes/experience and fire the NeoForge smelt event.
            for (int i = 0; i < MACHINE_SLOTS; i++) {
                if (ItemStack.matches(furnace.getItem(i), furnaceAfter[i])) continue;
                Slot machineSlot = menu.getSlot(i);
                ItemStack taken = furnaceBefore[i].copy();
                taken.shrink(furnaceAfter[i].getCount());
                if (i == AbstractFurnaceMenu.RESULT_SLOT) {
                    ItemStack actuallyTaken = machineSlot.remove(taken.getCount());
                    if (!ItemStack.matches(actuallyTaken, taken)) {
                        throw new IllegalStateException("Vanilla furnace result changed during synchronous transfer");
                    }
                    machineSlot.onTake(owner, actuallyTaken);
                } else {
                    furnace.setItem(i, furnaceAfter[i]);
                    machineSlot.onTake(owner, taken);
                }
            }
        }
        bag.setChanged();
        return "";
    }

    private static String stagePut(SimpleContainer bag, AbstractFurnaceBlockEntity furnace,
                                   AbstractFurnaceMenu menu, ItemStack[] bagAfter, ItemStack[] furnaceAfter,
                                   int machineIndex, ResourceLocation item, int count) {
        if (machineIndex == AbstractFurnaceMenu.RESULT_SLOT) return "熔炉输出槽不可放入物品";
        long available = 0;
        for (ItemStack stack : bagAfter) if (isItem(stack, item)) available += stack.getCount();
        if (available < count) return "人形背包中的物品数量不足";

        Slot machineSlot = menu.getSlot(machineIndex);
        ItemStack existing = furnaceAfter[machineIndex];
        int remaining = count;
        for (int s = 0; s < bagAfter.length && remaining > 0; s++) {
            ItemStack input = bagAfter[s];
            if (!isItem(input, item)) continue;
            if (!machineSlot.mayPlace(input) || !furnace.canPlaceItem(machineIndex, input)) continue;
            if (!existing.isEmpty() && !ItemStack.isSameItemSameComponents(existing, input)) continue;
            int limit = Math.min(machineSlot.getMaxStackSize(input), furnace.getMaxStackSize(input));
            int moved = Math.min(remaining, Math.min(input.getCount(), limit - existing.getCount()));
            if (moved <= 0 || !bag.canTakeItem(furnace, s, input.copyWithCount(moved))) continue;
            furnaceAfter[machineIndex] = existing.isEmpty()
                    ? input.copyWithCount(moved)
                    : existing.copyWithCount(existing.getCount() + moved);
            existing = furnaceAfter[machineIndex];
            input.shrink(moved);
            remaining -= moved;
        }
        if (remaining != 0) return "指定熔炉槽无法放入足量物品";
        return null;
    }

    private static String stageTake(ServerPlayer owner, SimpleContainer bag, AbstractFurnaceBlockEntity furnace,
                                    AbstractFurnaceMenu menu, ItemStack[] bagAfter, ItemStack[] furnaceAfter,
                                    int machineIndex, ResourceLocation item, int count) {
        ItemStack source = furnaceAfter[machineIndex];
        if (!isItem(source, item) || source.getCount() < count) return "指定熔炉槽中的物品数量不足";
        Slot machineSlot = menu.getSlot(machineIndex);
        ItemStack moving = source.copyWithCount(count);
        if (!machineSlot.mayPickup(owner) || !furnace.canTakeItem(bag, machineIndex, moving)) {
            return "熔炉槽不允许取出该物品";
        }
        int placed = insertIntoBag(bag, bagAfter, moving);
        if (placed != count) return "人形背包无法容纳足量物品";
        source.shrink(count);
        furnaceAfter[machineIndex] = source;
        return null;
    }

    private static int insertIntoBag(SimpleContainer bag, ItemStack[] stagedBag, ItemStack input) {
        int remaining = input.getCount();
        for (int pass = 0; pass < 2 && remaining > 0; pass++) {
            for (int d = 0; d < stagedBag.length && remaining > 0; d++) {
                ItemStack existing = stagedBag[d];
                if (existing.isEmpty() != (pass == 1) || !bag.canPlaceItem(d, input)) continue;
                if (!existing.isEmpty() && !ItemStack.isSameItemSameComponents(existing, input)) continue;
                int moved = Math.min(remaining, bag.getMaxStackSize(input) - existing.getCount());
                if (moved <= 0) continue;
                stagedBag[d] = existing.isEmpty()
                        ? input.copyWithCount(moved)
                        : existing.copyWithCount(existing.getCount() + moved);
                remaining -= moved;
            }
        }
        return input.getCount() - remaining;
    }

    private static boolean supportedFurnace(BlockState state, AbstractFurnaceBlockEntity furnace) {
        return (state.is(Blocks.FURNACE) && furnace.getClass() == FurnaceBlockEntity.class
                    && furnace.getType() == BlockEntityType.FURNACE)
                || (state.is(Blocks.BLAST_FURNACE) && furnace.getClass() == BlastFurnaceBlockEntity.class
                    && furnace.getType() == BlockEntityType.BLAST_FURNACE)
                || (state.is(Blocks.SMOKER) && furnace.getClass() == SmokerBlockEntity.class
                    && furnace.getType() == BlockEntityType.SMOKER);
    }

    private static AbstractFurnaceMenu supportedOpenMenu(AbstractContainerMenu menu,
                                                         AbstractFurnaceBlockEntity furnace) {
        AbstractFurnaceMenu expected;
        if (furnace.getClass() == FurnaceBlockEntity.class && menu.getClass() == FurnaceMenu.class
                && menu.getType() == MenuType.FURNACE) expected = (FurnaceMenu) menu;
        else if (furnace.getClass() == BlastFurnaceBlockEntity.class && menu.getClass() == BlastFurnaceMenu.class
                && menu.getType() == MenuType.BLAST_FURNACE) expected = (BlastFurnaceMenu) menu;
        else if (furnace.getClass() == SmokerBlockEntity.class && menu.getClass() == SmokerMenu.class
                && menu.getType() == MenuType.SMOKER) expected = (SmokerMenu) menu;
        else return null;

        if (expected.slots.size() != PLAYER_MENU_SLOTS || expected.getSize() != MACHINE_SLOTS) return null;
        for (int i = 0; i < MACHINE_SLOTS; i++) {
            Slot slot = expected.getSlot(i);
            Class<?> expectedSlotClass = switch (i) {
                case AbstractFurnaceMenu.INGREDIENT_SLOT -> Slot.class;
                case AbstractFurnaceMenu.FUEL_SLOT -> FurnaceFuelSlot.class;
                case AbstractFurnaceMenu.RESULT_SLOT -> FurnaceResultSlot.class;
                default -> throw new AssertionError(i);
            };
            if (slot.getClass() != expectedSlotClass || slot.container != furnace || slot.getContainerSlot() != i) return null;
        }
        return expected;
    }

    private static boolean isItem(ItemStack stack, ResourceLocation item) {
        return !stack.isEmpty() && item.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    private static ItemStack[] snapshot(Container container) {
        ItemStack[] stacks = new ItemStack[container.getContainerSize()];
        for (int i = 0; i < stacks.length; i++) stacks[i] = container.getItem(i).copy();
        return stacks;
    }

    private static ItemStack[] copyStacks(ItemStack[] stacks) {
        ItemStack[] copies = new ItemStack[stacks.length];
        for (int i = 0; i < stacks.length; i++) copies[i] = stacks[i].copy();
        return copies;
    }

    private static boolean matches(Container container, ItemStack[] expected) {
        if (container.getContainerSize() != expected.length) return false;
        for (int i = 0; i < expected.length; i++) {
            if (!ItemStack.matches(container.getItem(i), expected[i])) return false;
        }
        return true;
    }

    private static void commit(Container container, ItemStack[] staged) {
        for (int i = 0; i < staged.length; i++) {
            if (!ItemStack.matches(container.getItem(i), staged[i])) container.setItem(i, staged[i]);
        }
        container.setChanged();
    }
}
