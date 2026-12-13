package com.bitsson.gensokyou.worldgen.human_village;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class VillageEarthResourceTest {
    private static final Path ROOT=Path.of("src/main/resources");
    @Test void everyColoredPartHasItsOwnModelAndEverySiteHasFourFacings() throws Exception {
        var root = ROOT.resolve("assets/gensokyou");
        var parts = JsonParser.parseString(Files.readString(ROOT.resolve("data/gensokyou/village_landscape/v1/parts.json"))).getAsJsonObject();
        for (var entry : parts.entrySet()) {
            var key = entry.getKey();
            var part = entry.getValue().getAsJsonObject();
            var model = JsonParser.parseString(Files.readString(root.resolve("models/block/village/"+key+".json"))).getAsJsonObject();
            assertFalse(model.toString().contains("tintindex"));
            for (var texture : model.getAsJsonObject("textures").entrySet()) {
                String name = texture.getValue().getAsString().replace("gensokyou:","");
                var image = javax.imageio.ImageIO.read(root.resolve("textures/"+name+".png").toFile());
                assertEquals(16,image.getWidth());
                assertEquals(16,image.getHeight());
                var color = new java.awt.Color(image.getRGB(8,8));
                assertFalse(color.getRed()==color.getBlue() && color.getRed()==color.getGreen(),name);
            }
            var variants = JsonParser.parseString(Files.readString(root.resolve("blockstates/village_"+key+".json"))).getAsJsonObject().getAsJsonObject("variants");
            if (part.get("facing").getAsBoolean()) {
                int rotation=0;
                for (String side : java.util.List.of("south","west","north","east")) {
                    assertEquals(rotation,variants.getAsJsonObject("facing="+side).get("y").getAsInt());
                    rotation+=90;
                }
            } else assertTrue(variants.has(""));
        }
    }
    @Test void finishedEarthUsesUntintedModelAndWorldgenSurfaceRule() throws Exception {
        var model=JsonParser.parseString(Files.readString(ROOT.resolve("assets/gensokyou/models/block/landmark_packed_earth.json"))).getAsJsonObject();
        assertEquals("minecraft:block/cube_bottom_top",model.get("parent").getAsString());
        assertFalse(model.toString().contains("tintindex"));
        for(var texture:model.getAsJsonObject("textures").entrySet()) {
            String name=texture.getValue().getAsString().replace("gensokyou:","");
            assertTrue(Files.exists(ROOT.resolve("assets/gensokyou/textures/"+name+".png")));
        }
        var settings=JsonParser.parseString(Files.readString(ROOT.resolve("data/gensokyou/worldgen/noise_settings/gensokyo.json")));
        assertTrue(hasVillageEarth(settings));
    }
    private static boolean hasVillageEarth(JsonElement value) {
        if(value.isJsonObject()) {
            var object=value.getAsJsonObject();
            if(object.has("if_true") && object.get("if_true").isJsonObject()) {
                var condition=object.getAsJsonObject("if_true");
                if(condition.has("biome_is") && condition.get("biome_is").toString().equals("[\"gensokyou:human_village\"]"))
                    return object.get("then_run").toString().contains("gensokyou:landmark_packed_earth");
            }
            for(var e:object.entrySet()) if(hasVillageEarth(e.getValue())) return true;
        } else if(value.isJsonArray()) for(var e:value.getAsJsonArray()) if(hasVillageEarth(e)) return true;
        return false;
    }
}
