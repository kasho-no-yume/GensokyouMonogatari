package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.ModelRitualAssembly;
import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.item.DollIdentity;
import com.bitsson.gensokyou.item.DollInventory;
import com.bitsson.gensokyou.item.DollItem;
import com.bitsson.gensokyou.registry.ModDataComponents;
import com.bitsson.gensokyou.ritual.RitualBehaviors;
import com.bitsson.gensokyou.ritual.migration.MigrationContents;
import com.bitsson.gensokyou.ritual.migration.MigrationLedger;
import com.bitsson.gensokyou.ritual.migration.RitualMigration;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import com.mojang.authlib.GameProfile;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

import static com.bitsson.gensokyou.ritual.doll.DollDeployment.Custody;
import static com.bitsson.gensokyou.ritual.doll.DollDeployment.Location;

/** Server-thread dimension store. Core snapshots are only imported once, never merged over a live job. */
public final class DollJobLedger extends SavedData {
    private static final String NAME = "gensokyou_doll_jobs";
    private static final int MAX_WORKSHOPS_PER_TICK = 16;
    private final LinkedHashMap<UUID, DollWorkshop> workshops = new LinkedHashMap<>();
    private final LinkedHashSet<UUID> scheduled = new LinkedHashSet<>();
    private final DollQueryBudget queries = new DollQueryBudget();
    private final Map<UUID, CompoundTag> preserved = new LinkedHashMap<>();
    private CompoundTag unknown;
    private boolean durable = true;
    private int lastTick = Integer.MIN_VALUE;
    private UUID lastWorkshop;

    private void changed(UUID id) {
        setDirty();
        var w = workshops.get(id);
        if (w != null && w.needsTick()) scheduled.add(id);
        else scheduled.remove(id);
    }

    private static Path file(ServerLevel level) {
        return DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT))
                .resolve("data").resolve(NAME + ".dat");
    }

    public static DollJobLedger get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(() -> {
            var data = new DollJobLedger();
            data.durable = !Files.exists(file(level));
            return data;
        }, DollJobLedger::load), NAME);
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (unknown != null) return unknown.copy();
        tag.putInt("Version", 1);
        CompoundTag records = new CompoundTag();
        workshops.forEach((id, w) -> records.put(id.toString(), w.save()));
        preserved.forEach((id, raw) -> records.put(id.toString(), raw.copy()));
        tag.put("Workshops", records);
        if (lastWorkshop != null) tag.putUUID("SchedulerCursor", lastWorkshop);
        return tag;
    }

    public static DollJobLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new DollJobLedger();
        if (tag.getInt("Version") != 1 || !tag.contains("Workshops", Tag.TAG_COMPOUND)) {
            data.unknown = tag.copy();
            return data;
        }
        var records = tag.getCompound("Workshops");
        if (tag.hasUUID("SchedulerCursor")) data.lastWorkshop = tag.getUUID("SchedulerCursor");
        for (String key : records.getAllKeys()) {
            UUID id;
            try { id = UUID.fromString(key); }
            catch (IllegalArgumentException malformed) { data.unknown = tag.copy(); break; }
            var raw = records.getCompound(key);
            try {
                var w = DollWorkshop.load(raw, () -> data.changed(id));
                if (!id.equals(w.id)) throw new IllegalArgumentException("Workshop identity mismatch");
                data.workshops.put(id, w);
                if (w.needsTick()) data.scheduled.add(id);
            } catch (RuntimeException badRecord) {
                data.preserved.put(id, raw.copy());
                Gensokyou.LOGGER.error("Preserving unreadable doll workshop {}", id, badRecord);
            }
        }
        if (data.scheduled.contains(data.lastWorkshop)) {
            UUID visited;
            do {
                visited = data.scheduled.removeFirst();
                data.scheduled.add(visited);
            } while (!visited.equals(data.lastWorkshop));
        }
        return data;
    }

    @Override public void save(File destination, HolderLookup.Provider registries) {
        if (isDirty() && durable) write(destination.toPath(), registries);
    }

    /** Cross-file handoffs use a verified replace before letting either side reopen. */
    private boolean write(Path path, HolderLookup.Provider registries) {
        if (!durable || unknown != null) return false;
        try {
            Files.createDirectories(path.getParent());
            CompoundTag envelope = new CompoundTag();
            envelope.put("data", save(new CompoundTag(), registries));
            NbtUtils.addCurrentDataVersion(envelope);
            Path pending = path.resolveSibling(path.getFileName() + ".pending");
            NbtIo.writeCompressed(envelope, pending);
            Files.move(pending, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            if (!envelope.equals(NbtIo.readCompressed(path, NbtAccounter.unlimitedHeap()))) throw new IOException("Read-back mismatch");
            setDirty(false);
            return true;
        } catch (IOException | RuntimeException error) {
            Gensokyou.LOGGER.error("Doll handoff persistence failed at {}", path, error);
            durable = false;
            workshops.values().forEach(w -> w.frozen = true);
            return false;
        }
    }

    void flush(ServerLevel level) {
        if (!write(file(level), level.registryAccess())) throw new IllegalStateException("persistence_failed");
    }

    DollWorkshop attach(ServerLevel level, RitualCoreBlockEntity core, DollTaskLibrary library, long epoch, CompoundTag history, long balance) {
        if (!durable || unknown != null || preserved.containsKey(library.id()) || core.migrationBlocked()) return null;
        var layout = ModelRitualLayout.at(core.getBlockState());
        if (layout == null || !layout.pattern().equals(RitualBehaviors.DOLL_ORCHESTRATION)) return null;
        var key = layout.id() + "/" + layout.version() + "/" + layout.facing();
        var w = workshops.get(library.id());
        if (w != null && !w.retired) {
            if (!w.active() || !w.anchor.equals(core.getBlockPos()) || !w.layout.equals(key) || epoch > 0 && epoch != w.epoch) return null;
            return w;
        }
        if (epoch > 0 && history == null) return null;
        long next = history == null ? 1 : history.getLong("NextEpoch");
        if (next < 1 || w != null && (w.epoch >= next || !w.dolls.isEmpty())) return null;
        for (ServerLevel dimension : level.getServer().getAllLevels()) {
            var other = get(dimension).workshops.get(library.id());
            if (other != null && !other.retired) return null;
        }
        UUID id = library.id();
        w = new DollWorkshop(library, core.getBlockPos(), layout.level(), key, next, balance, () -> changed(id));
        if (history != null) w.readJobs(history);
        workshops.put(w.id, w);
        changed(id);
        flush(level);
        return w;
    }

    static Vec3 locator(BlockPos anchor, ModelRitualLayout.Slot slot) {
        return Vec3.atBottomCenterOf(anchor).add(slot.x() / 16, slot.y() / 16, slot.z() / 16);
    }

    static DollWorkshop workshop(RitualPedestalBlockEntity stand) {
        if (!(stand.getLevel() instanceof ServerLevel level)) return null;
        var core = ModelRitualAssembly.core(level, stand.getBlockPos());
        if (core == null || !core.isPattern(RitualBehaviors.DOLL_ORCHESTRATION)
                || !(core.existingBehaviorState(RitualBehaviors.DOLL_ORCHESTRATION) instanceof DollWorkshopState state)) return null;
        var w = state.runtime();
        return w != null && w.active() && w == get(level).workshops.get(w.id) ? w : null;
    }

    private static boolean duplicate(ServerLevel level, UUID id, DollWorkshop owner, BlockPos stand) {
        for (ServerLevel dimension : level.getServer().getAllLevels()) {
            var ledger = get(dimension);
            if (!ledger.durable || ledger.unknown != null) return true;
            for (var w : ledger.workshops.values()) {
                for (var d : w.dolls.values()) if (id.equals(d.id) && (owner != w || !stand.equals(d.stand))) return true;
            }
        }
        return false;
    }

    public static boolean permits(RitualPedestalBlockEntity stand, ItemStack stack) {
        var w = workshop(stand);
        if (w == null || w.dolls.containsKey(stand.getBlockPos()) || !(stack.getItem() instanceof DollItem)) return false;
        DollIdentity identity = stack.get(ModDataComponents.DOLL_IDENTITY.get());
        return identity == null || !duplicate((ServerLevel) stand.getLevel(), identity.id(), w, stand.getBlockPos());
    }

    public static void changed(RitualPedestalBlockEntity stand) {
        if (!(stand.getLevel() instanceof ServerLevel level) || !stand.dollSlot()) return;
        var w = workshop(stand);
        if (w == null) return;
        var layout = ModelRitualAssembly.link(level, stand.getBlockPos());
        if (layout != null) get(level).sync(level, w, stand, layout.layout());
    }

    void reconcile(ServerLevel level, DollWorkshop w, ModelRitualLayout layout) {
        for (var pos : layout.pedestalPositions(w.anchor)) {
            if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof RitualPedestalBlockEntity stand) sync(level, w, stand, layout);
            if (w.frozen) break;
        }
        if (w.active()) w.homeAvailable();
    }

    private void quarantine(ServerLevel level, DollWorkshop w, DollDeployment d) {
        if (d != null && d.inventory != null) d.custody = Custody.RECOVERY;
        w.frozen = true;
        cleanup(new World(level, w));
        setDirty();
    }

    private void sync(ServerLevel level, DollWorkshop w, RitualPedestalBlockEntity p, ModelRitualLayout layout) {
        BlockPos pos = p.getBlockPos();
        var old = w.dolls.get(pos);
        ItemStack stack = p.getHeld();
        DollIdentity identity = stack.get(ModDataComponents.DOLL_IDENTITY.get());
        boolean same = old != null && identity != null && old.id.equals(identity.id()) && old.seed == identity.appearanceSeed()
                && stack.getCount() == 1 && stack.getItem() instanceof DollItem && old.sourceVersion == p.dollVersion();
        if (old != null && old.locked()) {
            // Only the prepared checkout can legitimately predate the durable source seal.
            if (!same || old.custody == Custody.RECOVERY || !(p.matchesSeal(w.id, w.epoch, old.sourceVersion)
                    || old.custody == Custody.CHECKOUT && p.dollSeal() == null)) quarantine(level, w, old);
            p.setDollWorking(true);
            return;
        }
        if (p.dollSeal() != null) {
            if (!same || !p.matchesSeal(w.id, w.epoch, old.sourceVersion)) {
                quarantine(level, w, old);
                return;
            }
            p.finishCustody();
        }
        if (same) return;
        if (w.dolls.remove(pos) != null) changed(w.id);
        if (!(stack.getItem() instanceof DollItem) || stack.getCount() != 1) return;
        if (identity == null) { DollItem.uuid(stack); p.markHeldChanged(); identity = stack.get(ModDataComponents.DOLL_IDENTITY.get()); }
        if (duplicate(level, identity.id(), w, pos)) return;
        for (var slot : layout.slots()) if (w.anchor.offset(slot.cell()).equals(pos)) {
            w.dolls.put(pos, new DollDeployment(identity.id(), w.id, w.epoch, identity.appearanceSeed(), pos,
                    locator(w.anchor, slot), p.dollVersion()));
            changed(w.id);
            return;
        }
    }

    public static boolean locked(RitualPedestalBlockEntity stand) {
        if (stand.dollSeal() != null) return true;
        if (!(stand.getLevel() instanceof ServerLevel level) || !stand.dollSlot()) return false;
        var ledger = get(level);
        if (!ledger.durable || ledger.unknown != null || MigrationLedger.get(level).blocked(level, stand.getBlockPos())) return true;
        for (var w : ledger.workshops.values()) {
            var d = w.dolls.get(stand.getBlockPos());
            if (d != null && (d.locked() || w.frozen)) return true;
        }
        return false;
    }

    public static ItemStack contents(RitualPedestalBlockEntity stand) {
        if (!(stand.getLevel() instanceof ServerLevel level) || !stand.dollSlot()) return stand.getHeld().copy();
        var w = workshop(stand);
        var d = w == null ? null : w.dolls.get(stand.getBlockPos());
        if (d == null || !d.locked()) {
            if (locked(stand)) throw new IllegalArgumentException("recovery");
            return stand.getHeld().copy();
        }
        if (d.custody != Custody.REMOTE || !stand.matchesSeal(w.id, w.epoch, d.sourceVersion)) throw new IllegalArgumentException("recovery");
        return item(level, d);
    }

    private static ItemStack item(ServerLevel level, DollDeployment d) {
        var stack = ItemStack.parse(level.registryAccess(), d.inventory).orElseThrow(() -> new IllegalArgumentException("recovery"));
        var identity = stack.get(ModDataComponents.DOLL_IDENTITY.get());
        if (identity == null || !identity.id().equals(d.id) || identity.appearanceSeed() != d.seed || stack.getCount() != 1)
            throw new IllegalArgumentException("recovery");
        return stack;
    }

    static final class World implements DollWorkshop.Environment {
        final ServerLevel level;
        final DollWorkshop w;
        World(ServerLevel level, DollWorkshop w) { this.level = level; this.w = w; }

        RitualPedestalBlockEntity source(DollDeployment d) {
            if (!level.hasChunkAt(d.stand) || !(level.getBlockEntity(d.stand) instanceof RitualPedestalBlockEntity p)) return null;
            var identity = p.getHeld().get(ModDataComponents.DOLL_IDENTITY.get());
            return identity != null && identity.id().equals(d.id) && identity.appearanceSeed() == d.seed
                    && p.dollVersion() == d.sourceVersion && p.modelOffset() != null
                    && d.stand.subtract(p.modelOffset()).equals(w.anchor)
                    && (workshop(p) == w || w.retired && d.custody == Custody.CHECKIN) ? p : null;
        }

        @Override public boolean checkout(DollDeployment d) {
            var p = source(d);
            if (p == null || p.isDollWorking() || p.dollSeal() != null || workshop(p) != w) return false;
            d.inventory = (CompoundTag) p.getHeld().save(level.registryAccess());
            d.custody = Custody.CHECKOUT;
            // Commit all sources in one batch. Assignment follows the durable seal.
            return false;
        }

        @Override public void checkin(DollDeployment d) {
            if (source(d) != null && level.hasChunkAt(w.anchor)) d.custody = Custody.CHECKIN;
        }
        @Override public boolean ready(long chunk) { return DollTickets.ready(level, chunk); }
        @Override public void validate(DollWorldTarget target, String node) { target.validateMovement(level, node); }
        private DollTickets.Demand demand(DollExecution e) {
            return new DollTickets.Demand(new DollTickets.Owner(level, w.id, w.epoch), e.targetChunk(), e.id);
        }
        @Override public int request(DollExecution e) { return DollTickets.request(demand(e)); }
        @Override public void release(DollExecution e) {
            budget().release(e.id);
            if (e.locked != null) DollTickets.release(demand(e));
        }
        @Override public ResourceLocation dimension() { return level.dimension().location(); }
        @Override public DollQueryBudget budget() { return get(level).queries; }
        @Override public DollValue.Sequence backpack(DollDeployment d) {
            ItemStack stack;
            try { stack = item(level, d); }
            catch (RuntimeException badStack) { throw new IllegalArgumentException("sensor_custody"); }
            if (!(stack.getItem() instanceof DollItem)) throw new IllegalArgumentException("sensor_custody");
            var inventory = DollInventory.load(stack);
            var items = new ArrayList<DollValue>();
            for (int i = 0; i < DollInventory.BACKPACK_SIZE; i++) {
                var slot = inventory.get(i);
                if (!slot.isEmpty()) items.add(new DollValue.Demand(
                        new DollValue.ItemType(BuiltInRegistries.ITEM.getKey(slot.getItem())), slot.getCount()));
            }
            return new DollValue.Sequence("item", items);
        }
        @Override public DollChestSearch.Area area(DollExecution job) {
            var player = level.getServer().getPlayerList().getPlayer(job.dispatcher);
            var reader = player != null && player.serverLevel() == level ? player
                    : FakePlayerFactory.get(level, new GameProfile(job.dispatcher, "[DollReader]"));
            var migration = MigrationLedger.get(level);
            return new DollChestSearch.Area() {
                public boolean inside(BlockPos p) { return level.isInWorldBounds(p) && level.getWorldBorder().isWithinBounds(p); }
                public boolean readable(BlockPos p) { return level.mayInteract(reader, p) && !migration.blocked(level, p); }
                public DollChestSearch.Chunk loaded(int x, int z) {
                    var chunk = level.getChunkSource().getChunkNow(x, z);
                    return chunk == null ? null : p -> chunk.getBlockState(p).is(Blocks.CHEST);
                }
            };
        }
        @Override public void display(DollDeployment d, boolean visible) {
            if (visible) DollFlightObservers.track(level, d, false);
            else DollFlightObservers.remove(level, d);
        }
        @Override public void hover(DollDeployment d) { DollFlightObservers.track(level, d, true); }
    }

    private void handoffs(World world) {
        var w = world.w;
        var level = world.level;
        Map<DollDeployment, RitualPedestalBlockEntity> transfer = new LinkedHashMap<>();
        for (var d : w.dolls.values()) {
            if (d.custody != Custody.CHECKOUT && d.custody != Custody.CHECKIN) continue;
            var p = world.source(d);
            if (p == null) continue;
            if (p.dollSeal() != null && !p.matchesSeal(w.id, w.epoch, d.sourceVersion)
                    || p.dollSeal() == null && (d.custody == Custody.CHECKIN && !w.retired || !ItemStack.matches(p.getHeld(), item(level, d)))) {
                quarantine(level, w, d);
                return;
            }
            transfer.put(d, p);
        }
        if (transfer.isEmpty()) return;
        flush(level);
        transfer.forEach((d, p) -> p.sealDoll(w.id, w.epoch, d.sourceVersion, item(level, d)));
        RitualMigration.persistBlocks(level, MigrationContents.snapshot(level, transfer.keySet().stream().map(d -> d.stand).toList()));
        for (var d : transfer.keySet()) {
            if (d.custody == Custody.CHECKOUT) {
                d.custody = Custody.REMOTE;
                d.location = Location.HOME_PENDING;
                d.trip = DollJourney.start(d.home, d.home, DollJourney.INITIAL);
                world.hover(d);
            } else {
                d.inventory = null;
                d.trip = null;
                d.custody = Custody.STAND;
                d.location = Location.SEATED;
            }
        }
        flush(level);
        transfer.forEach((d, p) -> {
            if (d.locked()) return;
            p.finishCustody();
            DollFlightObservers.finish(level, d, !w.retired);
        });
        // An interrupted checkout can finish after its job was stopped. Reconcile that doll next tick.
        if (transfer.keySet().stream().anyMatch(d -> d.location == Location.HOME_PENDING)) w.homeAvailable();
    }

    private boolean restoredDisplays;
    private static void restoreDisplays(ServerLevel level, DollWorkshop w) {
        if (!w.active()) return;
        for (var d : w.dolls.values()) {
            if (d.trip == null || d.custody != Custody.REMOTE && d.custody != Custody.CHECKIN) continue;
            boolean moving = d.location == Location.RETURNING || w.jobs.values().stream()
                    .anyMatch(e -> e.id.equals(d.assignment) && e.status == DollExecution.Status.RUNNING && e.paid);
            DollFlightObservers.track(level, d, !moving);
        }
    }

    public void tick(ServerLevel level) {
        int now = level.getServer().getTickCount();
        if (!durable || unknown != null || now == lastTick) return;
        lastTick = now;
        queries.beginTick();
        if (!restoredDisplays) {
            workshops.values().forEach(w -> restoreDisplays(level, w));
            restoredDisplays = true;
        }
        if (scheduled.isEmpty()) return;
        // Snapshot a bounded prefix. Dirty callbacks during processing only enqueue future work.
        int count = Math.min(MAX_WORKSHOPS_PER_TICK, scheduled.size());
        var batch = new ArrayList<UUID>(count);
        for (int i = 0; i < count; i++) batch.add(scheduled.removeFirst());
        for (UUID id : batch) {
            var w = workshops.get(id);
            if (w == null || w.frozen) continue;
            lastWorkshop = id;
            var world = new World(level, w);
            try {
                if (MigrationLedger.get(level).blocked(level, w.anchor)) {
                    w.jobs.values().forEach(job -> queries.release(job.id));
                    continue;
                }
                if (w.retired) {
                    finishRevocation(world);
                    continue;
                }
                if (!w.active() || !w.hasWork()) continue;
                w.tick(world);
                handoffs(world);
            } catch (RuntimeException failure) {
                w.frozen = true;
                cleanup(world);
                setDirty();
                Gensokyou.LOGGER.error("Doll workshop {} frozen for recovery", w.id, failure);
            } finally {
                changed(id);
            }
        }
    }

    private static void cleanup(World world) {
        world.w.jobs.values().forEach(world::release);
        world.w.dolls.values().forEach(d -> world.display(d, false));
    }

    private void finishRevocation(World world) {
        var w = world.w;
        handoffs(world);
        if (w.frozen) return;
        // A crash can leave the committed check-in on disk with the last source seal still present.
        var opened = new ArrayList<BlockPos>();
        for (var d : w.dolls.values()) {
            if (d.locked() || !world.level.hasChunkAt(d.stand)) continue;
            if (world.level.getBlockEntity(d.stand) instanceof RitualPedestalBlockEntity p
                    && p.matchesSeal(w.id, w.epoch, d.sourceVersion)) {
                var identity = p.getHeld().get(ModDataComponents.DOLL_IDENTITY.get());
                if (identity == null || !identity.id().equals(d.id) || identity.appearanceSeed() != d.seed) {
                    quarantine(world.level, w, d);
                    return;
                }
                p.finishCustody();
            }
            opened.add(d.stand);
        }
        if (!opened.isEmpty()) {
            RitualMigration.persistBlocks(world.level, MigrationContents.snapshot(world.level, opened));
            opened.forEach(w.dolls::remove);
            setDirty();
        }
    }

    public static void freezeMigration(ServerLevel level, MigrationLedger.Record record) {
        CompoundTag before = record.data().getCompound("DollBefore");
        if (before.isEmpty()) return;
        var ledger = get(level);
        var w = ledger.workshops.get(before.getCompound("Library").getUUID("Id"));
        if (w == null || !w.active() || !w.save().equals(before)) throw new IllegalStateException("stale_workshop");
        w.frozen = true;
        w.migration = record.id();
        cleanup(new World(level, w));
        ledger.flush(level);
    }

    public static void finishMigration(ServerLevel level, MigrationLedger.Record record, boolean rollback) {
        var before = record.data().getCompound("DollBefore");
        if (before.isEmpty()) return;
        var ledger = get(level);
        var w = ledger.workshops.get(before.getCompound("Library").getUUID("Id"));
        if (w == null || !record.id().equals(w.migration) || w.epoch != before.getLong("Epoch"))
            throw new IllegalStateException("stale_migration");
        if (rollback) {
            UUID id = w.id;
            ledger.workshops.put(id, DollWorkshop.load(before, () -> ledger.changed(id)));
            restoreDisplays(level, ledger.workshops.get(id));
        } else {
            w.dolls.clear();
            w.jobs.clear();
            w.retired = true;
        }
        ledger.changed(w.id);
        ledger.flush(level);
    }

    /** A missing neighbour is not evidence of a destroyed model. */
    public static void validateLoss(ServerLevel level, RitualCoreBlockEntity core) {
        var layout = ModelRitualLayout.at(core.getBlockState());
        if (layout == null || !layout.pattern().equals(RitualBehaviors.DOLL_ORCHESTRATION)) return;
        for (var cell : layout.cells().keySet()) if (!level.hasChunkAt(core.getBlockPos().offset(cell))) return;
        revoke(level, core.getBlockPos());
    }

    public static void removeStand(ServerLevel level, RitualPedestalBlockEntity p) {
        if (p.modelOffset() != null) revoke(level, p.getBlockPos().subtract(p.modelOffset()));
    }

    public static void revoke(ServerLevel level, BlockPos anchor) {
        if (RitualMigration.writing(level) || MigrationLedger.get(level).blocked(level, anchor)) return;
        var ledger = get(level);
        for (var w : ledger.workshops.values()) {
            if (!w.anchor.equals(anchor) || !w.active()) continue;
            var world = new World(level, w);
            cleanup(world);
            var history = w.history();
            long balance = w.settlement();
            w.jobs.clear();
            w.readJobs(history);
            w.retired = true;
            w.dolls.values().removeIf(d -> !d.locked());
            for (var d : w.dolls.values()) {
                d.assignment = null;
                d.custody = Custody.CHECKIN;
            }
            ledger.flush(level);
            ledger.finishRevocation(world);
            ledger.changed(w.id);
            if (level.hasChunkAt(anchor) && level.getBlockEntity(anchor) instanceof RitualCoreBlockEntity core
                    && core.existingBehaviorState(RitualBehaviors.DOLL_ORCHESTRATION) instanceof DollWorkshopState state) {
                state.revoked(history, balance);
                core.markDirty();
            }
            ledger.flush(level);
        }
    }
}
