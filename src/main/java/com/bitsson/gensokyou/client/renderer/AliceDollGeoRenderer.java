package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.client.model.AliceDollGeoModel;
import com.bitsson.gensokyou.entity.AliceDollEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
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
        Vec3 anchor = doll.threadAnchor();
        if (anchor == null) return;
        Vec3 origin = doll.getPosition(partial);
        Vec3 delta = anchor.subtract(origin).subtract(0, 1.05, 0);
        double length = delta.length();
        if (length < .01) return;
        double clip = Math.min(96, Minecraft.getInstance().options.getEffectiveRenderDistance() * 16.0);
        int count = Math.clamp((int) Math.ceil(Math.min(clip, length)), 2, 16);
        var lines = buffers.getBuffer(RenderType.lines());
        int rgb = silk(doll.appearance().color());
        Vec3 last = new Vec3(0, 1.05, 0);
        for (int i = 1; i <= count; i++) {
            double t = i / (double) count;
            double wave = Math.sin(Math.PI * t) * (.11 + .04 * Math.sin((doll.tickCount + partial) * .15 + i));
            var point = delta.scale(t * Math.min(1, clip / length)).add(0, 1.05 - wave, 0);
            var normal = point.subtract(last).normalize();
            for (Vec3 v : new Vec3[]{last, point}) lines.addVertex(pose.last().pose(), (float) v.x, (float) v.y, (float) v.z)
                    .setColor(0xCF000000 | rgb).setNormal(pose.last(), (float) normal.x, (float) normal.y, (float) normal.z);
            last = point;
        }
    }
}
