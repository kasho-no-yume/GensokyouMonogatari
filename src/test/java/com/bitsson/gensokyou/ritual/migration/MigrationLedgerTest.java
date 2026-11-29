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
            assertEquals(evidence, loaded.record(id).data().getCompound("OriginalEvidence"));
            var twice = MigrationLedger.load(loaded.save(new CompoundTag(), null), null);
            assertEquals(loaded.record(id).stage(), twice.record(id).stage());
            assertEquals(evidence, twice.record(id).data().getCompound("OriginalEvidence"));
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
