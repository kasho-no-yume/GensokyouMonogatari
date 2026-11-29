package com.bitsson.gensokyou.menu;

import com.bitsson.gensokyou.block.entity.ChinkonMirrorSampleBlockEntity;
import com.bitsson.gensokyou.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

/** Read-only offering preview plus the player's normal inventory. */
public class ChinkonMirrorSampleMenu extends AbstractContainerMenu {
    public static final int OFFERING_SLOT_X = 80;
    public static final int OFFERING_SLOT_Y = 35;

    private final BlockPos pos;

    public ChinkonMirrorSampleMenu(int windowId, Inventory inventory, RegistryFriendlyByteBuf buf) {
        this(windowId, inventory, buf.readBlockPos());
    }

    public ChinkonMirrorSampleMenu(int windowId, Inventory inventory, BlockPos pos) {
        super(ModMenus.CHINKON_MIRROR_SAMPLE.get(), windowId);
        this.pos = pos.immutable();

        IItemHandler handler = inventory.player.level().getBlockEntity(pos)
                instanceof ChinkonMirrorSampleBlockEntity mirror
                ? mirror.itemHandler() : new ItemStackHandler(1);
        addSlot(new SlotItemHandler(handler, 0, OFFERING_SLOT_X, OFFERING_SLOT_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }

            @Override
            public boolean mayPickup(Player player) {
                return false;
            }
        });

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, 9 + row * 9 + col,
                        8 + col * 18, 84 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, 8 + col * 18, 142));
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return player.level().getBlockEntity(pos) instanceof ChinkonMirrorSampleBlockEntity
                && player.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D,
                pos.getZ() + 0.5D) <= 64.0D;
    }
}
