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
                definition("zaohua_orrery", "zaohua_circle", 0, false, 8, 16, 24, 32, 40, 48));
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
