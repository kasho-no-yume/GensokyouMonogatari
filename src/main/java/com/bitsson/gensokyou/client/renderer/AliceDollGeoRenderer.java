package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.client.model.AliceDollGeoModel;
import com.bitsson.gensokyou.entity.AliceDollEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/** Renderer for the roughly 1.5-block authored doll model. */
public class AliceDollGeoRenderer extends GeoEntityRenderer<AliceDollEntity> {
    public AliceDollGeoRenderer(EntityRendererProvider.Context context) {
        super(context, new AliceDollGeoModel());
    }
}
