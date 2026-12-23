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
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import qouteall.imm_ptl.core.ducks.IEFrameBuffer;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;

import java.io.IOException;

/** Each world pass fogs its opaque depth before IP draws the next view into the stencil. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class BambooFog {
    private static final int RADIUS = GensokyoLayout.ISLAND_RADIUS;
    private static final int STEP = 8;
    private static ShaderInstance shader;
    private static GensokyoLayout layout;
    private static DynamicTexture field;
    private static TextureTarget depth;

    private BambooFog() {}

    @SubscribeEvent public static void register(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), Gensokyou.id("bamboo_fog"),
                DefaultVertexFormat.POSITION), loaded -> shader = loaded);
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { setLayout(false, 0); }

    static void setLayout(boolean folded, long seed) {
        if (folded && layout != null && layout.layoutSeed() == seed) return;
        if (field != null) field.close();
        if (depth != null) depth.destroyBuffers();
        field = null;
        depth = null;
        layout = folded ? new GensokyoLayout(seed) : null;
        if (layout != null) layout.enableBambooFolds();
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

    public static boolean obscured(Portal portal, Vec3 eye) {
        if (layout == null || !FoldFace.GROVE.equals(portal.portalTag)) return false;
        // In the interior every approach crosses at least the last 32 blocks of natural forest,
        // except at the courtyard. Don't cull a view that could still be clear inside its apron.
        var nearest = portal.getNearestPointInPortal(eye);
        var anchor = GensokyoLayout.Region.BAMBOO;
        return eye.distanceToSqr(nearest) > 36 * 36
                && Math.hypot(nearest.x - anchor.landmarkX(), nearest.z - anchor.landmarkZ()) > 140;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || layout == null || shader == null) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.dimension().equals(HakureiShrineLandmark.GENSOKYO_DIMENSION)) return;
        var eye = event.getCamera().getPosition();
        float range = mc.options.getEffectiveRenderDistance() * 16f;
        if (eye.x < -768 - range || eye.z < -512 - range || eye.x > RADIUS + range || eye.z > RADIUS + range) return;
        if (field == null) field = makeField();
        var main = mc.getMainRenderTarget();
        if (depth == null) depth = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
        if (depth.width != main.width || depth.height != main.height) depth.resize(main.width, main.height, Minecraft.ON_OSX);
        boolean stencil = ((IEFrameBuffer) main).ip_getIsStencilBufferEnabled();
        if (((IEFrameBuffer) depth).ip_getIsStencilBufferEnabled() != stencil)
            ((IEFrameBuffer) depth).ip_setIsStencilBufferEnabledAndReload(stencil);
        depth.copyDepthFrom(main);
        main.bindWrite(false);
        var inverse = new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix()).invert();
        shader.safeGetUniform("InverseView").set(inverse);
        shader.safeGetUniform("Eye").set((float) eye.x, (float) eye.y, (float) eye.z);
        shader.safeGetUniform("Range").set(range);
        var gate = shader.safeGetUniform("Cut");
        gate.set(0f, 0f, 0f, 0f);
        if (PortalRendering.isRendering()) {
            var portal = PortalRendering.getRenderingPortal();
            if (FoldFace.matches(portal)) {
                var face = new FoldFace(portal);
                var delta = portal.getDestPos().subtract(portal.getOriginPos());
                gate.set((float) delta.x, (float) delta.z, (float) face.normal(portal.getDestPos()), face.xAxis() ? 1f : -1f);
            }
        }
        int previous0 = RenderSystem.getShaderTexture(0), previous1 = RenderSystem.getShaderTexture(1);
        var previousShader = RenderSystem.getShader();
        RenderSystem.setShaderTexture(0, depth.getDepthTextureId());
        RenderSystem.setShaderTexture(1, field.getId());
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
        RenderSystem.setShader(() -> previousShader);
    }
}
