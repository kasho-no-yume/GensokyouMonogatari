package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.ritual.RitualMatch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import java.util.Map;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;

class ModelRitualOrientationTest {
    static Stream<ModelRitualLayout> layouts() { return ModelRitualLayout.all().stream(); }

    @ParameterizedTest @MethodSource("layouts")
    void allDirectionsPreserveIdentitySlotOrderAndRotatedPicking(ModelRitualLayout original) {
        for (var facing : Direction.Plane.HORIZONTAL) {
            int turns = ModelRitualOrientation.turns(facing);
            var layout = original.facing(facing);
            assertSame(layout, original.facing(facing), "orientation caches belong to the immutable layout");
            assertSame(original, layout.authored());
            assertEquals(original.fingerprint(), layout.fingerprint());
            assertSame(layout, ModelRitualLayout.fromStructure(layout.structure()));
            var match = new RitualMatch(layout.pattern(), layout.level(), BlockPos.ZERO, Map.of(),
                    layout.level(), "model", layout.version(), facing);
            assertSame(layout, ModelRitualLayout.forMatch(match));
            assertEquals(original.slotOrder(), layout.slotOrder());
            var geometrySamples = original.cells().values().stream()
                    .filter(c -> c.offset().equals(BlockPos.ZERO) || c.slot() >= 0 || !c.offeringHits().isEmpty())
                    .limit(12).toList();
            for (var slot : original.slots()) {
                assertEquals(ModelRitualOrientation.rotate(slot.cell(), turns), layout.slot(slot.id()).cell());
                assertEquals(original.logicalSlot(slot.id()), layout.logicalSlot(slot.id()));
            }
            for (var cell : original.cells().values()) {
                var rotated = layout.cells().get(ModelRitualOrientation.rotate(cell.offset(), turns));
                assertNotNull(rotated);
                assertEquals(cell.slot(), rotated.slot());
                if (geometrySamples.contains(cell)) {
                    assertEquals(volume(cell.shape().toAabbs()), volume(rotated.shape().toAabbs()), 1e-9);
                    assertEquals(volume(cell.collisionShape().toAabbs()), volume(rotated.collisionShape().toAabbs()), 1e-9);
                }
                for (var hit : cell.offeringHits().entrySet()) for (var box : hit.getValue()) {
                    var center = ModelRitualOrientation.vector(box.getCenter().add(-.5, 0, -.5), turns).add(.5, 0, .5);
                    var originalHit = box.getCenter();
                    assertEquals(cell.slotAt(originalHit.x, originalHit.y, originalHit.z), rotated.slotAt(center.x, center.y, center.z),
                            original.id() + " " + cell.offset() + " " + facing);
                }
            }
            assertEquals(ModelRitualOrientation.box(original.bounds(), turns), layout.bounds());
        }
    }

    private static double volume(java.util.List<AABB> boxes) {
        return boxes.stream().mapToDouble(b -> b.getXsize() * b.getYsize() * b.getZsize()).sum();
    }

    @Test void anchorCenterAndQuarterTurnConventionMatchWorldFacing() {
        assertEquals(new BlockPos(0, 0, 2), ModelRitualOrientation.rotate(new BlockPos(2, 0, 0), 1));
        assertEquals(new AABB(.75, 0, 0, 1, .5, .25),
                ModelRitualOrientation.box(new AABB(0, 0, 0, .25, .5, .25), 1));
        assertThrows(IllegalArgumentException.class, () -> ModelRitualOrientation.turns(Direction.UP));
        var invalid = ModelRitualLayout.all().iterator().next().structure(); invalid.putString("Facing", "up");
        assertThrows(IllegalArgumentException.class, () -> ModelRitualLayout.fromStructure(invalid));
    }
}
