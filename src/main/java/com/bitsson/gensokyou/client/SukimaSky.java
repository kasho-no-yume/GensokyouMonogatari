package com.bitsson.gensokyou.client;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.ritual.ferry.SukimaDimension;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent;
import org.joml.Matrix4f;

@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class SukimaSky extends DimensionSpecialEffects {
    private static final int SLICES = 48, BANDS = 24;
    private static final Point[][] DOME = dome();

    private record Point(float x, float y, float z, float u, float v) {
        void draw(BufferBuilder mesh, Matrix4f view) {
            mesh.addVertex(view, x, y, z).setUv(u, v).setColor(0xFFECBED9);
        }
    }

    // The portal texture has a circular alpha mask. Project its opaque disk from zenith
    // to horizon, then mirror below the horizon so there are no cube seams or holes.
    private static Point[][] dome() {
        Point[][] points = new Point[BANDS + 1][SLICES];
        for (int i = 0; i <= BANDS; i++) {
            double angle = i * Math.PI / BANDS;
            double radius = Math.sin(angle) * 32;
            double uv = .94 * Math.min(i, BANDS - i) / BANDS;
            for (int j = 0; j < SLICES; j++) {
                double azimuth = j * 2 * Math.PI / SLICES;
                double x = Math.sin(azimuth), z = -Math.cos(azimuth);
                points[i][j] = new Point((float) (x * radius), (float) (Math.cos(angle) * 32), (float) (z * radius),
                        (float) (.5 + x * uv), (float) (.5 + z * uv));
            }
        }
        return points;
    }

    private SukimaSky() { super(Float.NaN, false, SkyType.NONE, false, false); }

    @SubscribeEvent public static void register(RegisterDimensionSpecialEffectsEvent event) {
        event.register(SukimaDimension.KEY.location(), new SukimaSky());
    }

    @Override public Vec3 getBrightnessDependentFogColor(Vec3 color, float brightness) { return color; }
    @Override public boolean isFoggyAt(int x, int z) { return false; }
    @Override public boolean renderSnowAndRain(ClientLevel level, int ticks, float partial, LightTexture light,
                                                double x, double y, double z) { return true; }
    @Override public boolean tickRain(ClientLevel level, int ticks, Camera camera) { return true; }

    @Override public boolean renderSky(ClientLevel level, int ticks, float partial, Matrix4f view, Camera camera,
                                       Matrix4f projection, boolean foggy, Runnable setupFog) {
        setupFog.run();
        if (foggy || camera.getFluidInCamera() != FogType.NONE) return true;
        RenderSystem.depthMask(false);
        try {
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, GensokyouTextures.SUKIMA_PORTAL);
            var mesh = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (int i = 0; i < BANDS; i++) {
                for (int j = 0; j < SLICES; j++) {
                    int next = (j + 1) % SLICES;
                    DOME[i + 1][j].draw(mesh, view);
                    DOME[i + 1][next].draw(mesh, view);
                    DOME[i][next].draw(mesh, view);
                    DOME[i][j].draw(mesh, view);
                }
            }
            BufferUploader.drawWithShader(mesh.buildOrThrow());
        } finally {
            RenderSystem.depthMask(true);
        }
        return true;
    }
}
