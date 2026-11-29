package com.bitsson.gensokyou.ritual.behavior;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class VaultPositionsTest {
    @Test void reorderingDoesNotChangeIdentity() {
        var result = VaultPositions.difference(new long[]{7, 11, 19, 23}, new long[]{19, 7});
        assertEquals(Set.of(7L, 19L), result.retained());
        assertEquals(Set.of(11L, 23L), result.leaving());
        assertTrue(result.entering().isEmpty());
        assertEquals(Set.of(29L), VaultPositions.difference(new long[]{7, 19}, new long[]{29, 19, 7}).entering());
    }

    @Test void chunkIdentityIncludesNegativeCoordinatesAndCoreAndDeduplicates() {
        long core = BlockPos.asLong(-1, 70, -1);
        var result = VaultPositions.chunks(new long[]{BlockPos.asLong(-16, 64, -16),
                BlockPos.asLong(-17, 200, 31), BlockPos.asLong(16, -30, -17)}, core);
        assertEquals(Set.of(ChunkPos.asLong(-1, -1), ChunkPos.asLong(-2, 1), ChunkPos.asLong(1, -2)), result);
    }
}
