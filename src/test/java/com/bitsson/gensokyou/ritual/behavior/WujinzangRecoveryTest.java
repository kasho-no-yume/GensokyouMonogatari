package com.bitsson.gensokyou.ritual.behavior;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class WujinzangRecoveryTest {
    @Test
    void fingerprintIgnoresCompoundOrderButRetainsTypesAndLongCounts() {
        CompoundTag first = new CompoundTag();
        first.putLong("Count", 4_000_000_000L);
        first.putString("Mode", "TYPED");
        CompoundTag reordered = new CompoundTag();
        reordered.putString("Mode", "TYPED");
        reordered.putLong("Count", 4_000_000_000L);
        assertEquals(WujinzangRecovery.fingerprint(first), WujinzangRecovery.fingerprint(reordered));
        reordered.putLong("Count", 4_000_000_001L);
        assertNotEquals(WujinzangRecovery.fingerprint(first), WujinzangRecovery.fingerprint(reordered));
        reordered.putDouble("Count", 4_000_000_000D);
        assertNotEquals(WujinzangRecovery.fingerprint(first), WujinzangRecovery.fingerprint(reordered));
    }

    @Test
    void ledgerRoundTripRetainsTombstonesEvidenceAndDefensiveOriginal() {
        UUID id = UUID.randomUUID();
        CompoundTag original = new CompoundTag();
        original.putString("Mode", "TYPED");
        original.putString("SourceDim", "minecraft:the_nether");
        original.putLong("SourcePos", -83L);
        CompoundTag entry = new CompoundTag();
        entry.putLong("Count", Long.MAX_VALUE - 1);
        CompoundTag item = new CompoundTag();
        item.putString("id", "minecraft:diamond");
        CompoundTag components = new CompoundTag();
        components.putString("minecraft:custom_name", "legacy component evidence");
        item.put("components", components);
        entry.put("Item", item);
        ListTag entries = new ListTag();
        entries.add(entry);
        original.put("Entries", entries);
        CompoundTag record = new CompoundTag();
        record.putUUID("Id", id);
        record.putString("Dimension", "minecraft:the_nether");
        record.putLong("Source", 9L);
        record.putString("SourceKey", "127");
        record.put("Original", original.copy());
        record.putLong("Target", -83L);
        record.putString("Status", "COMPLETED");
        record.putString("Reason", "restored");
        ListTag records = new ListTag();
        records.add(record);
        CompoundTag saved = new CompoundTag();
        saved.put("Records", records);

        var ledger = WujinzangRecovery.load(saved, null);
        assertEquals(original, ledger.record(id).original());
        ledger.record(id).original().getList("Entries", Tag.TAG_COMPOUND).getCompound(0).putLong("Count", 1L);
        assertEquals(original, ledger.record(id).original());
        var reloaded = WujinzangRecovery.load(ledger.save(new CompoundTag(), null), null);
        assertEquals(WujinzangRecovery.Status.COMPLETED, reloaded.record(id).status);
        assertEquals("127", reloaded.record(id).sourceKey);
        assertEquals(-83L, reloaded.record(id).target);
        assertEquals(original, reloaded.record(id).original());
        records.add(record.copy());
        assertThrows(IllegalArgumentException.class, () -> WujinzangRecovery.load(saved, null));
    }
}
