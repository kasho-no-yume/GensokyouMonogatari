package com.bitsson.gensokyou.ritual.migration;

import com.bitsson.gensokyou.ritual.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class MigrationStructureTest {
    private static final ResourceLocation ID = ResourceLocation.parse("test:migration");

    @Test void capturesRotationAndNonDefaultMaterialWithoutSerializingEveryFixedBlock() {
        var pattern = pattern(Blocks.CAULDRON);
        BlockPos anchor = new BlockPos(10, 70, -4);
        Map<BlockPos, BlockState> world = new HashMap<>();
        world.put(anchor, Blocks.STONE.defaultBlockState());
        world.put(anchor.south(), Orientation.apply(Blocks.OAK_STAIRS.defaultBlockState(), Orientation.SOUTH));
        world.put(anchor.west(), Blocks.WATER_CAULDRON.defaultBlockState());
        var match = new RitualMatch(ID, 0, anchor, Map.of(), 0);
        var data = MigrationStructure.capture(pos -> world.getOrDefault(pos, Blocks.AIR.defaultBlockState()), pattern, match);
        assertEquals(1, data.getInt("Rotation"));
        assertEquals(1, data.getList("Differences", Tag.TAG_COMPOUND).size());
        BlockPos target = new BlockPos(-20, 80, 30);
        var resolved = MigrationStructure.resolve(pattern, data, target);
        assertEquals(Blocks.STONE.defaultBlockState(), resolved.get(target));
        assertEquals(world.get(anchor.south()), resolved.get(target.south()));
        assertEquals(world.get(anchor.west()), resolved.get(target.west()));
        assertTrue(resolved.get(target.above()).isAir());
        assertFalse(resolved.containsKey(target.below()), "IGNORE positions must never become writes");
        assertThrows(IllegalArgumentException.class, () -> MigrationStructure.resolve(pattern(Blocks.LAVA_CAULDRON), data, target));
    }

    @Test void fourTurnsPreserveCoordinateAndVerticalOffset() {
        BlockPos offset = new BlockPos(-7, -3, 11);
        BlockPos rotated = offset;
        for (int i = 0; i < 4; i++) rotated = MigrationStructure.orient(rotated, 1);
        assertEquals(offset, rotated);
        assertEquals(offset, MigrationStructure.orient(offset, 4));
        assertEquals(MigrationStructure.orient(offset, 3), MigrationStructure.orient(offset, -1));
    }

    @Test void unknownBlockAndPropertyFailInsteadOfFallingBackToAirOrDefault() {
        CompoundTag unknown = new CompoundTag();
        unknown.putString("Name", "missing:block");
        assertThrows(IllegalArgumentException.class, () -> MigrationStructure.readState(unknown));
        var state = NbtUtils.writeBlockState(Blocks.STONE.defaultBlockState());
        CompoundTag properties = new CompoundTag();
        properties.putString("invented", "true");
        state.put("Properties", properties);
        assertThrows(IllegalArgumentException.class, () -> MigrationStructure.readState(state));
    }

    private static RitualPattern pattern(net.minecraft.world.level.block.Block cauldron) {
        return new RitualPattern(ID, 'C', Map.of(
                'C', new RitualPattern.Predicate(RitualPattern.Kind.EXACT, Blocks.STONE, null),
                'S', new RitualPattern.Predicate(RitualPattern.Kind.EXACT, Blocks.OAK_STAIRS, null),
                'V', new RitualPattern.Predicate(RitualPattern.Kind.EXACT, cauldron, null),
                'A', RitualPattern.Predicate.AIR, 'I', RitualPattern.Predicate.IGNORE),
                List.of(new RitualPattern.LevelSlice(0, List.of(
                        new RitualPattern.BlockEntry('C', 0, 0, 0, null),
                        new RitualPattern.BlockEntry('S', 1, 0, 0, Orientation.EAST),
                        new RitualPattern.BlockEntry('V', 0, 0, 1, null),
                        new RitualPattern.BlockEntry('A', 0, 1, 0, null),
                        new RitualPattern.BlockEntry('I', 0, -1, 0, null)))), List.of(), false, List.of(0));
    }
}
