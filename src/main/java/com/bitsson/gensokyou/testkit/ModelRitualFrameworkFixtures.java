package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.block.*;
import com.bitsson.gensokyou.registry.ModBlockEntities;
import com.bitsson.gensokyou.ritual.model.*;
import com.google.gson.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.event.BlockEntityTypeAddBlocksEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import java.util.*;

/** Dev-only content, enabled only in the isolated model GameTest namespace; excluded from the jar. */
@EventBusSubscriber(modid = "gensokyou")
public final class ModelRitualFrameworkFixtures {
    private static Block anchor, body, tray, pedestal;
    private static boolean enabled() {
        return !FMLEnvironment.production && Arrays.asList(System.getProperty("neoforge.enabledGameTestNamespaces", "").split(",")).contains("gensokyou_models");
    }
    public static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("gensokyou_models", "framework_" + path); }
    private static BlockBehaviour.Properties properties() { return BlockBehaviour.Properties.of().noOcclusion().dynamicShape().noLootTable(); }
    @SubscribeEvent public static void register(RegisterEvent event) {
        if (!enabled()) return;
        event.register(Registries.BLOCK, id("anchor"), () -> anchor = new ModelRitualCoreBlock(properties()));
        event.register(Registries.BLOCK, id("proxy_part"), () -> body = new ModelRitualPartBlock(properties()));
        event.register(Registries.BLOCK, id("proxy_tray"), () -> tray = new ModelRitualPartBlock(properties()));
        event.register(Registries.BLOCK, id("proxy_pedestal"), () -> pedestal = new ModelRitualPedestalBlock(properties()));
        event.register(Registries.ITEM, id("fresh_core"), () -> new Item(new Item.Properties()));
    }
    @SubscribeEvent public static void blockEntities(BlockEntityTypeAddBlocksEvent event) {
        if (!enabled()) return;
        event.modify(ModBlockEntities.RITUAL_CORE.get(), anchor);
        event.modify(ModBlockEntities.MODEL_RITUAL_PART.get(), body, tray);
        event.modify(ModBlockEntities.RITUAL_PEDESTAL.get(), pedestal);
    }
    public static ModelRitualRegistry registry() {
        var definition = new ModelRitualDefinition(id("definition"), id("business"),
                new ModelRitualDefinition.Roles(id("anchor"), id("proxy_part"), id("proxy_tray"), id("proxy_pedestal")),
                List.of(new ModelRitualDefinition.LayoutRef(id("six"), id("fresh_core")), new ModelRitualDefinition.LayoutRef(id("zero"), id("fresh_core"))),
                "dev-only isolated framework GameTest");
        return new ModelRitualRegistry(resource -> ModelRitualLayoutLoader.parse(resource, fixture(resource))).register(definition).freeze();
    }
    private static JsonArray array(Object... values) { return new Gson().toJsonTree(values).getAsJsonArray(); }
    private static JsonObject fixture(ResourceLocation resource) {
        var data = JsonParser.parseString("""
                {"version":7,"level":0,"period":2,"bounds":[-1,0,-1,12,4,2],
                 "cells":[{"offset":[0,0,0],"slot":-1,"boxes":[[0,0,0,64,64,64]]},
                          {"offset":[0,1,0],"slot":-1,"boxes":[[0,0,0,64,64,64]]}],
                 "slots":[],"slotOrder":[],"bones":[]}
                """).getAsJsonObject();
        data.addProperty("id", resource.toString()); data.addProperty("pattern", id("business").toString());
        data.addProperty("anchor", id("anchor").toString()); data.addProperty("blockFamily", id("proxy").toString());
        data.addProperty("atlas", id("atlas").toString());
        int[] ids = resource.equals(id("six")) ? new int[]{21,3,9,45,12,8} : new int[0];
        if (ids.length == 0) data.addProperty("level", 1);
        for (int i = 0; i < ids.length; i++) {
            var cell = new JsonObject(); cell.add("offset", array(i + 1,0,0)); cell.addProperty("slot", ids[i]); cell.add("boxes", array(new int[]{0,0,0,64,64,64}));
            data.getAsJsonArray("cells").add(cell);
            var slot = new JsonObject(); slot.addProperty("id", ids[i]); slot.add("cell", array(i+1,0,0)); slot.add("position", array(16*(i+1),16,0));
            data.getAsJsonArray("slots").add(slot); data.getAsJsonArray("slotOrder").add(ids[i]);
            var bone = new JsonObject(); bone.addProperty("name", "slot_"+ids[i]); bone.addProperty("mesh", false); bone.add("pivot", array(0,0,0));
            var tracks = new JsonObject(); tracks.add("position", array(new double[]{0,0,0,0},new double[]{2,0,2,0})); bone.add("tracks",tracks); data.getAsJsonArray("bones").add(bone);
        }
        var pulse = new JsonObject(); pulse.addProperty("period",2); pulse.add("bones",data.getAsJsonArray("bones").deepCopy());
        var clips = new JsonObject(); clips.add("pulse",pulse); data.add("animations",clips);
        return data;
    }
    private ModelRitualFrameworkFixtures() {}
}
