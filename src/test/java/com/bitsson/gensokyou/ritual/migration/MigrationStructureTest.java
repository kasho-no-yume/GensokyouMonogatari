package com.bitsson.gensokyou.ritual.migration;

import com.bitsson.gensokyou.ritual.RitualMatch;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class MigrationStructureTest {
    @BeforeAll static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test void everyRegisteredLayoutKeepsItsExactVersionedIdentity() {
        for (var layout : ModelRitualLayout.all()) {
            assertSame(layout, ModelRitualLayout.fromStructure(layout.structure()));
            for (String field : new String[]{"Representation", "Layout", "LayoutVersion", "Fingerprint"}) {
                var missing = layout.structure(); missing.remove(field);
                assertThrows(IllegalArgumentException.class, () -> ModelRitualLayout.fromStructure(missing), field);
            }
            var legacy = layout.structure(); legacy.putString("Representation", "legacy");
            assertThrows(IllegalArgumentException.class, () -> ModelRitualLayout.fromStructure(legacy));
            assertThrows(IllegalArgumentException.class, () -> new RitualMatch(layout.pattern(), layout.level(),
                    BlockPos.ZERO, Map.of(), layout.level(), "legacy", 0));
        }
    }

    @Test void unknownBlockAndPropertyFailInsteadOfFallingBackToAirOrDefault() {
        CompoundTag unknown = new CompoundTag(); unknown.putString("Name", "missing:block");
        assertThrows(IllegalArgumentException.class, () -> MigrationStructure.readState(unknown));
        var state = NbtUtils.writeBlockState(Blocks.STONE.defaultBlockState());
        CompoundTag properties = new CompoundTag(); properties.putString("invented", "true");
        state.put("Properties", properties);
        assertThrows(IllegalArgumentException.class, () -> MigrationStructure.readState(state));
    }
}
