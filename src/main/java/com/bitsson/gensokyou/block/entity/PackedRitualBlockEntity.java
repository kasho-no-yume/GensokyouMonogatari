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
    private Map<BlockPos, BlockState> preview = Map.of();
    private AABB previewBounds = MigrationPreview.bounds(preview);
    public PackedRitualBlockEntity(BlockPos pos, BlockState state) { super(ModBlockEntities.PACKED_RITUAL.get(), pos, state); }
    @Nullable public MigrationToken token() { return token; }
    public void setToken(@Nullable MigrationToken token) {
        this.token = token;
        setChanged();
        if (level instanceof ServerLevel) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }
    public Map<BlockPos, BlockState> preview() { return preview; }
    public AABB previewBounds() { return previewBounds; }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (token != null) tag.put("Token", MigrationToken.CODEC.encodeStart(NbtOps.INSTANCE, token).getOrThrow());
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
        if (token != null) tag.put("Token", MigrationToken.CODEC.encodeStart(NbtOps.INSTANCE, token).getOrThrow());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        token = tag.contains("Token") ? MigrationToken.CODEC.parse(NbtOps.INSTANCE, tag.get("Token")).getOrThrow() : null;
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
