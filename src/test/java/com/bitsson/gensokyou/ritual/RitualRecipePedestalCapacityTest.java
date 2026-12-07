package com.bitsson.gensokyou.ritual;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Creation recipes must fit a model layout; tier-gated recipes must fit their first eligible layout. */
class RitualRecipePedestalCapacityTest {

    private static final Path DATA = Path.of("src", "main", "resources", "data", "gensokyou");
    private static final Path RITUALS = DATA.resolve("model_rituals");
    private static final Path RECIPES = DATA.resolve("ritual_recipes");
    private static final String PEDESTAL_TAG = "#gensokyou:ritual_pedestals";
    private static final String EXACT_FILL_PATTERN = "gensokyou:kami_no_megumi_circle";

    @Test
    void everyRecipeFitsItsStructurePedestalCapacity() throws IOException {
        Map<String, List<int[]>> patterns = new LinkedHashMap<>();
        try (Stream<Path> files = Files.list(RITUALS)) {
            for (Path path : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                JsonObject raw = readJson(path);
                patterns.computeIfAbsent(raw.get("pattern").getAsString(), k -> new ArrayList<>())
                        .add(new int[]{raw.get("level").getAsInt(), raw.getAsJsonArray("slotOrder").size()});
            }
        }
        patterns.values().forEach(caps -> caps.sort(Comparator.comparingInt(cap -> cap[0])));
        assertTrue(!patterns.isEmpty(), "model layouts are loaded");

        try (Stream<Path> files = Files.list(RECIPES)) {
            for (Path path : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                JsonObject root = readJson(path);
                String patternId = root.get("pattern").getAsString();
                List<int[]> caps = patterns.get(patternId);
                assertTrue(caps != null, path.getFileName() + " 引用未知 pattern " + patternId);
                for (JsonElement element : root.getAsJsonArray("recipes")) {
                    JsonObject recipe = element.getAsJsonObject();
                    String name = recipe.get("name").getAsString();
                    int total = 0;
                    for (JsonElement ing : recipe.getAsJsonArray("ingredients")) {
                        total += ing.getAsJsonObject().get("count").getAsInt();
                    }
                    if (patternId.equals("gensokyou:zaohua_circle")) {
                        assertFalse(recipe.has("minTier"), name + " 以供位容量为准");
                        int maximum = caps.stream().mapToInt(cap -> cap[1]).max().orElseThrow();
                        assertTrue(total <= maximum, String.format(
                                "%s:%s 原料总量 Σcount=%d 超过最大祭品台数 %d",
                                patternId, name, total, maximum));
                        continue;
                    }
                    int minTier = recipe.has("minTier") ? recipe.get("minTier").getAsInt() : 1;
                    Integer cap = capacityAt(caps, minTier);
                    assertTrue(cap != null, String.format(
                            "%s:%s minTier=%d 超过该 pattern 最高阶，配方永不可用",
                            patternId, name, minTier));
                    assertTrue(total <= cap, String.format(
                            "%s:%s 原料总量 Σcount=%d 超过 minTier %d 的祭品台数 %d —— "
                                    + "祭品台一台一件，该配方在实机上永远匹配不上",
                            patternId, name, total, minTier, cap));
                    if (EXACT_FILL_PATTERN.equals(patternId)) {
                        assertEquals(cap.intValue(), total, String.format(
                                "%s:%s 八百万神恩要求逐阶恰好填满：Σcount=%d 应等于台位数 %d",
                                patternId, name, total, cap));
                    }
                }
            }
        }
    }

    /** 最小声明 level >= minTier 的累积台数；无此 level 返回 null。 */
    private static Integer capacityAt(List<int[]> caps, int minTier) {
        for (int[] cap : caps) {
            if (cap[0] >= minTier) {
                return cap[1];
            }
        }
        return null;
    }

    private static JsonObject readJson(Path path) throws IOException {
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
