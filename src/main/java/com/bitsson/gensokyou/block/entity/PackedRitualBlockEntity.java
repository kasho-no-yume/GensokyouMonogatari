package com.bitsson.gensokyou.block.entity;

import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.migration.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.*;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.Map;

import javax.annotation.Nullable;

public final class PackedRitualBlockEntity extends BlockEntity {
    @Nullable private MigrationToken token;
    private CompoundTag freshStructure = new CompoundTag();
    private java.util.UUID freshId;
    private Map<BlockPos, BlockState> preview = Map.of();
    private AABB previewBounds = MigrationPreview.bounds(preview);
    public PackedRitualBlockEntity(BlockPos pos, BlockState state) { super(ModBlockEntities.PACKED_RITUAL.get(), pos, state); }
    @Nullable public MigrationToken token() { return token; }
    public void setToken(@Nullable MigrationToken token) {
        this.token = token;
        freshStructure = new CompoundTag();
        refreshAppearance();
        setChanged();
        if (level instanceof ServerLevel) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }
    public Map<BlockPos, BlockState> preview() { return preview; }
    public AABB previewBounds() { return previewBounds; }

    public CompoundTag freshStructure() { return freshStructure.copy(); }
    public java.util.UUID freshId() { return freshId; }
    public void setFreshLayout(com.bitsson.gensokyou.ritual.model.ModelRitualLayout layout) {
        token = null; freshId = java.util.UUID.randomUUID(); freshStructure = layout.structure(); setChanged();
        refreshAppearance();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        refreshAppearance();
    }

    /** Also repairs previews saved before model cores had their own collapsed appearance. */
    private void refreshAppearance() {
        if (!(level instanceof ServerLevel server)) return;
        CompoundTag structure = freshStructure;
        if (token != null) {
            var record = MigrationLedger.get(server).record(token.id());
            structure = record != null && record.token().equals(token)
                    ? record.data().getCompound("Structure") : new CompoundTag();
        }
        boolean model = structure.getString("Representation").equals("model");
        int tier = model ? structure.getInt("Level") : 0;
        if (tier < 1 || tier > 5) tier = 0;
        var state = getBlockState();
        var property = com.bitsson.gensokyou.block.PackedRitualBlock.MODEL_TIER;
        var flag = com.bitsson.gensokyou.block.PackedRitualBlock.MODEL_CORE;
        if (state.is(ModBlocks.PACKED_RITUAL.get()) && (state.getValue(property) != tier || state.getValue(flag) != model))
            server.setBlock(worldPosition, state.setValue(property, tier).setValue(flag, model), 2);
    }
    public net.minecraft.world.item.ItemStack packageStack() {
        if (token != null) return RitualMigration.voucher(token);
        if (!freshStructure.isEmpty()) {
            var layout = com.bitsson.gensokyou.ritual.model.ModelRitualLayout.byId(freshStructure.getString("Layout"));
            if (layout != null) return new net.minecraft.world.item.ItemStack(layout.coreItem());
        }
        return net.minecraft.world.item.ItemStack.EMPTY;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (token != null) tag.put("Token", MigrationToken.CODEC.encodeStart(NbtOps.INSTANCE, token).getOrThrow());
        if (!freshStructure.isEmpty()) {
            tag.put("FreshLayout", freshStructure.copy());
            try {
                var layout = com.bitsson.gensokyou.ritual.model.ModelRitualLayout.fromStructure(freshStructure);
                tag.put("Preview", MigrationPreview.encode(worldPosition, layout.targets(worldPosition)));
            } catch (IllegalArgumentException obsoleteLayout) { /* Keep an obsolete fresh core recoverable without advertising a false preview. */ }
        }
        if (level instanceof ServerLevel server && token != null) {
            try {
                var record = MigrationLedger.get(server).record(token.id());
                if (record != null && record.stage() == MigrationLedger.Stage.SEALED && record.token().equals(token)) {
                    tag.put("Preview", MigrationPreview.encode(worldPosition, RitualMigration.expansionPlan(server, worldPosition, record)));
                }
            } catch (RuntimeException invalidRecord) {
                // A stale/incompatible voucher must not advertise a layout it cannot restore.
            }
        }
        return tag;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!freshStructure.isEmpty()) { tag.put("FreshLayout", freshStructure.copy()); if (freshId != null) tag.putUUID("FreshId", freshId); }
        if (token != null) tag.put("Token", MigrationToken.CODEC.encodeStart(NbtOps.INSTANCE, token).getOrThrow());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        token = tag.contains("Token") ? MigrationToken.CODEC.parse(NbtOps.INSTANCE, tag.get("Token")).getOrThrow() : null;
        freshStructure = token == null ? tag.getCompound("FreshLayout").copy() : new CompoundTag();
        freshId = tag.hasUUID("FreshId") ? tag.getUUID("FreshId") : null;
        preview = MigrationPreview.decode(tag.getCompound("Preview"));
        previewBounds = MigrationPreview.bounds(preview);
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        token = input.get(ModDataComponents.RITUAL_MIGRATION.get());
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (token != null) components.set(ModDataComponents.RITUAL_MIGRATION.get(), token);
    }
}
