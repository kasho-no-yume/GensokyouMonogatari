package com.bitsson.gensokyou.ritual.behavior;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.CrystalBlockEntity;
import com.bitsson.gensokyou.ritual.SpiritPowerAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.function.Consumer;

/** Historical inventory only. Ordinary custody never writes inventory into this ledger. */
public final class WujinzangRecovery extends SavedData {
    public static final String FILE_ID = "gensokyou_wujinzang_recovery";
    public enum Status { PRESERVED, APPLYING, COMPLETED, FROZEN }

    public static final class Record {
        public final UUID id;
        public final String dimension;
        public final long source;
        public final String sourceKey;
        private final CompoundTag original;
        public final Long target;
        public Status status;
        public String reason;

        private Record(UUID id, String dimension, long source, String sourceKey, CompoundTag original,
                       Long target, Status status, String reason) {
            this.id = id;
            this.dimension = dimension;
            this.source = source;
            this.sourceKey = sourceKey;
            this.original = original.copy();
            this.target = target;
            this.status = status;
            this.reason = reason;
        }

        public CompoundTag original() { return original.copy(); }
    }

    private final Map<UUID, Record> records = new LinkedHashMap<>();
    private boolean durable = true;

    public static WujinzangRecovery get(ServerLevel level) {
        ServerLevel overworld = level.getServer().overworld();
        return overworld.getDataStorage().computeIfAbsent(new Factory<>(() -> {
            // DimensionDataStorage otherwise silently replaces unreadable data with an empty ledger.
            if (Files.exists(path(level))) throw new IllegalStateException("Unreadable Wujinzang recovery ledger");
            return new WujinzangRecovery();
        }, WujinzangRecovery::load), FILE_ID);
    }

    private static Path path(ServerLevel level) {
        return level.getServer().getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE_ID + ".dat");
    }

    public static WujinzangRecovery load(CompoundTag tag, HolderLookup.Provider registries) {
        WujinzangRecovery ledger = new WujinzangRecovery();
        for (Tag value : tag.getList("Records", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            UUID id = entry.getUUID("Id");
            Record record = new Record(id, entry.getString("Dimension"), entry.getLong("Source"),
                    entry.getString("SourceKey"), entry.getCompound("Original"),
                    entry.contains("Target", Tag.TAG_LONG) ? entry.getLong("Target") : null,
                    Status.valueOf(entry.getString("Status")), entry.getString("Reason"));
            if (ledger.records.put(id, record) != null) throw new IllegalArgumentException("Duplicate recovery identity");
        }
        return ledger;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Record record : records.values()) {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Id", record.id);
            entry.putString("Dimension", record.dimension);
            entry.putLong("Source", record.source);
            entry.putString("SourceKey", record.sourceKey);
            entry.put("Original", record.original.copy());
            if (record.target != null) entry.putLong("Target", record.target);
            entry.putString("Status", record.status.name());
            entry.putString("Reason", record.reason);
            list.add(entry);
        }
        tag.put("Records", list);
        return tag;
    }

    /** Override the asynchronous vanilla writer: every write uses the same synchronous boundary. */
    @Override
    public synchronized void save(File file, HolderLookup.Provider registries) {
        if (isDirty()) writeConfirmed(file.toPath(), registries);
    }

    public synchronized boolean flush(ServerLevel level) {
        return writeConfirmed(path(level), level.registryAccess());
    }

    private boolean writeConfirmed(Path destination, HolderLookup.Provider registries) {
        try {
            Files.createDirectories(destination.getParent());
            CompoundTag snapshot = new CompoundTag();
            snapshot.put("data", save(new CompoundTag(), registries));
            NbtUtils.addCurrentDataVersion(snapshot);
            Path temporary = destination.resolveSibling(destination.getFileName() + ".pending");
            NbtIo.writeCompressed(snapshot, temporary);
            try {
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException unsupported) {
                // Never replace the last good ledger without an atomic rename.
                throw new IOException("Recovery ledger requires atomic replacement", unsupported);
            }
            if (!snapshot.equals(NbtIo.readCompressed(destination, NbtAccounter.unlimitedHeap()))) {
                throw new IOException("Recovery ledger read-back mismatch");
            }
            durable = true;
            setDirty(false);
            return true;
        } catch (IOException failure) {
            durable = false;
            setDirty();
            Gensokyou.LOGGER.error("Wujinzang compatibility preservation failed; source must remain intact", failure);
            return false;
        }
    }

    public static String fingerprint(Tag tag) {
        StringBuilder canonical = new StringBuilder();
        appendCanonical(tag, canonical);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void appendCanonical(Tag tag, StringBuilder out) {
        out.append(tag.getId()).append(':');
        if (tag instanceof CompoundTag compound) {
            for (String key : new TreeSet<>(compound.getAllKeys())) {
                out.append(key.length()).append(':').append(key);
                appendCanonical(compound.get(key), out);
            }
        } else if (tag instanceof ListTag list) {
            out.append(list.size()).append(':');
            for (Tag child : list) appendCanonical(child, out);
        } else out.append(tag);
        out.append(';');
    }

    public static CompoundTag contentsOnly(CompoundTag raw) {
        CompoundTag contents = new CompoundTag();
        contents.putString("Mode", raw.contains("Mode") ? raw.getString("Mode") : "TOTAL");
        contents.put("Entries", raw.getList("Entries", Tag.TAG_COMPOUND).copy());
        return contents;
    }

    public boolean preserve(ServerLevel level, SpiritPowerAccess core, CompoundTag vault) {
        return preserve(level, core, vault, stage -> {});
    }

    public boolean preserve(ServerLevel level, SpiritPowerAccess core, CompoundTag vault, Consumer<String> checkpoint) {
        CompoundTag orphans = vault.getCompound("Orp");
        if (orphans.isEmpty()) return true;
        String dimension = level.dimension().location().toString();
        for (String key : orphans.getAllKeys()) {
            CompoundTag raw = orphans.getCompound(key);
            String identity = dimension + ":" + core.getBlockPos().asLong() + ":" + key + ":" + fingerprint(raw);
            UUID id = UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
            if (!records.containsKey(id)) {
                // Old Orp entries normally lack this evidence. Seg/Lvl can have been overwritten
                // by an earlier downgrade: they cannot prove the origin of an orphan entry.
                boolean located = raw.contains("SourcePos", Tag.TAG_LONG)
                        && dimension.equals(raw.getString("SourceDim"));
                Record record = new Record(id, dimension, core.getBlockPos().asLong(), key, raw,
                        located ? raw.getLong("SourcePos") : null,
                        located ? Status.PRESERVED : Status.FROZEN,
                        located ? "awaiting_restore" : "missing_source_evidence");
                records.put(id, record);
                setDirty();
                Gensokyou.LOGGER.warn("Wujinzang legacy record {} at {} {}: {}", id, dimension,
                        core.getBlockPos(), record.reason);
            }
        }
        if (!flush(level)) return false;
        checkpoint.accept("preserved");
        vault.remove("Orp");
        core.markDirty();
        checkpoint.accept("source_cleared");
        return true;
    }

    public List<Record> unresolved(ServerLevel level, BlockPos source) {
        String dimension = level.dimension().location().toString();
        return records.values().stream().filter(record -> record.dimension.equals(dimension)
                && record.source == source.asLong() && record.status != Status.COMPLETED).toList();
    }

    public Record record(UUID id) { return records.get(id); }

    public boolean blocked(ServerLevel level, BlockPos target, UUID receipt) {
        if (!durable) return true;
        if (receipt != null) {
            Record record = records.get(receipt);
            if (record == null || record.status != Status.COMPLETED || record.target == null
                    || record.target != target.asLong() || !record.dimension.equals(level.dimension().location().toString())) return true;
        }
        return records.values().stream().anyMatch(record -> record.target != null && record.target == target.asLong()
                && record.dimension.equals(level.dimension().location().toString())
                && (record.status == Status.APPLYING || record.status == Status.FROZEN));
    }

    public void recoverSource(ServerLevel level, BlockPos source) {
        for (Record record : unresolved(level, source)) {
            if (record.status != Status.FROZEN) recover(level, record.id, stage -> {});
        }
    }

    private boolean transition(ServerLevel level, Record record, Status next, String reason) {
        Status old = record.status;
        String oldReason = record.reason;
        record.status = next;
        record.reason = reason;
        setDirty();
        if (flush(level)) return true;
        record.status = old;
        record.reason = oldReason;
        return false;
    }

    /** Checkpoints permit tests to interrupt real persistence boundaries without production hooks. */
    public void recover(ServerLevel level, UUID id, Consumer<String> checkpoint) {
        Record record = records.get(id);
        if (record == null || record.status == Status.COMPLETED || record.status == Status.FROZEN || record.target == null) return;
        if (!record.dimension.equals(level.dimension().location().toString())) return;
        BlockPos position = BlockPos.of(record.target);
        if (!level.hasChunkAt(position)) return;
        String expected = fingerprint(contentsOnly(record.original));
        CrystalBlockEntity crystal = level.getBlockEntity(position) instanceof CrystalBlockEntity c ? c : null;
        if (record.status == Status.PRESERVED) {
            if (records.values().stream().anyMatch(other -> other != record && other.target != null
                    && other.target.equals(record.target) && other.dimension.equals(record.dimension)
                    && (other.status == Status.APPLYING || other.status == Status.FROZEN))) {
                transition(level, record, Status.FROZEN, "target_already_reserved");
                return;
            }
            if (crystal != null && (crystal.entryCount() != 0 || crystal.hasOwner()
                    && !crystal.ownedBy(record.dimension, BlockPos.of(record.source)))
                    || crystal == null && !level.getBlockState(position).isAir()
                    || !CrystalBlockEntity.canRestoreContents(record.original, level.registryAccess())) {
                transition(level, record, Status.FROZEN, "target_or_capacity_conflict");
                return;
            }
            if (!transition(level, record, Status.APPLYING, "restore_reserved")) return;
            checkpoint.accept("reserved");
            if (crystal == null) {
                level.setBlock(position, com.bitsson.gensokyou.registry.ModBlocks.CRYSTAL.get().defaultBlockState(), 3);
                if (!(level.getBlockEntity(position) instanceof CrystalBlockEntity placed)) {
                    transition(level, record, Status.FROZEN, "placement_failed");
                    return;
                }
                crystal = placed;
            }
            if (!crystal.restoreContentsExact(record.original)) {
                transition(level, record, Status.FROZEN, "restore_preflight_changed");
                return;
            }
            crystal.setRecoveryReceipt(id, expected);
            checkpoint.accept("target_written");
        }
        if (crystal == null || !id.equals(crystal.recoveryReceipt())
                || !expected.equals(crystal.recoveryFingerprint())
                || !expected.equals(fingerprint(crystal.exportContents()))) {
            transition(level, record, Status.FROZEN, "uncertain_restore_result");
            return;
        }
        try {
            level.getChunkSource().save(true);
            level.getChunkSource().chunkMap.flushWorker();
            CompoundTag chunk = level.getChunkSource().chunkMap.read(new ChunkPos(position)).join().orElseThrow();
            boolean confirmed = false;
            for (Tag value : chunk.getList("block_entities", Tag.TAG_COMPOUND)) {
                CompoundTag saved = (CompoundTag) value;
                if (saved.getInt("x") == position.getX() && saved.getInt("y") == position.getY()
                        && saved.getInt("z") == position.getZ() && saved.hasUUID("WujinzangRecoveryId")
                        && id.equals(saved.getUUID("WujinzangRecoveryId"))
                        && expected.equals(saved.getString("WujinzangRecoveryFingerprint"))
                        && expected.equals(fingerprint(contentsOnly(saved)))) confirmed = true;
            }
            if (!confirmed) throw new IOException("Target receipt/content not confirmed on disk");
        } catch (Exception failure) {
            transition(level, record, Status.FROZEN, "target_persistence_unconfirmed");
            Gensokyou.LOGGER.error("Wujinzang recovery {} frozen", id, failure);
            return;
        }
        checkpoint.accept("target_persisted");
        if (transition(level, record, Status.COMPLETED, "restored")) {
            checkpoint.accept("completed");
            level.invalidateCapabilities(position);
        }
    }
}
