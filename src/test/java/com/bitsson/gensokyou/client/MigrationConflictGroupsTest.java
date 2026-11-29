package com.bitsson.gensokyou.client;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MigrationConflictGroupsTest {
    @Test
    void clearingOnePackageKeepsOtherSourcesAndExpiredMarksDisappear() {
        var groups = new MigrationConflictGroups();
        BlockPos firstPackage = new BlockPos(0, 64, 0);
        BlockPos secondPackage = new BlockPos(20, 64, 0);
        BlockPos sharedObstacle = new BlockPos(3, 64, 0);
        BlockPos otherObstacle = new BlockPos(22, 64, 0);

        groups.update(firstPackage, List.of(sharedObstacle), 100, 40);
        groups.update(secondPackage, List.of(sharedObstacle, otherObstacle), 100, 60);
        groups.clear(firstPackage);

        assertEquals(2, groups.active(120).size());
        assertTrue(groups.active(120).containsKey(sharedObstacle));
        assertFalse(groups.active(161).containsKey(sharedObstacle));
        assertTrue(groups.active(161).isEmpty());
    }
}
