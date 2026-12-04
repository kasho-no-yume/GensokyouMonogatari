package com.bitsson.gensokyou.ritual.migration;

import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class MigrationLedgerTest {
    @Test void voucherCodecContainsOnlyIdentityAndSummary() {
        var token = new MigrationToken(UUID.randomUUID(), ResourceLocation.parse("gensokyou:wujinzang_circle"), 5);
        CompoundTag encoded = (CompoundTag) MigrationToken.CODEC.encodeStart(NbtOps.INSTANCE, token).getOrThrow();
        assertEquals(Set.of("id", "pattern", "level"), encoded.getAllKeys());
        assertEquals(token, MigrationToken.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow());
    }

    @Test void restartFreezesEveryUncertainBoundaryAndRetainsAllOriginalData() {
        for (var stage : MigrationLedger.Stage.values()) {
            UUID id = UUID.randomUUID();
            CompoundTag record = record(id, stage);
            CompoundTag evidence = new CompoundTag();
            evidence.putLong("Count", Long.MAX_VALUE);
            evidence.putString("Component", "unique named sword");
            record.put("OriginalEvidence", evidence);
            var loaded = MigrationLedger.load(envelope(record), null);
            boolean stable = Set.of(MigrationLedger.Stage.SEALED, MigrationLedger.Stage.COMPLETED,
                    MigrationLedger.Stage.CANCELLED, MigrationLedger.Stage.FROZEN).contains(stage);
            assertEquals(stable ? stage : MigrationLedger.Stage.FROZEN, loaded.record(id).stage());
            if (stage == MigrationLedger.Stage.COMPLETED || stage == MigrationLedger.Stage.CANCELLED)
                assertFalse(loaded.record(id).data().contains("OriginalEvidence"));
            else assertEquals(evidence, loaded.record(id).data().getCompound("OriginalEvidence"));
            var twice = MigrationLedger.load(loaded.save(new CompoundTag(), null), null);
            assertEquals(loaded.record(id).stage(), twice.record(id).stage());
            if (stage == MigrationLedger.Stage.COMPLETED || stage == MigrationLedger.Stage.CANCELLED)
                assertFalse(twice.record(id).data().contains("OriginalEvidence"));
            else assertEquals(evidence, twice.record(id).data().getCompound("OriginalEvidence"));
        }
    }

    @Test void duplicateIdentityAndFutureFormatAreRejected() {
        CompoundTag raw = record(UUID.randomUUID(), MigrationLedger.Stage.COMPLETED);
        CompoundTag saved = envelope(raw);
        saved.getList("Records", Tag.TAG_COMPOUND).add(raw.copy());
        assertThrows(IllegalArgumentException.class, () -> MigrationLedger.load(saved, null));
        saved.putInt("Version", 2);
        assertThrows(IllegalArgumentException.class, () -> MigrationLedger.load(saved, null));
    }

    @Test void completedLegacyRecordsLoseInventoryEvidenceButKeepReceiptAndFlightIdentity() {
        UUID id = UUID.randomUUID(), flightId = UUID.randomUUID();
        CompoundTag raw = record(id, MigrationLedger.Stage.COMPLETED);
        CompoundTag structure = new CompoundTag();
        structure.putString("Pattern", "gensokyou:wujinzang_circle"); structure.putInt("Level", 5);
        structure.putString("Geometry", "large old template"); raw.put("Structure", structure);
        CompoundTag inventory = new CompoundTag(); inventory.putLong("Diamonds", Long.MAX_VALUE);
        for (String name : List.of("Cells", "SourceBefore", "SourceAfter", "TargetBefore", "PackDrops", "UnpackDrops")) raw.put(name, inventory.copy());
        CompoundTag after = new CompoundTag(); after.put("123", inventory.copy()); after.put("456", inventory.copy()); raw.put("TargetAfter", after);
        CompoundTag flight = new CompoundTag(); flight.putUUID("Id", flightId); flight.put("Entity", inventory.copy());
        ListTag flights = new ListTag(); flights.add(flight); raw.put("SourceFlights", flights); raw.putBoolean("SourceCommitted", true);
        var ledger = MigrationLedger.load(envelope(raw), null);
        var compact = ledger.record(id);
        assertEquals(new MigrationToken(id, ResourceLocation.parse("gensokyou:wujinzang_circle"), 5), compact.token());
        assertTrue(compact.data().getBoolean("Compact"));
        for (String name : List.of("Cells", "SourceBefore", "SourceAfter", "TargetBefore", "PackDrops", "UnpackDrops")) assertFalse(compact.data().contains(name));
        assertEquals(Set.of("123", "456"), compact.data().getCompound("TargetAfter").getAllKeys());
        assertTrue(compact.data().getCompound("TargetAfter").getCompound("123").isEmpty());
        assertEquals(2, ledger.flightDisposition(flightId));
        assertFalse(compact.data().getList("SourceFlights", Tag.TAG_COMPOUND).getCompound(0).contains("Entity"));
        assertEquals(compact.data(), MigrationLedger.load(ledger.save(new CompoundTag(), null), null).record(id).data());
        // Loading/compacting never mutates the caller's original evidence.
        assertTrue(raw.contains("SourceBefore"));
    }

    @Test void unfinishedVaultEvidenceSurvivesCompactionOfOtherRecords() {
        UUID id = UUID.randomUUID();
        CompoundTag raw = record(id, MigrationLedger.Stage.SEALED);
        CompoundTag inventory = new CompoundTag(); inventory.putLong("Count", Long.MAX_VALUE); raw.put("Cells", inventory.copy());
        assertEquals(inventory, MigrationLedger.load(envelope(raw), null).record(id).data().getCompound("Cells"));
        raw.putString("Stage", MigrationLedger.Stage.APPLYING.name());
        var frozen = MigrationLedger.load(envelope(raw), null).record(id);
        assertEquals(MigrationLedger.Stage.FROZEN, frozen.stage());
        assertEquals(inventory, frozen.data().getCompound("Cells"));
        assertFalse(frozen.data().getBoolean("Compact"));
    }

    private static CompoundTag record(UUID id, MigrationLedger.Stage stage) {
        CompoundTag record = new CompoundTag();
        record.putUUID("Id", id);
        record.putString("Stage", stage.name());
        record.putString("SourceDim", "minecraft:overworld");
        return record;
    }

    private static CompoundTag envelope(CompoundTag record) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Version", 1);
        ListTag records = new ListTag();
        records.add(record);
        tag.put("Records", records);
        return tag;
    }
}
