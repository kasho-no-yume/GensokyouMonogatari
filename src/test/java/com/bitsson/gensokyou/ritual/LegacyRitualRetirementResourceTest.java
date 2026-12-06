package com.bitsson.gensokyou.ritual;

import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class LegacyRitualRetirementResourceTest {
    private static final Path RES = Path.of("src/main/resources");
    private static final Path JAVA = Path.of("src/main/java/com/bitsson/gensokyou");
    @Test void retiredPatternsAndCraftingEntryAreAbsent() throws Exception {
        var patterns = RES.resolve("data/gensokyou/rituals");
        if (Files.isDirectory(patterns)) try (var files = Files.list(patterns)) { assertEquals(0, files.count()); }
        assertFalse(Files.exists(RES.resolve("data/gensokyou/recipe/ritual_builder.json")));
        for (String name : List.of("RitualMatcher", "RitualPattern", "RitualPatternLoader", "RitualBuilderPlacement"))
            assertFalse(Files.exists(JAVA.resolve("ritual/" + name + ".java")));
    }
    @Test void allMaterialIdentitiesAndRetiredToolArtRemain() throws Exception {
        for (String item : List.of("ritual_core", "ritual_pedestal", "ritual_builder", "ritual_wand"))
            assertTrue(Files.isRegularFile(RES.resolve("assets/gensokyou/models/item/" + item + ".json")), item);
        for (String wand : List.of("ritual_builder", "ritual_wand")) {
            assertTrue(Files.isRegularFile(RES.resolve("assets/gensokyou/textures/item/" + wand + ".png")));
            assertFalse(Files.readString(JAVA.resolve("registry/ModCreativeTabs.java")).contains("ModItems." + wand.toUpperCase(Locale.ROOT)));
            for (String language : List.of("en_us", "zh_cn")) {
                var lang = JsonParser.parseString(Files.readString(RES.resolve("assets/gensokyou/lang/" + language + ".json"))).getAsJsonObject();
                assertTrue(lang.has("item.gensokyou." + wand));
            }
        }
        for (int tier = 0; tier <= 5; tier++)
            assertTrue(Files.isRegularFile(RES.resolve("assets/gensokyou/models/block/ritual_core_" + tier + ".json")));
        for (String recipe : List.of("ritual_core", "ritual_stone", "ritual_pedestal"))
            assertTrue(Files.isRegularFile(RES.resolve("data/gensokyou/recipe/" + recipe + ".json")));
    }
}
