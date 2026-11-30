package com.bitsson.gensokyou.ritual.model;

import net.minecraft.resources.ResourceLocation;
import java.util.*;

/** The sole built-in content list. IDs are lazy registry references, not resolved block/item objects. */
final class BuiltinModelRituals {
    static List<ModelRitualDefinition> definitions() {
        return List.of(definition("chinkon_monument", "chinkon_hanshou_circle", 1, 5),
                definition("kagutsuchi_hearth", "kagutsuchi_flame_circle", 0, 3));
    }
    private static ModelRitualDefinition definition(String family, String pattern, int first, int last) {
        List<ModelRitualDefinition.LayoutRef> refs = new ArrayList<>();
        for (int level = first; level <= last; level++) {
            var id = id(family + (level == first ? "" : "_t" + level));
            refs.add(new ModelRitualDefinition.LayoutRef(id, id("model_ritual_core"), 4));
        }
        return new ModelRitualDefinition(id(family), id(pattern),
                new ModelRitualDefinition.Roles(id(family), id(family + "_part"), id(family + "_tray"), id(family + "_pedestal")),
                refs, "BuiltinModelRituals/" + family,
                new com.bitsson.gensokyou.ritual.RitualRules.Settings(id(pattern), List.of(), family.equals("kagutsuchi_hearth"),
                        java.util.stream.IntStream.rangeClosed(first, last).boxed().toList()));
    }
    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("gensokyou", path); }
    private BuiltinModelRituals() {}
}
