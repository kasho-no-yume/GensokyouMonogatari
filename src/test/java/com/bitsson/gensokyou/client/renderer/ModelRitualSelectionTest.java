package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.google.gson.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class ModelRitualSelectionTest {
    private static JsonObject resource(ModelRitualLayout layout) {
        String path = "/assets/" + layout.id().getNamespace() + "/model_ritual_selection/" + layout.id().getPath() + ".json";
        try (var reader = new InputStreamReader(Objects.requireNonNull(
                ModelRitualSelectionTest.class.getResourceAsStream(path), path), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (java.io.IOException error) { throw new AssertionError(path, error); }
    }

    @Test void everyRegisteredPedestalHasOneCompleteBoxAndEveryProxyUsesItUncut() {
        int pedestals = 0, crossingBoxes = 0, proxies = 0;
        for (var layout : ModelRitualLayout.all()) {
            if (layout.slots().isEmpty()) continue;
            var data = resource(layout);
            assertEquals(layout.slots().size(), data.getAsJsonArray("pedestals").size(), layout.id().toString());
            var selection = ModelRitualSelection.parse(layout, data);
            for (var slot : layout.slots()) {
                var bounds = selection.bounds(slot.id());
                assertNotNull(bounds);
                if (Math.floor(bounds.minX) != Math.ceil(bounds.maxX) - 1
                        || Math.floor(bounds.minY) != Math.ceil(bounds.maxY) - 1
                        || Math.floor(bounds.minZ) != Math.ceil(bounds.maxZ) - 1) crossingBoxes++;
                pedestals++;
            }
            for (var cell : layout.cells().values()) {
                if (cell.slot() < 0 || !cell.offeringHits().isEmpty()) continue;
                assertSame(selection.bounds(cell.slot()), selection.outline(layout, cell.offset(), new Vec3(.5, .5, .5)),
                        layout.id() + " proxy " + cell.offset() + " must not clip its pedestal box to the block grid");
                proxies++;
            }
        }
        assertTrue(pedestals > 0 && crossingBoxes > 0 && proxies > pedestals);
    }

    @Test void mixedCellsKeepEachDistinctOfferingAndBlankSpaceHasNoArbitraryFrame() {
        int checked = 0;
        for (var layout : ModelRitualLayout.all()) {
            if (layout.slots().isEmpty()) continue;
            var selection = ModelRitualSelection.parse(layout, resource(layout));
            for (var cell : layout.cells().values()) {
                if (cell.offeringHits().isEmpty()) continue;
                for (var region : cell.offeringHits().entrySet()) {
                    var point = region.getValue().getFirst().getCenter();
                    assertEquals(region.getKey().intValue(), cell.slotAt(point.x, point.y, point.z));
                    assertSame(selection.bounds(region.getKey()), selection.outline(layout, cell.offset(), point));
                    checked++;
                }
                assertNull(selection.outline(layout, cell.offset(), new Vec3(-1, -1, -1)));
            }
        }
        assertTrue(checked > 0);
    }

    @Test void lowerBodyOfCandlePedestalUsesItsWholeFrameEvenOutsideTheInventoryCell() {
        var layout = ModelRitualLayout.byId("gensokyou:bousen_circle");
        var selection = ModelRitualSelection.parse(layout, resource(layout));
        var bounds = selection.bounds(8);
        var point = new Vec3((bounds.minX + bounds.maxX) / 2, bounds.minY + .02, (bounds.minZ + bounds.maxZ) / 2);
        var cell = BlockPos.containing(point);
        assertNotEquals(layout.slot(8).cell(), cell);
        assertEquals(-1, layout.cells().get(cell).slot());
        assertSame(bounds, selection.outline(layout, cell, point.subtract(cell.getX(), cell.getY(), cell.getZ())));
    }

    @Test void monumentPedestalBoxStopsAtTheClawsRatherThanTheEmptyOfferingSpace() {
        var layout = ModelRitualLayout.chinkon(3);
        var selection = ModelRitualSelection.parse(layout, resource(layout));
        var bounds = selection.bounds(0);
        assertEquals(.275, bounds.minY, 1e-6);
        assertEquals(1.318622, bounds.maxY, 1e-6);
        assertTrue(bounds.maxY < layout.slot(0).y() / 16, "empty floating-item region is not the pedestal body");
        assertTrue(bounds.minX < -2 && bounds.maxX > -2, "the original block boundary cannot cut the frame");
    }

    @Test void missingDuplicateWrongIdentityAndInvalidBoxesAreRejected() {
        var layout = ModelRitualLayout.chinkon(3);
        var original = resource(layout);
        var missing = original.deepCopy();
        missing.getAsJsonArray("pedestals").remove(0);
        assertThrows(IllegalArgumentException.class, () -> ModelRitualSelection.parse(layout, missing));
        var duplicate = original.deepCopy();
        duplicate.getAsJsonArray("pedestals").add(duplicate.getAsJsonArray("pedestals").get(0).deepCopy());
        assertThrows(IllegalArgumentException.class, () -> ModelRitualSelection.parse(layout, duplicate));
        var identity = original.deepCopy(); identity.addProperty("layout", "gensokyou:wrong_layout");
        assertThrows(IllegalArgumentException.class, () -> ModelRitualSelection.parse(layout, identity));
        for (double value : new double[]{Double.NaN, Double.POSITIVE_INFINITY, 100}) {
            var invalid = original.deepCopy();
            invalid.getAsJsonArray("pedestals").get(0).getAsJsonObject().getAsJsonArray("bounds").set(0, new JsonPrimitive(value));
            assertThrows(IllegalArgumentException.class, () -> ModelRitualSelection.parse(layout, invalid));
        }
    }
}
