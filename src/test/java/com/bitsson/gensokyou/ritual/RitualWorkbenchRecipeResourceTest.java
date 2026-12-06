package com.bitsson.gensokyou.ritual;

import com.google.gson.*;
import org.junit.jupiter.api.Test;

import java.nio.file.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class RitualWorkbenchRecipeResourceTest {
    private static final Path RES = Path.of("src/main/resources");
    private static final Set<String> PRODUCTION = Set.of("designed", "provisional-high-tier");
    private static JsonObject json(Path path) throws Exception { return JsonParser.parseString(Files.readString(path)).getAsJsonObject(); }
    private static JsonArray manifest() throws Exception {
        return JsonParser.parseString(Files.readString(Path.of("tools/data/ritual_workbench_costs.json"))).getAsJsonArray();
    }
    @Test void everyTierHasExplicitOwnershipAndProductionOrPendingStatus() throws Exception {
        Set<String> expected = new HashSet<>(), actual = new HashSet<>();
        try (var files = Files.list(RES.resolve("data/gensokyou/model_rituals"))) {
            for (var path : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                var layout = json(path);
                if (layout.get("pattern").getAsString().equals("gensokyou:sair_energy_circle")) continue;
                expected.add(layout.get("pattern").getAsString() + "/" + layout.get("level").getAsInt());
            }
        }
        int production = 0, pending = 0, lowTier = 0, provisional = 0;
        for (var element : manifest()) {
            var entry = element.getAsJsonObject(); String key = entry.get("ritual").getAsString() + "/" + entry.get("tier").getAsInt();
            assertTrue(actual.add(key), "duplicate ritual/tier ownership: " + key);
            var layout = json(RES.resolve("data/gensokyou/model_rituals/" + entry.get("layout").getAsString() + ".json"));
            assertEquals(entry.get("ritual"), layout.get("pattern")); assertEquals(entry.get("tier"), layout.get("level"));
            String status = entry.get("recipe_status").getAsString();
            if (PRODUCTION.contains(status)) {
                production++;
                if (entry.get("tier").getAsInt() <= 2) { assertEquals("designed", status); lowTier++; }
                else { assertEquals("provisional-high-tier", status); provisional++; }
            }
            else { assertEquals("pending-independent-design", entry.get("recipe_status").getAsString()); assertTrue(entry.getAsJsonArray("costs").isEmpty()); pending++; }
        }
        assertEquals(expected, actual); assertEquals(68, production); assertEquals(24, pending);
        assertEquals(61, lowTier); assertEquals(7, provisional);
    }
    @Test void productionRecipesPreserveCountedPredicatesGateAndCanonicalOutput() throws Exception {
        for (var element : manifest()) {
            var entry = element.getAsJsonObject();
            if (!PRODUCTION.contains(entry.get("recipe_status").getAsString())) continue;
            var recipe = json(RES.resolve("data/gensokyou/recipe/" + entry.get("layout").getAsString() + ".json"));
            assertEquals("gensokyou:ritual_workbench", recipe.get("type").getAsString());
            assertEquals(entry.get("ritual"), recipe.get("ritual")); assertEquals(entry.get("tier"), recipe.get("tier")); assertEquals(entry.get("tier"), recipe.get("gate"));
            var materials = recipe.getAsJsonArray("materials"); var costs = entry.getAsJsonArray("costs");
            assertEquals(costs.size(), materials.size());
            int[] counts = new int[materials.size()]; Set<Integer> slots = new HashSet<>();
            for (var c : recipe.getAsJsonArray("cells")) {
                var cell = c.getAsJsonObject(); int slot = cell.get("slot").getAsInt(), material = cell.get("material").getAsInt(), count = cell.get("count").getAsInt();
                assertTrue(slot >= 0 && slot < 81 && slots.add(slot)); assertTrue(material >= 0 && material < materials.size()); assertTrue(count > 0 && count <= 64);
                counts[material] += count;
            }
            for (int n = 0; n < materials.size(); n++) {
                assertEquals(costs.get(n).getAsJsonObject().get("ingredient"), materials.get(n));
                assertEquals(costs.get(n).getAsJsonObject().get("count").getAsInt(), counts[n]);
            }
            var output = recipe.getAsJsonObject("result");
            assertEquals("gensokyou:model_ritual_core", output.get("id").getAsString()); assertEquals(1, output.get("count").getAsInt());
            assertEquals("gensokyou:" + entry.get("layout").getAsString(), output.getAsJsonObject("components").get("gensokyou:model_ritual_layout").getAsString());
            assertEquals(1, output.getAsJsonObject("components").size(), "fresh output carries only layout identity");
        }
    }
    @Test void discoveryUsesTheExactServerRecipeWithoutOrdinaryCoreRecipes() throws Exception {
        Set<String> workbench = new HashSet<>();
        try (var files = Files.list(RES.resolve("data/gensokyou/recipe"))) {
            for (var path : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                var recipe = json(path); String type = recipe.get("type").getAsString();
                if (type.equals("gensokyou:ritual_workbench")) workbench.add("gensokyou:" + path.getFileName().toString().replace(".json", ""));
                else if (recipe.has("result") && recipe.get("result").isJsonObject())
                    assertNotEquals("gensokyou:model_ritual_core", recipe.getAsJsonObject("result").get("id").getAsString(), "ordinary core recipe: " + path);
            }
        }
        Map<String, Integer> pages = new HashMap<>();
        try (var files = Files.list(RES.resolve("assets/gensokyou/patchouli_books/gensokyou_book/en_us/entries"))) {
            for (var path : files.toList()) {
                for (var e : json(path).getAsJsonArray("pages")) {
                    var page = e.getAsJsonObject();
                    if (page.get("type").getAsString().equals("gensokyou:ritual_workbench_page")) pages.merge(page.get("recipe").getAsString(), 1, Integer::sum);
                    else if (page.has("recipe")) assertFalse(workbench.contains(page.get("recipe").getAsString()), "old 3x3 discovery page: " + path);
                }
            }
        }
        assertEquals(68, workbench.size()); assertEquals(workbench, pages.keySet());
        assertTrue(pages.values().stream().allMatch(n -> n == 1));
        var template = json(RES.resolve("assets/gensokyou/patchouli_books/gensokyou_book/en_us/templates/ritual_workbench_page.json"));
        assertEquals("com.bitsson.gensokyou.client.book.RitualWorkbenchComponent", template.getAsJsonArray("components").get(0).getAsJsonObject().get("class").getAsString());
    }
    @Test void recipesHaveOneCentralStrictPredecessorAndCompactTierCosts() throws Exception {
        Map<String, NavigableMap<Integer, String>> families = new HashMap<>();
        for (var e : manifest()) {
            var entry = e.getAsJsonObject();
            families.computeIfAbsent(entry.get("ritual").getAsString(), k -> new TreeMap<>())
                    .put(entry.get("tier").getAsInt(), entry.get("layout").getAsString());
        }
        int[] minimum = {9, 16, 25, 36, 49, 64}, maximum = {16, 25, 36, 49, 64, 81};
        for (var e : manifest()) {
            var entry = e.getAsJsonObject();
            if (!PRODUCTION.contains(entry.get("recipe_status").getAsString())) continue;
            var recipe = json(RES.resolve("data/gensokyou/recipe/" + entry.get("layout").getAsString() + ".json"));
            int tier = entry.get("tier").getAsInt(); var cells = recipe.getAsJsonArray("cells");
            assertTrue(cells.size() >= minimum[tier] && cells.size() <= maximum[tier]);
            Set<Integer> slots = new HashSet<>(); int coreCount = 0;
            for (var c : cells) {
                var cell = c.getAsJsonObject(); int slot = cell.get("slot").getAsInt(); slots.add(slot);
                assertEquals(1, cell.get("count").getAsInt(), "one item per cell");
                if (cell.get("material").getAsInt() == 0) { coreCount++; assertEquals(40, slot); }
            }
            assertEquals(1, coreCount);
            // Every occupied row is filled and centered.
            for (int r = 0; r < 9; r++) {
                int left = 9, right = -1;
                for (int c = 0; c < 9; c++) if (slots.contains(r * 9 + c)) { left = Math.min(left, c); right = c; }
                if (right < 0) continue;
                assertEquals(8, left + right, "centered row");
                for (int c = left; c <= right; c++) assertTrue(slots.contains(r * 9 + c), "no interior gap");
            }
            for (int slot : slots) assertTrue(slots.contains(80 - slot), "center-symmetric footprint");
            Set<Integer> connected = new HashSet<>(); var queue = new ArrayDeque<Integer>(); queue.add(40);
            while (!queue.isEmpty()) {
                int slot = queue.removeFirst();
                if (!slots.contains(slot) || !connected.add(slot)) continue;
                if (slot / 9 > 0) queue.add(slot - 9);
                if (slot / 9 < 8) queue.add(slot + 9);
                if (slot % 9 > 0) queue.add(slot - 1);
                if (slot % 9 < 8) queue.add(slot + 1);
            }
            assertEquals(slots, connected, "all recipe cells connect to the central core");
            var core = recipe.getAsJsonArray("materials").get(0).getAsJsonObject();
            assertEquals("neoforge:components", core.get("type").getAsString()); assertTrue(core.get("strict").getAsBoolean());
            var previous = families.get(entry.get("ritual").getAsString()).lowerEntry(tier);
            if (previous == null) {
                assertEquals("gensokyou:ritual_core", core.getAsJsonArray("items").get(0).getAsString());
                assertTrue(core.getAsJsonObject("components").isEmpty());
            } else {
                assertEquals("gensokyou:model_ritual_core", core.getAsJsonArray("items").get(0).getAsString());
                assertEquals("gensokyou:" + previous.getValue(), core.getAsJsonObject("components").get("gensokyou:model_ritual_layout").getAsString());
            }
            Set<String> items = new HashSet<>();
            for (var m : recipe.getAsJsonArray("materials")) if (m.getAsJsonObject().has("item")) items.add(m.getAsJsonObject().get("item").getAsString());
            assertTrue(items.contains("gensokyou:ritual_stone_" + tier));
            assertTrue(items.contains("gensokyou:ritual_stone_stairs_" + tier));
            assertTrue(items.contains("gensokyou:ritual_pedestal"));
        }
    }
    @Test void basicWorkbenchNeedsNoPriorRitualOrModelCore() throws Exception {
        var recipe = json(RES.resolve("data/gensokyou/recipe/ritual_crafting_workbench.json"));
        assertEquals("minecraft:crafting_shaped", recipe.get("type").getAsString());
        String data = recipe.toString();
        assertTrue(data.contains("gensokyou:ritual_stone_0")); assertTrue(data.contains("minecraft:crafting_table"));
        assertFalse(data.contains("model_ritual_core")); assertFalse(data.contains("spirit_iron"));
    }
}
