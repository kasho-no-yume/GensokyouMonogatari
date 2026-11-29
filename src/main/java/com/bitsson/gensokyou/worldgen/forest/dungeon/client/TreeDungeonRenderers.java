package com.bitsson.gensokyou.worldgen.forest.dungeon.client;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.client.renderer.FairyGeoRenderer;
import com.bitsson.gensokyou.worldgen.forest.dungeon.TreeDungeonBlocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class TreeDungeonRenderers {
    private TreeDungeonRenderers() {}

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(TreeDungeonBlocks.CACHE_ENTITY.get(), TreeBeamRenderer::new);
        event.registerEntityRenderer(TreeDungeonBlocks.GUARD.get(), FairyGeoRenderer::new);
    }
}
