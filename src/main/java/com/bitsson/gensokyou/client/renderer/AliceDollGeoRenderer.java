package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.client.model.AliceDollGeoModel;
import com.bitsson.gensokyou.entity.AliceDollEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/** Renderer for the roughly 1.5-block authored doll model. */
public class AliceDollGeoRenderer extends GeoEntityRenderer<AliceDollEntity> {
    /** Optional frame instrumentation, called after the body has actually been submitted. */
    public static java.util.function.Consumer<AliceDollEntity> onBodyRendered;
    public AliceDollGeoRenderer(EntityRendererProvider.Context context) {
        super(context, new AliceDollGeoModel());
    }

    static int silk(AliceDollEntity.ColorVariant variant) {
        return switch (variant) {
            case RED -> 0xFF596A;
            case BLUE -> 0x69C1FF;
            case GOLD -> 0xFFDC6B;
            case GREEN -> 0x6FE693;
            case VIOLET -> 0xBC89FF;
            case PINK -> 0xFFA6D0;
            case SILVER -> 0xDFECFF;
        };
    }

    @Override public void render(AliceDollEntity doll, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        if (doll.threadAnchor() != null && !ClientDollFlights.owns(doll)) return;
        super.render(doll, yaw, partial, pose, buffers, light);
        if (onBodyRendered != null) onBodyRendered.accept(doll);
    }
}
