package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.ritual.RitualMatch;
import com.bitsson.gensokyou.ritual.behavior.WujinzangRecovery;
import com.bitsson.gensokyou.testkit.ModelRitualBaselineSnapshot;
import com.google.gson.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.*;

import static org.junit.jupiter.api.Assertions.*;

/** These expectations were captured from a269b806 before any production refactor. */
class ModelRitualCompatibilityTest {
    static Stream<ModelRitualLayout> layouts() { return ModelRitualLayout.all().stream(); }

    static Stream<ModelRitualLayout> frozenLayouts() {
        return layouts().filter(l -> ModelRitualBaselineSnapshot.expected().has(l.id().toString()));
    }

    @Test void registeredSetMatchesFrozenBaselinePlusReviewedNewContent() {
        var ids = layouts().map(l -> l.id().toString()).collect(Collectors.toCollection(LinkedHashSet::new));
        assertEquals(ModelRitualLayout.all().size(), ids.size(), "duplicate layout id");
        var expected = new LinkedHashSet<>(ModelRitualBaselineSnapshot.expected().keySet());
        expected.addAll(List.of("gensokyou:oyamatsumi_shrine", "gensokyou:oyamatsumi_shrine_t1", "gensokyou:oyamatsumi_shrine_t2"));
        for (String family : List.of("kukunochi_grove", "kayanohime_arbor", "watatsumi_sanctuary", "haniyasu_kiln"))
            for (int tier = 0; tier <= 2; tier++) expected.add("gensokyou:" + family + (tier == 0 ? "" : "_t" + tier));
        for (int tier = 0; tier <= 5; tier++) expected.add("gensokyou:zaohua_orrery" + (tier == 0 ? "" : "_t" + tier));
        for (String family : List.of("resonance_relay", "bafang_guiyuan"))
            for (int tier = 2; tier <= 5; tier++) expected.add("gensokyou:" + family + "_t" + tier);
        for (String family : List.of("nichirin_circle", "tsukikage_circle"))
            for (int tier = 0; tier <= 1; tier++) expected.add("gensokyou:" + family + (tier == 0 ? "" : "_t1"));
        for (String family : List.of("yumewatari_circle", "tsukumogami_mound", "houjouno_teihou", "shujou_yoroku", "kanayamahiko_forge"))
            for (int tier = 0; tier <= 2; tier++) expected.add("gensokyou:" + family + (tier == 0 ? "" : "_t" + tier));
        for (int tier = 1; tier <= 3; tier++) expected.add("gensokyou:bousen_circle" + (tier == 1 ? "" : "_t" + tier));
        for (int tier = 1; tier <= 3; tier++) expected.add("gensokyou:sunako_apothecary" + (tier == 1 ? "" : "_t" + tier));
        for (int tier = 1; tier <= 3; tier++) expected.add("gensokyou:shiken_circle" + (tier == 1 ? "" : "_t" + tier));
        for (int tier = 1; tier <= 5; tier++) expected.add("gensokyou:reiyoku_circle" + (tier == 1 ? "" : "_t" + tier));
        for (int tier : List.of(1, 3, 5)) expected.add("gensokyou:seii_circle" + (tier == 1 ? "" : "_t" + tier));
        for (int tier = 1; tier <= 5; tier++) expected.add("gensokyou:kami_no_megumi" + (tier == 1 ? "" : "_t" + tier));
        expected.add("gensokyou:barrier_break_circle");
        for (int tier = 1; tier <= 3; tier++) expected.add("gensokyou:hyakki_yagyo" + (tier == 1 ? "" : "_t" + tier));
        for (int tier = 0; tier <= 5; tier++) expected.add("gensokyou:wujinzang_vault" + (tier == 0 ? "" : "_t" + tier));
        for (int tier = 3; tier <= 5; tier++) expected.add("gensokyou:doll_orchestration_t" + tier);
        expected.add("gensokyou:sair_energy");
        expected.addAll(List.of("gensokyou:sukima_ferry", "gensokyou:sukima_ferry_t4"));
        assertEquals(expected, ids, "published fixtures stay frozen; reviewed additions have separate content contract tests");
    }

    @ParameterizedTest(name = "{index}: frozen layout {0}") @MethodSource("frozenLayouts")
    void identityGeometryShapesSlotsAndAnimationStayByteEquivalent(ModelRitualLayout layout) {
        assertEquals(ModelRitualBaselineSnapshot.expected().getAsJsonObject(layout.id().toString()),
                ModelRitualBaselineSnapshot.layout(layout), layout.id().toString());
    }

    @ParameterizedTest @MethodSource("layouts")
    void originalMatchAndPersistedIdentityResolveExactly(ModelRitualLayout layout) {
        var model = new RitualMatch(layout.pattern(), layout.level(), BlockPos.ZERO, Map.of(), layout.level(), "model", layout.version());
        assertSame(layout, ModelRitualLayout.forMatch(model));
        assertSame(layout, ModelRitualLayout.byId(layout.id().toString()));
        assertSame(layout, ModelRitualLayout.persisted(layout.id().toString(), layout.level(), layout.version()));
        assertSame(layout, ModelRitualLayout.fromStructure(layout.structure()));
        assertNull(ModelRitualLayout.persisted(layout.id().toString(), layout.level(), layout.version() + 1));
        assertNull(ModelRitualLayout.persisted(layout.id().toString(), layout.level() + 1, layout.version()));
        assertNull(ModelRitualLayout.persisted("missing:layout", layout.level(), layout.version()));
        for (String field : List.of("Layout", "Fingerprint", "Representation", "Pattern")) {
            var tag = layout.structure(); tag.putString(field, "missing:changed");
            assertThrows(IllegalArgumentException.class, () -> ModelRitualLayout.fromStructure(tag), field);
        }
        var unknownVersion = layout.structure(); unknownVersion.putInt("LayoutVersion", layout.version() + 1);
        assertThrows(IllegalArgumentException.class, () -> ModelRitualLayout.fromStructure(unknownVersion));
        assertThrows(IllegalArgumentException.class, () -> new RitualMatch(layout.pattern(), layout.level(),
                BlockPos.ZERO, Map.of(), layout.level(), "legacy", 0));
        var missingRepresentation = layout.structure(); missingRepresentation.remove("Representation");
        assertThrows(IllegalArgumentException.class, () -> ModelRitualLayout.fromStructure(missingRepresentation));
    }

    @ParameterizedTest @MethodSource("layouts")
    void fingerprintStillConsumesOriginalJsonNotDecodedDefaults(ModelRitualLayout layout) throws Exception {
        String resource = "/data/" + layout.id().getNamespace() + "/model_rituals/" + layout.id().getPath() + ".json";
        try (var reader = new InputStreamReader(Objects.requireNonNull(getClass().getResourceAsStream(resource)), StandardCharsets.UTF_8)) {
            JsonObject original = JsonParser.parseReader(reader).getAsJsonObject();
            CompoundTag canonical = new CompoundTag(); canonical.putString("Layout", original.toString());
            assertEquals(layout.fingerprint(), WujinzangRecovery.fingerprint(canonical));
            if (layout.pattern().getPath().equals("chinkon_hanshou_circle")) {
                assertFalse(original.has("atlas")); assertFalse(original.has("blockFamily")); assertFalse(original.has("bounds"));
                assertEquals("gensokyou:block/chinkon_hanshou_atlas", layout.atlas().toString());
                assertSame(layout, ModelRitualLayout.persisted("", layout.level(), layout.version()));
                assertEquals(List.of(3, 2, 0, 1), layout.slotOrder());
                assertEquals(layout.bones(false), layout.bones(true), "missing burning retains idle fallback");
            } else if (layout.pattern().getPath().equals("kagutsuchi_flame_circle")) {
                assertEquals(List.of(0, 1, 2, 3), layout.slotOrder());
            }
        }
    }

    @Test void missingOwnershipIdNeverClaimsFlameTierZero() {
        assertNull(ModelRitualLayout.persisted("", 0, 1));
        assertSame(ModelRitualLayout.chinkon(1), ModelRitualLayout.persisted("", 1, 1));
        assertNotSame(ModelRitualLayout.kagutsuchi(1), ModelRitualLayout.persisted("", 1, 1));
        assertNull(ModelRitualLayout.persisted("", 1, 0));
    }
}
