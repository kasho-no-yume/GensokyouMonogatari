package com.bitsson.gensokyou.ritual.migration;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MigrationSavedStateTest {
    @Test void readsPaddedFiveBitSectionAtNegativeCoordinates() {
        CompoundTag chunk = new CompoundTag();
        CompoundTag section = new CompoundTag();
        section.putByte("Y", (byte) -2);
        CompoundTag states = new CompoundTag();
        ListTag palette = new ListTag();
        for (int i = 0; i < 17; i++) {
            CompoundTag state = new CompoundTag();
            state.putString("Name", "test:state_" + i);
            palette.add(state);
        }
        states.put("palette", palette);
        long[] packed = new long[(4096 + 11) / 12];
        for (int i = 0; i < 4096; i++) packed[i / 12] |= (long) (i % 17) << (i % 12 * 5);
        states.putLongArray("data", packed);
        section.put("block_states", states);
        ListTag sections = new ListTag();
        sections.add(section);
        chunk.put("sections", sections);
        for (int i : new int[]{0, 11, 12, 13, 255, 256, 4095}) {
            BlockPos position = new BlockPos(-16 + (i & 15), -32 + (i >> 8), -16 + (i >> 4 & 15));
            assertEquals(palette.getCompound(i % 17), RitualMigration.savedState(chunk, position));
        }
    }
}
