package com.bitsson.gensokyou.ritual;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Built-in ritual recipes must survive the loader's pattern/mode/ingredient ambiguity check. */
class RitualRecipeUniquenessTest {
    private static final Path DATA = Path.of("src/main/resources/data");

    private record Signature(String pattern, String mode, Map<String, Integer> ingredients) {}

    @Test
    void everyRitualRecipeHasUniqueInputsWithinItsPatternAndMode() throws IOException {
        Map<Signature, String> inputs = new HashMap<>();
        Map<String, Path> ids = new HashMap<>();
        List<String> conflicts = new ArrayList<>();
        try (var namespaces = Files.list(DATA)) {
            for (Path namespace : namespaces.filter(Files::isDirectory).sorted().toList()) {
                Path directory = namespace.resolve("ritual_recipes");
                if (!Files.isDirectory(directory)) continue;
                try (var files = Files.walk(directory)) {
                    for (Path path : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                        JsonObject root = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
                        String pattern = root.get("pattern").getAsString();
                        String fileId = directory.relativize(path).toString().replace('\\', '/');
                        fileId = fileId.substring(0, fileId.length() - ".json".length());
                        List<JsonElement> recipes = root.has("recipes")
                                ? root.getAsJsonArray("recipes").asList() : List.of(root);
                        for (int index = 0; index < recipes.size(); index++) {
                            JsonObject recipe = recipes.get(index).getAsJsonObject();
                            String name = root.has("recipes")
                                    ? stringOr(recipe, "name", fileId + "_" + index) : fileId;
                            String id = namespace.getFileName() + ":" + name;
                            Path previousId = ids.putIfAbsent(id, path);
                            if (previousId != null) conflicts.add(id + " is repeated in " + previousId + " and " + path);

                            Map<String, Integer> ingredients = new TreeMap<>();
                            for (JsonElement element : recipe.getAsJsonArray("ingredients")) {
                                JsonObject ingredient = element.getAsJsonObject();
                                int count = ingredient.has("count") ? ingredient.get("count").getAsInt() : 1;
                                ingredients.merge(ingredient.get("item").getAsString(), Math.max(1, count), Integer::sum);
                            }
                            Signature signature = new Signature(pattern, stringOr(recipe, "mode", "activation"),
                                    Map.copyOf(ingredients));
                            String previous = inputs.putIfAbsent(signature, id);
                            if (previous != null) conflicts.add(previous + " and " + id + " use the same inputs: " + ingredients);
                        }
                    }
                }
            }
        }
        assertTrue(!inputs.isEmpty(), "ritual recipe resources are loaded");
        assertTrue(conflicts.isEmpty(), () -> "Ambiguous ritual recipes:\n" + String.join("\n", conflicts));
    }

    private static String stringOr(JsonObject json, String key, String fallback) {
        return json.has(key) ? json.get(key).getAsString() : fallback;
    }
}
