package com.bitsson.gensokyou.block.entity;

import com.bitsson.gensokyou.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

/** Persistent one-item offering stored by the lower half of the chinkon mirror. */
public class ChinkonMirrorSampleBlockEntity extends BlockEntity {
    private static final String TAG_OFFERING = "Offering";

    private ItemStack offering = ItemStack.EMPTY;

    public ChinkonMirrorSampleBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CHINKON_MIRROR_SAMPLE.get(), pos, state);
    }

    /** A defensive copy for clients and consumers such as the block-entity renderer. */
    public ItemStack getOffering() {
        return offering.copy();
    }

    /** Menu-only backing handler; its visible slot refuses all player edits. */
    public IItemHandler itemHandler() {
        return new IItemHandlerModifiable() {
            @Override
            public int getSlots() {
                return 1;
            }

            @Override
            public ItemStack getStackInSlot(int slot) {
                return slot == 0 ? offering.copy() : ItemStack.EMPTY;
            }

            @Override
            public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return stack;
            }

            @Override
            public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return ItemStack.EMPTY;
            }

            @Override
            public int getSlotLimit(int slot) {
                return 1;
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return false;
            }

            @Override
            public void setStackInSlot(int slot, ItemStack stack) {
                // Container slot synchronization writes client-side only; server storage
                // changes exclusively through setOfferingIfEmpty/takeOffering.
                if (slot == 0 && level != null && level.isClientSide) {
                    offering = stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1);
                }
            }
        };
    }

    public boolean setOfferingIfEmpty(ItemStack stack) {
        if (stack.isEmpty() || !offering.isEmpty()) {
            return false;
        }
        offering = stack.copyWithCount(1);
        setChanged();
        syncToClients();
        return true;
    }

    public ItemStack takeOffering() {
        if (offering.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack taken = offering;
        offering = ItemStack.EMPTY;
        setChanged();
        syncToClients();
        return taken;
    }

    /** Called by the paired block-removal path; repeated calls are safe. */
    public void dropOffering() {
        if (level == null || level.isClientSide) {
            return;
        }
        ItemStack drop = takeOffering();
        if (!drop.isEmpty()) {
            ItemEntity item = new ItemEntity(level,
                    worldPosition.getX() + 0.5D, worldPosition.getY() + 0.45D,
                    worldPosition.getZ() + 0.5D, drop);
            item.setDefaultPickUpDelay();
            level.addFreshEntity(item);
        }
    }

    private void syncToClients() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        saveAdditional(tag, registries);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection connection, ClientboundBlockEntityDataPacket packet,
                             HolderLookup.Provider registries) {
        loadWithComponents(packet.getTag(), registries);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        // Keep the key present even when empty so update packets clear stale client-side rendering.
        tag.put(TAG_OFFERING, offering.saveOptional(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        offering = ItemStack.parseOptional(registries, tag.getCompound(TAG_OFFERING));
        if (offering.getCount() > 1) {
            offering.setCount(1);
        }
    }
}
