package com.bitsson.gensokyou.ritual.migration;

import com.bitsson.gensokyou.Gensokyou;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

import java.io.File;
import java.nio.file.*;
import java.util.*;

/** Durable world-local reservations, outbox and permanent consumption tombstones. */
public final class MigrationLedger extends SavedData {
    public static final String FILE_ID = "gensokyou_ritual_migrations";
    public enum Stage { PACKING, PACKED, PACK_PUBLISHING, SEALED, APPLYING, RESTORED, UNPACK_PUBLISHING, COMPLETED, CANCELLED, FROZEN }

    public static final class Record {
        private final CompoundTag data;
        private Record(CompoundTag data) { this.data = data; }
        public UUID id() { return data.getUUID("Id"); }
        public Stage stage() { return Stage.valueOf(data.getString("Stage")); }
        public CompoundTag data() { return data; }
        public MigrationToken token() {
            CompoundTag structure = data.getCompound("Structure");
            return new MigrationToken(id(), net.minecraft.resources.ResourceLocation.parse(structure.getString("Pattern")), structure.getInt("Level"));
        }
    }

    private final Map<UUID, Record> records = new LinkedHashMap<>();
    private final Map<String, Set<Long>> reservations = new HashMap<>();
    private final Map<UUID, Integer> flights = new HashMap<>();
    private boolean durable = true;

    public static MigrationLedger get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(() -> {
            if (Files.exists(path(level))) throw new IllegalStateException("Unreadable ritual migration ledger");
            return new MigrationLedger();
        }, MigrationLedger::load), FILE_ID);
    }

    public static MigrationLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        MigrationLedger ledger = new MigrationLedger();
        if (tag.getInt("Version") != 1) throw new IllegalArgumentException("Unsupported migration ledger version");
        for (Tag value : tag.getList("Records", Tag.TAG_COMPOUND)) {
            CompoundTag data = ((CompoundTag) value).copy();
            Record record = new Record(data);
            Stage stage = record.stage();
            if (stage != Stage.SEALED && stage != Stage.COMPLETED && stage != Stage.CANCELLED && stage != Stage.FROZEN) {
                // A process restart cannot prove which world/entity writes survived. Keep all evidence.
                data.putString("InterruptedStage", stage.name());
                data.putString("Stage", Stage.FROZEN.name());
                data.putString("Reason", "interrupted_" + stage.name().toLowerCase(Locale.ROOT));
                ledger.setDirty();
            }
            if (compact(data)) ledger.setDirty();
            if (ledger.records.put(record.id(), record) != null) throw new IllegalArgumentException("Duplicate migration UUID");
        }
        ledger.reindex();
        return ledger;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("Version", 1);
        ListTag list = new ListTag();
        records.values().forEach(record -> list.add(record.data.copy()));
        tag.put("Records", list);
        return tag;
    }

    public Record record(UUID id) { return records.get(id); }
    public Collection<Record> records() { return Collections.unmodifiableCollection(records.values()); }
    public int flightDisposition(UUID id) { return flights.getOrDefault(id, 0); }

    public Record begin(ServerLevel level, CompoundTag plan) {
        Record record = create(plan, Stage.PACKING);
        if (!flush(level)) {
            // Keep the reservation until durability can be established, even if the write partially succeeded.
            freeze(level, record, "reservation_persistence_failed");
            throw new IllegalStateException("persistence_failed");
        }
        return record;
    }

    /** No world write or voucher is issued here; expand persists APPLYING before its first write. */
    public Record beginFresh(CompoundTag plan) {
        CompoundTag fresh = plan.copy();
        fresh.putBoolean("Fresh", true);
        return create(fresh, Stage.SEALED);
    }

    private Record create(CompoundTag plan, Stage stage) {
        CompoundTag data = plan.copy();
        data.putUUID("Id", UUID.randomUUID());
        data.putString("Stage", stage.name());
        Record record = new Record(data);
        records.put(record.id(), record);
        reindex();
        return record;
    }

    public void transition(ServerLevel level, Record record, Stage next) {
        record.data.putString("Stage", next.name());
        CompoundTag evidence = next == Stage.COMPLETED || next == Stage.CANCELLED ? record.data.copy() : null;
        compact(record.data);
        reindex();
        if (!flush(level)) {
            // A failed terminal write must retain the full evidence before freezing.
            if (evidence != null) {
                for (String key : Set.copyOf(record.data.getAllKeys())) record.data.remove(key);
                for (String key : evidence.getAllKeys()) record.data.put(key, evidence.get(key));
            }
            freeze(level, record, "transition_persistence_failed");
            throw new IllegalStateException("persistence_failed");
        }
    }

    /** Completed receipts need membership, not a second authoritative copy of world inventories. */
    private static boolean compact(CompoundTag data) {
        Stage stage = Stage.valueOf(data.getString("Stage"));
        if (stage != Stage.COMPLETED && stage != Stage.CANCELLED || data.getBoolean("Compact")) return false;
        for (String key : List.of("SourceBefore", "SourceAfter", "TargetBefore", "Cells", "PackDrops", "UnpackDrops")) data.remove(key);
        CompoundTag identity = new CompoundTag();
        var structure = data.getCompound("Structure");
        if (structure.contains("Pattern")) identity.putString("Pattern", structure.getString("Pattern"));
        identity.putInt("Level", structure.getInt("Level"));
        data.put("Structure", identity);
        if (stage == Stage.COMPLETED) {
            CompoundTag receipt = new CompoundTag();
            for (String key : data.getCompound("TargetAfter").getAllKeys()) receipt.put(key, new CompoundTag());
            data.put("TargetAfter", receipt);
        } else data.remove("TargetAfter");
        ListTag flights = new ListTag();
        if (stage == Stage.COMPLETED) for (Tag value : data.getList("SourceFlights", Tag.TAG_COMPOUND)) {
            var old = (CompoundTag) value;
            var flight = new CompoundTag();
            flight.putUUID("Id", old.getUUID("Id"));
            flights.add(flight);
        }
        data.put("SourceFlights", flights);
        Set<String> retained = stage == Stage.COMPLETED
                ? Set.of("Id", "Stage", "Structure", "SourceDim", "Source", "TargetDim", "Target", "TargetAfter", "SourceFlights", "SourceCommitted")
                : Set.of("Id", "Stage", "Structure", "SourceDim", "Source", "TargetDim", "Target");
        for (String key : Set.copyOf(data.getAllKeys())) if (!retained.contains(key)) data.remove(key);
        data.putBoolean("Compact", true);
        return true;
    }

    public void freeze(ServerLevel level, Record record, String reason) {
        if (record.stage() != Stage.FROZEN) record.data.putString("InterruptedStage", record.stage().name());
        record.data.putString("Stage", Stage.FROZEN.name());
        record.data.putString("Reason", reason);
        reindex();
        flush(level);
        Gensokyou.LOGGER.error("Ritual migration {} frozen: {} (source {} {})", record.id(), reason,
                record.data.getString("SourceDim"), BlockPos.of(record.data.getLong("Source")));
    }

    public boolean blocked(ServerLevel level, BlockPos position) {
        return !durable || reservations.getOrDefault(level.dimension().location().toString(), Set.of()).contains(position.asLong());
    }

    public boolean receiptBlocked(ServerLevel level, BlockPos position, CompoundTag persistent) {
        if (blocked(level, position)) return true;
        if (!persistent.hasUUID("RitualMigrationId")) return false;
        Record record = records.get(persistent.getUUID("RitualMigrationId"));
        return record == null || record.stage() != Stage.COMPLETED
                || !record.data.getString("TargetDim").equals(level.dimension().location().toString())
                || !record.data.getCompound("TargetAfter").contains(Long.toString(position.asLong()));
    }

    private void reindex() {
        reservations.clear();
        flights.clear();
        for (Record record : records.values()) {
            Stage stage = record.stage();
            if (stage != Stage.CANCELLED) for (Tag value : record.data.getList("SourceFlights", Tag.TAG_COMPOUND)) {
                var flight = (CompoundTag) value;
                flights.put(flight.getUUID("Id"), record.data.getBoolean("SourceCommitted") ? 2 : 1);
            }
            if (stage == Stage.COMPLETED || stage == Stage.CANCELLED || stage == Stage.SEALED) continue;
            CompoundTag data = record.data;
            boolean target = data.contains("TargetDim");
            String dim = data.getString(target ? "TargetDim" : "SourceDim");
            CompoundTag cells = data.getCompound(target ? "TargetBefore" : "SourceBefore");
            Set<Long> positions = reservations.computeIfAbsent(dim, key -> new HashSet<>());
            cells.getAllKeys().forEach(key -> positions.add(Long.parseLong(key)));
        }
    }

    @Override
    public synchronized void save(File file, HolderLookup.Provider registries) {
        if (isDirty()) writeConfirmed(file.toPath(), registries);
    }

    public synchronized boolean flush(ServerLevel level) {
        setDirty();
        return writeConfirmed(path(level), level.registryAccess());
    }

    private boolean writeConfirmed(Path destination, HolderLookup.Provider registries) {
        try {
            Files.createDirectories(destination.getParent());
            CompoundTag envelope = new CompoundTag();
            envelope.put("data", save(new CompoundTag(), registries));
            NbtUtils.addCurrentDataVersion(envelope);
            Path pending = destination.resolveSibling(destination.getFileName() + ".pending");
            NbtIo.writeCompressed(envelope, pending);
            Files.move(pending, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            if (!envelope.equals(NbtIo.readCompressed(destination, NbtAccounter.unlimitedHeap()))) throw new java.io.IOException("Ledger read-back mismatch");
            durable = true;
            setDirty(false);
            return true;
        } catch (Exception failure) {
            durable = false;
            setDirty();
            Gensokyou.LOGGER.error("Cannot persist ritual migration ledger", failure);
            return false;
        }
    }

    private static Path path(ServerLevel level) {
        return level.getServer().getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE_ID + ".dat");
    }
}
