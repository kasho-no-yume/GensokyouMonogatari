package com.bitsson.gensokyou.block.entity;

import com.bitsson.gensokyou.item.DollItem;
import com.bitsson.gensokyou.ritual.doll.DollJobLedger;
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

public class RitualPedestalBlockEntity extends BlockEntity {
    private static final String TAG_HELD = "Held";
    /**
     * 渲染态瞬时广播键。
     *
     * <p>刻意**不进** {@link #saveAdditional}：该方法同时服务落盘与 update tag，
     * 而 {@code ritualActive} 的唯一事实源是核心（见字段注释），落盘即过期值。
     * 故只在 {@link #getUpdateTag} 追加、只在 {@link #loadAdditional} 读；
     * 落盘旧档无此键 → 读出 {@code false}，正是"不持久化"的期望默认值。
     */
    private static final String TAG_ACTIVE = "Active";
    /** Client-only view state; like Active, its authoritative lease is runtime-only. */
    private static final String TAG_DOLL_WORKING = "DollWorking";

    /**
     * 台面持有物（单件不变量：常规上限 1 个物品，经 {@link #setHeld} 强制）。
     * 加载路径不 clamp——历史超限栈视为满槽（不可再插入），随消耗/抽出逐件自然回落。
     */
    private ItemStack held = ItemStack.EMPTY;
    private BlockPos modelOffset;
    private int modelTier;
    private int modelVersion;
    private String modelLayoutId = "";
    private final net.neoforged.neoforge.items.IItemHandler modelItemHandler = new com.bitsson.gensokyou.ritual.model.ModelRitualItemHandler(this);
    public net.neoforged.neoforge.items.IItemHandler modelItemHandler() { return modelItemHandler; }
    public BlockPos modelOffset() { return modelOffset; }
    public com.bitsson.gensokyou.ritual.model.ModelRitualLayout modelLayout() {
        return modelLayout(com.bitsson.gensokyou.ritual.model.ModelRituals.registry());
    }
    public com.bitsson.gensokyou.ritual.model.ModelRitualLayout modelLayout(com.bitsson.gensokyou.ritual.model.ModelRitualRegistry registry) {
        var layout = registry.persisted(modelLayoutId, modelTier, modelVersion);
        return layout == null ? null : layout.facing(com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.facing(getBlockState()));
    }
    public void bindModel(com.bitsson.gensokyou.ritual.model.ModelRitualLayout layout, BlockPos anchor) {
        modelOffset = worldPosition.subtract(anchor); modelTier = layout.level(); modelVersion = layout.version(); modelLayoutId = layout.id().toString(); setChanged(); syncToClients();
    }
    /** 所属仪式是否处于激活态（纯渲染态，由核心广播；MUST NOT 持久化——唯一事实源为核心）。 */
    private boolean ritualActive;
    /** 台位上的人形正在外勤；纯渲染/交互锁态，不写入世界存档。 */
    private boolean dollWorking;
    private long dollVersion;
    private java.util.UUID seal;
    private long sealEpoch;

    public boolean dollSlot() { return getBlockState().is(com.bitsson.gensokyou.registry.ModBlocks.DOLL_ORCHESTRATION_PEDESTAL.get()); }
    public long dollVersion() { return dollVersion; }
    public java.util.UUID dollSeal() { return seal; }
    public boolean matchesSeal(java.util.UUID owner, long epoch, long version) {
        return owner.equals(seal) && epoch == sealEpoch && version == dollVersion;
    }
    public void sealDoll(java.util.UUID owner, long epoch, long version, ItemStack snapshot) {
        if (version != dollVersion || seal != null && !matchesSeal(owner, epoch, version)) throw new IllegalStateException("stale seal");
        seal = owner;
        sealEpoch = epoch;
        held = snapshot.copy();
        setDollWorking(true);
        setChanged();
    }
    public void finishCustody() {
        seal = null;
        sealEpoch = 0;
        dollWorking = false;
        setChanged();
        // The queued chunk broadcast runs next tick. Publish the seat before the flight's final sample.
        if (level instanceof net.minecraft.server.level.ServerLevel server) {
            var watchers = server.getChunkSource().chunkMap.getPlayers(new net.minecraft.world.level.ChunkPos(worldPosition), false);
            if (!watchers.isEmpty()) {
                var packet = getUpdatePacket();
                for (var player : watchers) player.connection.send(packet);
            }
        }
    }
    public boolean locked() { return dollWorking || DollJobLedger.locked(this); }
    public boolean accepts(ItemStack stack) {
        return !stack.isEmpty() && held.isEmpty() && !locked() && (!dollSlot() || DollJobLedger.permits(this, stack));
    }

    public RitualPedestalBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.RITUAL_PEDESTAL.get(), pos, state);
    }

    public boolean isRituallyActive() {
        return ritualActive;
    }

    public void setRituallyActive(boolean active) {
        if (!active && dollWorking && seal == null && level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            com.bitsson.gensokyou.ritual.doll.DollFlights.release(serverLevel, worldPosition);
        }
        if (ritualActive != active) {
            ritualActive = active;
            setChanged();
            syncToClients();
        }
    }

    public boolean isDollWorking() {
        return dollWorking;
    }

    public void setDollWorking(boolean working) {
        if (dollWorking != working) {
            dollWorking = working;
            setChanged();
            syncToClients();
        }
    }

    public ItemStack getHeld() {
        return held;
    }

    public void setHeld(ItemStack stack) {
        if (dollSlot() && (locked() || !stack.isEmpty() && !accepts(stack))) return;
        if (stack.getCount() > 1 && level != null && !level.isClientSide) {
            // 单件不变量：台面截留 1 件，余量当场掉落（不凭空消失）
            ItemStack overflow = stack.split(stack.getCount() - 1);
            level.addFreshEntity(new ItemEntity(level,
                    worldPosition.getX() + 0.5D, worldPosition.getY() + 0.5D, worldPosition.getZ() + 0.5D,
                    overflow));
        }
        this.held = stack;
        ensureDollIdentity();
        if (dollSlot()) { dollVersion++; DollJobLedger.changed(this); }
        setChanged();
        syncToClients();
    }

    public ItemStack takeHeld() {
        if (locked()) {
            return ItemStack.EMPTY;
        }
        return drainHeld();
    }

    /** Break path bypasses the temporary work lock so the original held stack drops exactly once. */
    public ItemStack takeHeldForRemoval() {
        if (dollSlot() && level instanceof net.minecraft.server.level.ServerLevel server) {
            DollJobLedger.removeStand(server, this);
            if (locked()) return ItemStack.EMPTY;
        }
        return drainHeld();
    }

    private ItemStack drainHeld() {
        ItemStack taken = held;
        held = ItemStack.EMPTY;
        if (dollSlot()) { dollVersion++; DollJobLedger.changed(this); }
        setChanged();
        syncToClients();
        return taken;
    }

    /** 托管侧就地改写 held 数据组件后的持久化标记（显示态无变化，不广播方块更新）。 */
    public void markHeldChanged() {
        setChanged();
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
        tag.putBoolean(TAG_ACTIVE, ritualActive);
        tag.putBoolean(TAG_DOLL_WORKING, dollWorking);
        if (dollWorking && dollSlot() && !held.isEmpty()) {
            var display = held.copy();
            display.remove(com.bitsson.gensokyou.registry.ModDataComponents.DOLL_INVENTORY.get());
            tag.put(TAG_HELD, display.save(registries));
        }
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /**
     * NeoForge 默认实现（{@code IBlockEntityExtension#onDataPacket}）在 update tag 为**空**时
     * 直接跳过 {@code loadWithComponents}。本 BE 的「台面清空」正对应 Held 不写入的空 tag，
     * 若沿用默认实现，清空后客户端会残留上一件物品的渲染（重登/区块重载才消失）。
     * 同理「仪式停机」也依赖 {@code Active=false} 被可靠读入。
     * 故此处无条件载入，保证缺键的 tag 也把 held 清成 EMPTY、渲染态归位。
     */
    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket packet,
                             HolderLookup.Provider registries) {
        loadWithComponents(packet.getTag(), registries);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (modelOffset != null) {
            tag.putLong("ModelOffset", modelOffset.asLong()); tag.putInt("ModelTier", modelTier); tag.putInt("ModelVersion", modelVersion);
            if (!modelLayoutId.isEmpty()) tag.putString("ModelLayout", modelLayoutId);
        }
        if (dollVersion > 0) tag.putLong("DollVersion", dollVersion);
        if (seal != null) { tag.putUUID("DollSeal", seal); tag.putLong("DollEpoch", sealEpoch); }
        if (!held.isEmpty()) {
            tag.put(TAG_HELD, held.save(registries));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        modelOffset = tag.contains("ModelOffset") ? BlockPos.of(tag.getLong("ModelOffset")) : null;
        modelTier = modelOffset == null ? 0 : tag.getInt("ModelTier");
        modelVersion = tag.getInt("ModelVersion"); modelLayoutId = tag.getString("ModelLayout");
        held = tag.contains(TAG_HELD)
                ? ItemStack.parse(registries, tag.getCompound(TAG_HELD)).orElse(ItemStack.EMPTY)
                : ItemStack.EMPTY;
        if (ensureDollIdentity()) setChanged();
        // 渲染态：只从 update tag 到达客户端（磁盘无此键 → 恒为 false，符合"不持久化"）；
        // 服务端区块重载后由核心成型时 setPedestalsActive 重新广播为唯一事实源。
        ritualActive = tag.getBoolean(TAG_ACTIVE);
        // 工作租约由核心行为在恢复后重建，旧投影不应单凭磁盘渲染态存活。
        dollVersion = tag.getLong("DollVersion");
        seal = tag.hasUUID("DollSeal") ? tag.getUUID("DollSeal") : null;
        sealEpoch = tag.getLong("DollEpoch");
        dollWorking = seal != null || tag.getBoolean(TAG_DOLL_WORKING);
    }

    private boolean ensureDollIdentity() {
        if (level != null && !level.isClientSide && held.getItem() instanceof DollItem
                && !held.has(com.bitsson.gensokyou.registry.ModDataComponents.DOLL_IDENTITY.get())) {
            DollItem.uuid(held);
            return true;
        }
        return false;
    }
}
