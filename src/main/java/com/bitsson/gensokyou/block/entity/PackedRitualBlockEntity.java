package com.bitsson.gensokyou.block.entity;

import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.migration.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.*;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.Map;

import javax.annotation.Nullable;

public final class PackedRitualBlockEntity extends BlockEntity {
    @Nullable private MigrationToken token;
    @Nullable private ResourceLocation upgradeLayout;
    private CompoundTag freshStructure = new CompoundTag();
    private java.util.UUID freshId;
    private Map<BlockPos, BlockState> preview = Map.of();
    private AABB previewBounds = MigrationPreview.bounds(preview);
    public PackedRitualBlockEntity(BlockPos pos, BlockState state) { super(ModBlockEntities.PACKED_RITUAL.get(), pos, state); }
    @Nullable public MigrationToken token() { return token; }
    @Nullable public ResourceLocation upgradeLayout() { return upgradeLayout; }
    public void setToken(@Nullable MigrationToken token) {
        setToken(token, null);
    }
    public void setToken(@Nullable MigrationToken token, @Nullable ResourceLocation upgradeLayout) {
        this.token = token;
        this.upgradeLayout = upgradeLayout;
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
        token = null; upgradeLayout = null; freshId = java.util.UUID.randomUUID();
        freshStructure = layout.facing(com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.facing(getBlockState())).structure(); setChanged();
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
            try {
                structure = record != null && record.token().equals(token)
                        ? RitualCoreUpgrade.configuration(record, upgradeLayout).getCompound("Structure") : new CompoundTag();
            } catch (IllegalArgumentException invalidUpgrade) { structure = new CompoundTag(); }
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
        if (token != null) {
            var stack = RitualMigration.voucher(token);
            stack.applyComponents(components());
            if (upgradeLayout != null) stack.set(ModDataComponents.MODEL_RITUAL_LAYOUT.get(), upgradeLayout);
            return stack;
        }
        if (!freshStructure.isEmpty()) {
            var layout = com.bitsson.gensokyou.ritual.model.ModelRitualLayout.byId(freshStructure.getString("Layout"));
            if (layout != null) {
                var stack = layout.coreStack();
                stack.applyComponents(components());
                return stack;
            }
        }
        return net.minecraft.world.item.ItemStack.EMPTY;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (token != null) tag.put("Token", MigrationToken.CODEC.encodeStart(NbtOps.INSTANCE, token).getOrThrow());
        if (upgradeLayout != null) tag.putString("UpgradeLayout", upgradeLayout.toString());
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
                    tag.put("Preview", MigrationPreview.encode(worldPosition, RitualMigration.expansionPlan(server, worldPosition, record, upgradeLayout)));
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
        if (upgradeLayout != null) tag.putString("UpgradeLayout", upgradeLayout.toString());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        token = tag.contains("Token") ? MigrationToken.CODEC.parse(NbtOps.INSTANCE, tag.get("Token")).getOrThrow() : null;
        upgradeLayout = tag.contains("UpgradeLayout") ? ResourceLocation.parse(tag.getString("UpgradeLayout")) : null;
        freshStructure = token == null ? tag.getCompound("FreshLayout").copy() : new CompoundTag();
        freshId = tag.hasUUID("FreshId") ? tag.getUUID("FreshId") : null;
        preview = MigrationPreview.decode(tag.getCompound("Preview"));
        previewBounds = MigrationPreview.bounds(preview);
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        token = input.get(ModDataComponents.RITUAL_MIGRATION.get());
        var layout = input.get(ModDataComponents.MODEL_RITUAL_LAYOUT.get());
        upgradeLayout = token == null ? null : layout;
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (token != null) components.set(ModDataComponents.RITUAL_MIGRATION.get(), token);
        if (upgradeLayout != null) components.set(ModDataComponents.MODEL_RITUAL_LAYOUT.get(), upgradeLayout);
        else if (token == null) {
            var layout = ResourceLocation.tryParse(freshStructure.getString("Layout"));
            if (layout != null) components.set(ModDataComponents.MODEL_RITUAL_LAYOUT.get(), layout);
        }
    }
}
