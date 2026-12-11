package com.bitsson.gensokyou.block.entity;

import com.bitsson.gensokyou.registry.ModBlockEntities;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Non-ticking ownership metadata only: no inventory and no assembly scan. */
public final class ModelRitualPartBlockEntity extends BlockEntity {
    private BlockPos offset;
    private int tier, version;
    private String layoutId = "";
    private final net.neoforged.neoforge.items.IItemHandler itemHandler = new com.bitsson.gensokyou.ritual.model.ModelRitualItemHandler(this);
    public net.neoforged.neoforge.items.IItemHandler itemHandler() { return itemHandler; }
    public ModelRitualPartBlockEntity(BlockPos pos, BlockState state) { super(ModBlockEntities.MODEL_RITUAL_PART.get(), pos, state); }
    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof net.minecraft.server.level.ServerLevel server
                && com.bitsson.gensokyou.ritual.model.YumewatariDeckRepair.obsolete(this)) {
            server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
        }
    }
    public void bind(ModelRitualLayout layout, BlockPos anchor) {
        offset = worldPosition.subtract(anchor); tier = layout.level(); version = layout.version(); layoutId = layout.id().toString(); setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }
    public BlockPos offset() { return offset; }
    public ModelRitualLayout layout() { return layout(com.bitsson.gensokyou.ritual.model.ModelRituals.registry()); }
    public ModelRitualLayout layout(com.bitsson.gensokyou.ritual.model.ModelRitualRegistry registry) {
        var layout = registry.persisted(layoutId, tier, version);
        return layout == null ? null : layout.facing(com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.facing(getBlockState()));
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) { CompoundTag tag = new CompoundTag(); saveAdditional(tag, registries); return tag; }
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (offset != null) { tag.putLong("ModelOffset", offset.asLong()); tag.putInt("ModelTier", tier); tag.putInt("ModelVersion", version); if (!layoutId.isEmpty()) tag.putString("ModelLayout", layoutId); }
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries); offset = tag.contains("ModelOffset") ? BlockPos.of(tag.getLong("ModelOffset")) : null;
        tier = tag.getInt("ModelTier"); version = tag.getInt("ModelVersion");
        layoutId = tag.getString("ModelLayout");
    }
}
