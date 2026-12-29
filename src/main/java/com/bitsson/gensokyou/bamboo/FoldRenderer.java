package com.bitsson.gensokyou.bamboo;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Face;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.io.IOException;
import java.util.*;

/** Depth-select the nearest visible exit per pixel, then draw the translated view only there. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class FoldRenderer {
    private static ShaderInstance window;
    private static TextureTarget sky;
    private static final Map<Integer, Face> EXITS = new LinkedHashMap<>();
    private static final Set<ChunkPos> SOURCE = new HashSet<>();
    private static List<List<FoldSight.Pane>> layers = List.of();
    private static final List<RenderType> LAYERS = List.of(RenderType.solid(), RenderType.cutoutMipped(), RenderType.cutout(), RenderType.translucent());

    private FoldRenderer() {}

    @SubscribeEvent public static void register(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), Gensokyou.id("fold_window"),
                DefaultVertexFormat.POSITION), loaded -> window = loaded);
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            if (sky != null) sky.destroyBuffers();
            sky = null;
            EXITS.clear();
            SOURCE.clear();
            layers = List.of();
        }
    }

    public static boolean drawsPlayers() { return !EXITS.isEmpty(); }

    @SubscribeEvent public static void stage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) prepare(event);
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            boolean rabbits = GroveRabbits.prepare(event, layers);
            if (!EXITS.isEmpty() || rabbits) draw(event);
            GroveMist.draw(event);
        }
    }

    private static void prepare(RenderLevelStageEvent event) {
        EXITS.clear();
        SOURCE.clear();
        layers = List.of();
        var mc = Minecraft.getInstance();
        var plan = FoldSpace.plan(mc.level);
        if (plan == null || window == null) return;
        var eye = event.getCamera().getPosition();
        int range = GroveMist.viewDistance(eye);
        plan.forEachExit(eye.x, eye.z, range, id -> EXITS.put(id, plan.faces().get(id)));
        if (EXITS.isEmpty()) return;
        if (plan.swaps().size() == 1) {
            for (int id : EXITS.keySet()) SOURCE.addAll(FoldSpace.columns(plan.faces().get(id ^ 3)));
            layers = List.of(EXITS.entrySet().stream().map(entry -> new FoldSight.Pane(entry.getKey(), 0, 0,
                    entry.getValue().low(), entry.getValue().high(), new HashSet<>(FoldSpace.columns(entry.getValue())))).toList());
        } else {
            layers = FoldSight.layers(plan, eye.x, eye.z, range, SOURCE);
        }
        var main = mc.getMainRenderTarget();
        if (sky == null) sky = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
        if (sky.width != main.width || sky.height != main.height) sky.resize(main.width, main.height, Minecraft.ON_OSX);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, sky.frameBufferId);
        GL30.glBlitFramebuffer(0, 0, main.width, main.height, 0, 0, main.width, main.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        main.bindWrite(false);
    }

    private static void draw(RenderLevelStageEvent event) {
        var mc = Minecraft.getInstance();
        var eye = event.getCamera().getPosition();
        var shader = RenderSystem.getShader();
        int texture = RenderSystem.getShaderTexture(0);
        var view = new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
        var stack = RenderSystem.getModelViewStack();
        stack.pushMatrix().mul(event.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        try {
            if (EXITS.isEmpty()) {
                GroveRabbits.render(event, eye, null);
                return;
            }
            // The source copy also covers the tick where vanilla's view grid has just moved.
            var plan = FoldSpace.plan(mc.level);
            terrain(event, eye, SOURCE);
            players(event, eye, null);
            GroveRabbits.render(event, eye, null);
            GL11.glEnable(GL11.GL_STENCIL_TEST);
            RenderSystem.stencilMask(255);
            window.safeGetUniform("View").set(view);
            window.safeGetUniform("InverseView").set(view.invert());
            for (var layer : layers) layer(event, eye, plan, layer);
        } finally {
            RenderSystem.stencilFunc(GL11.GL_ALWAYS, 0, 255);
            RenderSystem.stencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_KEEP);
            GL11.glDisable(GL11.GL_STENCIL_TEST);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(true);
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.enableDepthTest();
            RenderSystem.disableBlend();
            RenderSystem.setShaderTexture(0, texture);
            RenderSystem.setShader(() -> shader);
            stack.popMatrix();
            RenderSystem.applyModelViewMatrix();
            EXITS.clear();
        }
    }

    private static void layer(RenderLevelStageEvent event, Vec3 eye, BambooPlan plan, List<FoldSight.Pane> panes) {
        GL11.glClearStencil(0);
        GL11.glClear(GL11.GL_STENCIL_BUFFER_BIT);
        RenderSystem.disableBlend();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.colorMask(false, false, false, false);
        RenderSystem.stencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_REPLACE);
        RenderSystem.setShader(() -> window);
        RenderSystem.setShaderTexture(0, sky.getColorTextureId());
        int mask = 0;
        for (var pane : panes) {
            var f = plan.faces().get(pane.id());
            float along = (float) f.axis().along(eye.x, eye.z);
            window.safeGetUniform("Cut").set((float) (f.plane() - f.axis().normal(eye.x + pane.dx(), eye.z + pane.dz())),
                    (float) pane.low() - along, (float) pane.high() - along, f.sign() * (f.axis() == BambooPlan.Axis.X ? 1f : 2f));
            RenderSystem.stencilFunc(GL11.GL_ALWAYS, ++mask, 255);
            quad();
        }
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.stencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_KEEP);
        RenderSystem.stencilFunc(GL11.GL_NOTEQUAL, 0, 255);
        RenderSystem.depthFunc(GL11.GL_ALWAYS);
        window.safeGetUniform("Cut").set(0f, 0f, 0f, 0f);
        quad(); // remove the hidden neighbor, including its depth
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        mask = 0;
        for (var pane : panes) {
            var f = plan.faces().get(pane.id());
            RenderSystem.stencilFunc(GL11.GL_EQUAL, ++mask, 255);
            var origin = eye.add(pane.dx(), 0, pane.dz());
            terrain(event, origin.add(f.dx(), 0, f.dz()), pane.columns());
            players(event, origin, f);
            GroveRabbits.render(event, origin, f);
        }
    }

    private static void quad() {
        var b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        b.addVertex(-1, -1, 0); b.addVertex(1, -1, 0); b.addVertex(1, 1, 0); b.addVertex(-1, 1, 0);
        BufferUploader.drawWithShader(b.buildOrThrow());
    }

    private static void terrain(RenderLevelStageEvent e, Vec3 camera, Set<ChunkPos> columns) {
        for (var type : LAYERS) {
            ShaderInstance program = null;
            for (RenderSection section : FoldClient.meshes()) {
                var pos = section.getOrigin();
                if (section.getCompiled().isEmpty(type) || !columns.contains(new ChunkPos(pos))) continue;
                if (program == null) {
                    type.setupRenderState();
                    program = RenderSystem.getShader();
                    program.setDefaultUniforms(VertexFormat.Mode.QUADS, e.getModelViewMatrix(), e.getProjectionMatrix(), Minecraft.getInstance().getWindow());
                    program.apply();
                }
                var offset = program.CHUNK_OFFSET;
                if (offset == null) continue;
                offset.set((float) (pos.getX() - camera.x), (float) (pos.getY() - camera.y), (float) (pos.getZ() - camera.z));
                offset.upload();
                var buffer = section.getBuffer(type);
                buffer.bind();
                buffer.draw();
            }
            if (program != null) {
                program.safeGetUniform("ChunkOffset").set(0f, 0f, 0f);
                program.clear();
                VertexBuffer.unbind();
                type.clearRenderState();
            }
        }
    }

    // Emit the same interpolated pose into the source and destination passes while it straddles
    // the plane. The source depth test keeps only its near pixels; the stencil fills the rest.
    private static void players(RenderLevelStageEvent e, Vec3 eye, Face window) {
        var mc = Minecraft.getInstance();
        var renderer = mc.getEntityRenderDispatcher();
        var buffers = mc.renderBuffers().bufferSource();
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (var entity : mc.level.players()) {
            if (!(entity instanceof RemotePlayer peer)) continue;
            Vec3 pos = FoldSpace.sample(peer, peer.getPosition(partial));
            Vec3 local = project(mc.level, pos, eye, window);
            if (local == null) continue;
            var v = local.subtract(eye);
            renderer.render(peer, v.x, v.y, v.z, Mth.lerp(partial, peer.yRotO, peer.getYRot()), partial,
                    new PoseStack(), buffers, renderer.getPackedLightCoords(peer, partial));
            buffers.endBatch();
        }
    }

    static Vec3 project(Level level, Vec3 pos, Vec3 eye, Face window) {
        if (window == null) {
            if (pos.distanceToSqr(eye) <= 128 * 128 && FoldSpace.first(level, eye, pos) < 0) return pos;
            for (var f : EXITS.values()) {
                var projected = pos.add(-f.dx(), 0, -f.dz());
                if (f.near(projected.x, projected.z, 1) && facing(f, projected)) return projected;
            }
            return null;
        }
        var local = pos.add(-window.dx(), 0, -window.dz());
        if (facing(window, local) && local.distanceToSqr(eye) <= 128 * 128) return local;
        return window.near(pos.x, pos.z, 1) && !facing(window, pos) ? pos : null;
    }

    private static boolean facing(Face f, Vec3 pos) {
        return (f.axis().normal(pos.x, pos.z) >= f.plane()) == (f.sign() > 0);
    }
}
