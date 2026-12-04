package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.ModelRitualAssembly;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;

/** Every hit on a pedestal draws the same twelve edges, including across block boundaries. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class ModelRitualSelectionRenderer {
    private ModelRitualSelectionRenderer() {}

    @SubscribeEvent
    public static void reload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new ModelRitualSelection());
    }

    @SubscribeEvent
    public static void highlight(RenderHighlightEvent.Block event) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        var hit = event.getTarget();
        var pos = hit.getBlockPos();
        if (!level.getWorldBorder().isWithinBounds(pos)) return;
        var link = ModelRitualAssembly.link(level, pos);
        if (link == null) return;
        var localHit = hit.getLocation().subtract(pos.getX(), pos.getY(), pos.getZ());
        var bounds = ModelRitualSelection.outline(link.layout(), link.offset(), localHit);
        if (bounds == null) return;
        var anchor = link.anchor(pos);
        var camera = event.getCamera().getPosition();
        var box = bounds.inflate(.002).move(anchor.getX() - camera.x, anchor.getY() - camera.y, anchor.getZ() - camera.z);
        LevelRenderer.renderLineBox(event.getPoseStack(), event.getMultiBufferSource().getBuffer(RenderType.lines()),
                box, 0, 0, 0, .4F);
        event.setCanceled(true);
    }
}
