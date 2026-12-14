package com.bitsson.gensokyou.client.resident;

import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class VillageSiteCatalogTest {
    private static final Path SITES = Path.of("src/main/resources/assets/gensokyou/village_sites");

    static VillageSiteDefinition site(String kind) throws IOException {
        return VillageSiteDefinition.parse(JsonParser.parseString(Files.readString(SITES.resolve(kind + ".json"))).getAsJsonObject());
    }

    @Test void allSevenShippedSitesSurviveBrokenNeighbours() throws IOException {
        Map<ResourceLocation,String> files = new HashMap<>();
        for (String kind : VillageSiteDefinition.KINDS) files.put(id(kind), Files.readString(SITES.resolve(kind + ".json")));
        String well = files.get(id("well"));
        files.put(id("duplicate"), well.replace("right", "left"));
        files.put(id("future"), well.replace("\"version\":1", "\"version\":2"));
        files.put(id("incomplete"), "{\"version\":1,\"kind\":\"stall\"}");
        files.put(id("invalid"), well.replace("[-1,0,1]", "[1e999,0,1]"));
        files.put(id("long"), files.get(id("field_path")).replace("[4,1,0]", "[24,1,0]"));
        var loaded = VillageSiteCatalog.load(files, block -> block.getPath().startsWith("village_"));
        var errors = loaded.errors().stream().collect(Collectors.toMap(VillageSiteCatalog.Error::resource, VillageSiteCatalog.Error::reason));
        assertEquals(5, errors.size());
        assertTrue(errors.get(id("duplicate")).contains("duplicate slot"));
        assertTrue(errors.get(id("future")).contains("version 2"));
        assertTrue(errors.get(id("incomplete")).contains("variant"));
        assertTrue(errors.get(id("invalid")).contains("coordinate"));
        assertTrue(errors.get(id("long")).contains("4..16"));
        assertEquals(7, loaded.definitions().size());
        for (var site : loaded.definitions()) {
            assertEquals("gensokyou:village_" + site.kind(), site.block().toString());
            assertEquals(site.kind().equals("well") ? "wood" : "default", site.variant());
        }
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.parse("gensokyou:village_sites/" + name + ".json");
    }
}
