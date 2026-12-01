package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.ritual.RitualMatch;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.*;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/** Explicit new-content contract, independent of the frozen published model fixtures. */
class OyamatsumiModelTest {
    private static final int[][][] CELLS = {
            {{0,1,-2},{-2,1,0},{2,1,0},{0,1,2}},
            {{0,1,-3},{-2,1,-2},{2,1,-2},{-3,1,0},{3,1,0},{-2,1,2},{2,1,2},{0,1,3}},
            {{0,1,-5},{0,1,-3},{-2,1,-2},{2,1,-2},{-5,1,0},{-3,1,0},{3,1,0},{5,1,0},{-2,1,2},{2,1,2},{0,1,3},{0,1,5}}
    };

    @ParameterizedTest @ValueSource(ints = {0, 1, 2})
    void authoredSlotsIdentityRulesAndIdleAreExplicitForEveryTier(int tier) throws Exception {
        var layout = ModelRituals.current("gensokyou:oyamatsumi_shrine", tier);
        assertEquals("gensokyou:oyamatsumi_circle", layout.pattern().toString());
        assertEquals("gensokyou:oyamatsumi_shrine" + (tier == 0 ? "" : "_t" + tier), layout.id().toString());
        assertEquals(1, layout.version());
        assertEquals(4 * (tier + 1), layout.slots().size());
        assertEquals(IntStream.range(0, CELLS[tier].length).boxed().toList(), layout.slotOrder());
        assertEquals("gensokyou:model_ritual_core", ModelRituals.registry().item(layout.id()).toString());
        var match = new RitualMatch(layout.pattern(), tier, BlockPos.ZERO, Map.of(), tier, "model", 1);
        assertSame(layout, ModelRitualLayout.forMatch(match));
        var rules = ModelRituals.registry().rules(match);
        assertTrue(rules.toggleable()); assertEquals(List.of(0,1,2), rules.tiers()); assertTrue(rules.requirements().isEmpty());
        assertEquals(Set.of("idle"), layout.clipNames());
        assertEquals(new double[]{6,8,12}[tier], layout.period());
        for (int i = 0; i < CELLS[tier].length; i++) {
            var expected = new BlockPos(CELLS[tier][i][0], CELLS[tier][i][1], CELLS[tier][i][2]);
            var slot = layout.logicalSlotAt(i);
            assertEquals(i, slot.id()); assertEquals(expected, slot.cell());
            assertEquals(i, layout.cells().get(expected).slot());
            var locator = layout.bones().stream().filter(b -> b.name().equals("slot_" + slot.id())).findFirst().orElseThrow();
            assertFalse(locator.mesh(), "preview pickaxes/tokens are not baked into the runtime model");
            assertTrue(locator.tracks().containsKey("position") && locator.tracks().containsKey("rotation"));
            assertArrayEquals(locator.sample("position", 0), locator.sample("position", layout.period()), 1e-6);
            double yaw = locator.sample("rotation", layout.period())[1] - locator.sample("rotation", 0)[1];
            assertEquals(0, yaw % 360, 1e-6);
        }
        assertEquals(-1, layout.cells().get(BlockPos.ZERO).slot());
        assertTrue(layout.cells().values().stream().anyMatch(c -> !c.shape().toAabbs().equals(c.collisionShape().toAabbs())), "display volumes are not solid obstacles");
        assertTrue(layout.cells().keySet().stream().allMatch(p -> p.getY() < 3), "high ornaments do not allocate proxies");
        try (var reader = new java.io.InputStreamReader(Objects.requireNonNull(getClass().getResourceAsStream(
                "/data/gensokyou/model_rituals/" + layout.id().getPath() + ".json")), java.nio.charset.StandardCharsets.UTF_8)) {
            var raw = com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
            assertTrue(raw.getAsJsonArray("clearance").size() + layout.cells().size() >= new int[]{100,448,1440}[tier], "minimum circulation/animation clearance reserved");
        }
        for (var bone : layout.bones()) assertFalse(bone.name().startsWith("preview_item_"));
    }
}
