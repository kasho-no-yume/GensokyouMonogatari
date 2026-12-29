package com.bitsson.gensokyou.ritual.model;

import net.minecraft.resources.ResourceLocation;
import java.util.*;

/** The sole built-in content list. IDs are lazy registry references, not resolved block/item objects. */
final class BuiltinModelRituals {
    static List<ModelRitualDefinition> definitions() {
        return List.of(definition("chinkon_monument", "chinkon_hanshou_circle", 1, false, 4, 4, 4, 4, 4),
                definition("kagutsuchi_hearth", "kagutsuchi_flame_circle", 0, true, 4, 4, 4, 4),
                definition("oyamatsumi_shrine", "oyamatsumi_circle", 0, true, 4, 8, 12),
                definition("kukunochi_grove", "kukunochi_circle", 0, true, 4, 8, 12),
                definition("kayanohime_arbor", "kaya_no_hime_circle", 0, true, 4, 8, 12),
                definition("watatsumi_sanctuary", "watatsumi_circle", 0, true, 4, 4, 4),
                definition("haniyasu_kiln", "haniyasu_circle", 0, true, 4, 8, 12),
                definition("zaohua_orrery", "zaohua_circle", 0, false, 8, 16, 24, 32, 40, 48),
                resonanceRelay(), bafangGuiyuan(),
                definition("nichirin_circle", "nichirin_circle", 0, true, 0, 4),
                definition("tsukikage_circle", "tsukikage_circle", 0, true, 0, 4),
                definition("yumewatari_circle", "yumewatari_circle", 0, false, 0, 4, 8),
                definition("tsukumogami_mound", "tsukumogami_no_tsuka", 0, true, 4, 8, 12),
                definition("houjouno_teihou", "houjouno_teihou_circle", 0, true, 4, 8, 12),
                definition("shujou_yoroku", "shujou_yoroku_circle", 0, true, 4, 8, 12),
                definition("kanayamahiko_forge", "kanayamahiko_circle", 0, true, 8, 16, 32),
                definition("sunako_apothecary", "sunako_circle", 1, false, 4, 4, 8),
                definition("shiken_circle", "shiken_circle", 1, false, 4, 4, 4),
                definition("bousen_circle", "bousen_circle", 1, true, 16, 32, 64),
                reiyokuCircle(), seiiCircle(), kamiNoMegumi(),
                definition("barrier_break_circle", "barrier_break_circle", 2, false, 8),
                definition("hyakki_yagyo", "hyakki_yagyo_circle", 1, false, 4, 8, 8),
                definition("wujinzang_vault", "wujinzang_circle", 0, true, 4, 8, 16, 32, 64, 128),
                dollOrchestration(),
                definition("sukima_ferry", "sukima_ferry", 3, true, 0, 0),
                definition("sair_energy", "sair_energy_circle", 0, false, 0));
    }

    private static ModelRitualDefinition dollOrchestration() {
        var pattern = id("doll_orchestration_circle");
        var tiers = List.of(3, 4, 5);
        var slotCounts = List.of(16, 32, 64);
        List<ModelRitualDefinition.LayoutRef> layouts = new ArrayList<>();
        for (int i = 0; i < tiers.size(); i++) {
            int tier = tiers.get(i);
            layouts.add(new ModelRitualDefinition.LayoutRef(
                    id("doll_orchestration_t" + tier), id("model_ritual_core"), slotCounts.get(i)));
        }
        return new ModelRitualDefinition(id("doll_orchestration"), pattern,
                new ModelRitualDefinition.Roles(id("doll_orchestration"), id("doll_orchestration_part"),
                        id("doll_orchestration_tray"), id("doll_orchestration_pedestal")),
                layouts, "BuiltinModelRituals/doll_orchestration",
                new com.bitsson.gensokyou.ritual.RitualRules.Settings(pattern, List.of(), false, tiers));
    }

    private static ModelRitualDefinition kamiNoMegumi() {
        var pattern = id("kami_no_megumi_circle");
        var tiers = List.of(1, 2, 3, 4, 5);
        var counts = List.of(4, 8, 12, 16, 20);
        List<ModelRitualDefinition.LayoutRef> layouts = new ArrayList<>();
        for (int i = 0; i < tiers.size(); i++) {
            int tier = tiers.get(i);
            layouts.add(new ModelRitualDefinition.LayoutRef(
                    id(tier == 1 ? "kami_no_megumi" : "kami_no_megumi_t" + tier),
                    id("model_ritual_core"), counts.get(i)));
        }
        return new ModelRitualDefinition(id("kami_no_megumi"), pattern,
                new ModelRitualDefinition.Roles(id("kami_no_megumi"), id("kami_no_megumi_part"),
                        id("kami_no_megumi_tray"), id("kami_no_megumi_pedestal")),
                layouts, "BuiltinModelRituals/kami_no_megumi",
                new com.bitsson.gensokyou.ritual.RitualRules.Settings(pattern, List.of(), false, tiers));
    }

    private static ModelRitualDefinition seiiCircle() {
        var pattern = id("seii_circle");
        var tiers = List.of(1, 3, 5);
        var slots = List.of(4, 12, 20);
        List<ModelRitualDefinition.LayoutRef> layouts = new ArrayList<>();
        for (int i = 0; i < tiers.size(); i++) {
            layouts.add(new ModelRitualDefinition.LayoutRef(
                    id(i == 0 ? "seii_circle" : "seii_circle_t" + tiers.get(i)),
                    id("model_ritual_core"), slots.get(i)));
        }
        return new ModelRitualDefinition(pattern, pattern,
                new ModelRitualDefinition.Roles(pattern, id("seii_circle_part"),
                        id("seii_circle_tray"), id("seii_circle_pedestal")),
                layouts, "BuiltinModelRituals/seii_circle",
                new com.bitsson.gensokyou.ritual.RitualRules.Settings(pattern, List.of(), false, tiers));
    }

    private static ModelRitualDefinition reiyokuCircle() {
        var pattern = id("reiyoku_circle");
        var tiers = List.of(1, 2, 3, 4, 5);
        var layouts = tiers.stream().map(tier -> new ModelRitualDefinition.LayoutRef(
                id(tier == 1 ? "reiyoku_circle" : "reiyoku_circle_t" + tier),
                id("model_ritual_core"), 0)).toList();
        return new ModelRitualDefinition(id("reiyoku_circle"), pattern,
                new ModelRitualDefinition.Roles(id("reiyoku_circle"), id("reiyoku_circle_part"),
                        id("reiyoku_circle_tray"), id("reiyoku_circle_pedestal")),
                layouts, "BuiltinModelRituals/reiyoku_circle",
                new com.bitsson.gensokyou.ritual.RitualRules.Settings(pattern, List.of(), true, tiers));
    }

    private static ModelRitualDefinition resonanceRelay() {
        var pattern = id("resonance_relay");
        var tiers = List.of(2, 3, 4, 5);
        var layouts = tiers.stream().map(tier -> new ModelRitualDefinition.LayoutRef(
                id("resonance_relay_t" + tier), id("model_ritual_core"), 0)).toList();
        return new ModelRitualDefinition(id("resonance_relay"), pattern,
                new ModelRitualDefinition.Roles(id("resonance_relay"), id("resonance_relay_part"),
                        id("resonance_relay_tray"), id("resonance_relay_pedestal")),
                layouts, "BuiltinModelRituals/resonance_relay",
                new com.bitsson.gensokyou.ritual.RitualRules.Settings(pattern, List.of(), true, tiers));
    }

    private static ModelRitualDefinition bafangGuiyuan() {
        var pattern = id("bafang_guiyuan_circle");
        var tiers = List.of(2, 3, 4, 5);
        var slotCounts = List.of(4, 8, 16, 24);
        List<ModelRitualDefinition.LayoutRef> layouts = new ArrayList<>();
        for (int i = 0; i < tiers.size(); i++) {
            layouts.add(new ModelRitualDefinition.LayoutRef(
                    id("bafang_guiyuan_t" + tiers.get(i)), id("model_ritual_core"), slotCounts.get(i)));
        }
        return new ModelRitualDefinition(id("bafang_guiyuan"), pattern,
                new ModelRitualDefinition.Roles(id("bafang_guiyuan"), id("bafang_guiyuan_part"),
                        id("bafang_guiyuan_tray"), id("bafang_guiyuan_pedestal")),
                layouts, "BuiltinModelRituals/bafang_guiyuan",
                new com.bitsson.gensokyou.ritual.RitualRules.Settings(pattern, List.of(), true, tiers));
    }

    private static ModelRitualDefinition definition(String family, String pattern, int first, boolean toggleable, int... slotCounts) {
        List<ModelRitualDefinition.LayoutRef> refs = new ArrayList<>();
        int last = first + slotCounts.length - 1;
        for (int level = first; level <= last; level++) {
            var id = id(family + (level == first ? "" : "_t" + level));
            refs.add(new ModelRitualDefinition.LayoutRef(id, id("model_ritual_core"), slotCounts[level - first]));
        }
        return new ModelRitualDefinition(id(family), id(pattern),
                new ModelRitualDefinition.Roles(id(family), id(family + "_part"), id(family + "_tray"), id(family + "_pedestal")),
                refs, "BuiltinModelRituals/" + family,
                new com.bitsson.gensokyou.ritual.RitualRules.Settings(id(pattern), List.of(), toggleable,
                        java.util.stream.IntStream.rangeClosed(first, last).boxed().toList()));
    }
    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("gensokyou", path); }
    private BuiltinModelRituals() {}
}
