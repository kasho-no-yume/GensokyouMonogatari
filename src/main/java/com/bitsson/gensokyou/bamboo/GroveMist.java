package com.bitsson.gensokyou.bamboo;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.landmark.HakureiShrineLandmark;
import com.bitsson.gensokyou.worldgen.GensokyoLayout;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.io.IOException;

/** Integrate once in unfolded camera distance, following the real tiles under the ray. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class GroveMist {
    private static final int RADIUS = GensokyoLayout.ISLAND_RADIUS;
    private static final int STEP = 8;
    private static ShaderInstance shader;
    private static GensokyoLayout layout;
    private static DynamicTexture field;
    private static DynamicTexture edges;
    private static TextureTarget depth;

    private GroveMist() {}

    @SubscribeEvent public static void register(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), Gensokyou.id("grove_mist"),
                DefaultVertexFormat.POSITION), loaded -> shader = loaded);
    }

    static void set(GensokyoLayout geography) {
        layout = geography;
    }

    static void close() {
        if (field != null) field.close();
        if (edges != null) edges.close();
        if (depth != null) depth.destroyBuffers();
        field = edges = null;
        depth = null;
        layout = null;
    }

    // RG and BA hold the positive-side destination tile for X and Z cuts respectively
    // in adjacent texels. A zero texel denotes ordinary adjacency.
    private static DynamicTexture makeEdges() {
        int size = RADIUS / 8;
        var texture = new DynamicTexture(size * 2, size, true);
        var pixels = texture.getPixels();
        for (var face : FoldSpace.plan(Minecraft.getInstance().level).faces()) {
            if (face.sign() < 0) continue;
            boolean x = face.axis() == com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Axis.X;
            for (int along = face.low(); along < face.high(); along += 16) {
                int u = ((x ? face.plane() : along) + RADIUS) >> 4;
                int v = ((x ? along : face.plane()) + RADIUS) >> 4;
                int dx = u + (face.dx() >> 4), dz = v + (face.dz() >> 4);
                pixels.setPixelRGBA(2 * u + (x ? 0 : 1), v, dx | dz << 16);
            }
        }
        texture.upload();
        texture.setFilter(false, false);
        return texture;
    }

    // Red = biome coverage, green = natural standing height. This continuous field spans unloaded
    // land too: looking in from outside, a hill or a roof does not turn off the intervening mist.
    private static DynamicTexture makeField() {
        int size = RADIUS * 2 / STEP;
        var texture = new DynamicTexture(size, size, true);
        var pixels = texture.getPixels();
        for (int u = 0; u < size; u++) for (int v = 0; v < size; v++) {
            int x = u * STEP - RADIUS + STEP / 2, z = v * STEP - RADIUS + STEP / 2;
            if (layout.regionAt(x, z) != GensokyoLayout.Region.BAMBOO) continue;
            int y = (int) Math.round(layout.surfaceHeight(x, z, 0));
            pixels.setPixelRGBA(u, v, 0xff0000ff | y << 8);
        }
        texture.upload();
        texture.setFilter(true, false);
        return texture;
    }

    static int viewDistance(Vec3 eye) {
        return FoldSpace.mistRange(layout, eye);
    }

    static void draw(RenderLevelStageEvent event) {
        if (layout == null || shader == null) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.dimension().equals(HakureiShrineLandmark.GENSOKYO_DIMENSION)) return;
        var eye = event.getCamera().getPosition();
        float range = mc.options.getEffectiveRenderDistance() * 16f;
        if (eye.x < -768 - range || eye.z < -512 - range || eye.x > RADIUS + range || eye.z > RADIUS + range) return;
        if (field == null) { field = makeField(); edges = makeEdges(); }
        var main = mc.getMainRenderTarget();
        if (depth == null) depth = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
        if (depth.width != main.width || depth.height != main.height) depth.resize(main.width, main.height, Minecraft.ON_OSX);
        if (main.isStencilEnabled() && !depth.isStencilEnabled()) depth.enableStencil();
        depth.copyDepthFrom(main);
        main.bindWrite(false);
        var inverse = new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix()).invert();
        shader.safeGetUniform("InverseView").set(inverse);
        shader.safeGetUniform("Eye").set((float) eye.x, (float) eye.y, (float) eye.z);
        shader.safeGetUniform("Range").set(range);
        shader.safeGetUniform("Visibility").set((float) FoldSpace.UNDERSTORY_RANGE,
                (float) FoldSpace.CANOPY_RANGE, (float) FoldSpace.ABOVE_RANGE);
        shader.safeGetUniform("Court").set((float) GensokyoLayout.EIENTEI_MIN_X, (float) GensokyoLayout.EIENTEI_MIN_Z,
                GensokyoLayout.EIENTEI_MAX_X + 1f, GensokyoLayout.EIENTEI_MAX_Z + 1f);
        int previous2 = RenderSystem.getShaderTexture(2);
        int previous0 = RenderSystem.getShaderTexture(0), previous1 = RenderSystem.getShaderTexture(1);
        var previousShader = RenderSystem.getShader();
        RenderSystem.setShaderTexture(0, depth.getDepthTextureId());
        RenderSystem.setShaderTexture(1, field.getId());
        RenderSystem.setShaderTexture(2, edges.getId());
        RenderSystem.setShader(() -> shader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        var quad = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        quad.addVertex(-1, -1, 0); quad.addVertex(1, -1, 0);
        quad.addVertex(1, 1, 0); quad.addVertex(-1, 1, 0);
        BufferUploader.drawWithShader(quad.buildOrThrow());
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
        RenderSystem.setShaderTexture(0, previous0);
        RenderSystem.setShaderTexture(1, previous1);
        RenderSystem.setShaderTexture(2, previous2);
        RenderSystem.setShader(() -> previousShader);
    }
}
