package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.util.UUID;

/** Optional bootstrap for a clean checkout without the old preview's hard-coded quick-play save. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class ModelRitualPreviewBootstrap {
    private static boolean launched;
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("gensokyou.modelFrameworkFreshPreview") || launched) return;
        var mc = Minecraft.getInstance();
        if (!(mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen) || mc.getOverlay() != null) return;
        launched = true; mc.options.pauseOnLostFocus = false;
        mc.options.renderDistance().set(8); mc.options.simulationDistance().set(8);
        mc.options.fov().set(70); mc.options.guiScale().set(3);
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        mc.createWorldOpenFlows().createFreshLevel("framework-chinkon-" + UUID.randomUUID(),
                new LevelSettings("Model framework baseline", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                new WorldOptions(1701, false, false),
                registry -> registry.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
    }
}
