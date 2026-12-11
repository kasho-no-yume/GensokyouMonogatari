package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;

/** Shared immutable local meshes. No entry belongs to an individual block entity. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class ModelRitualStaticMeshes {
    private static final boolean ENABLED = !Boolean.getBoolean("gensokyou.disableModelRitualStaticMeshes");
    private static final long BUDGET = 64L * 1024 * 1024;
    private static final BoundedMeshCache<Key, VertexBuffer> CACHE = new BoundedMeshCache<>(BUDGET, VertexBuffer::close);
    record Key(ModelResourceLocation model, BlockState state, int light, int overlay) {}
    public record Stats(long hits, long uploads, long draws, long fallbacks, long bytes, int entries, long clears,
                        long releasedBytes, long releasedEntries) {}
    private static long hits, uploads, draws, fallbacks, clears, releasedBytes, releasedEntries;
    private static Object world;

    static boolean eligible(ModelRitualLayout.Bone bone) {
        // Even constant nonzero tracks change normals/geometry and stay on the authored path.
        return bone.mesh() && bone.tracks().isEmpty() && !bone.name().equals("visual_water");
    }

    public static boolean enabled() { return ENABLED; }
    public static Stats stats() { return new Stats(hits, uploads, draws, fallbacks, CACHE.bytes(), CACHE.size(), clears, releasedBytes, releasedEntries); }

    @SubscribeEvent public static void clientTick(ClientTickEvent.Post event) {
        Object current = Minecraft.getInstance().level;
        if (world != current) { clear(); world = current; }
    }

    public static void clear() {
        if (!RenderSystem.isOnRenderThread()) { RenderSystem.recordRenderCall(ModelRitualStaticMeshes::clear); return; }
        long bytes = CACHE.bytes();
        int entries = CACHE.size();
        CACHE.clear();
        releasedBytes += bytes;
        releasedEntries += entries;
        clears++;
    }

    /** Original entity shader computes fog before ModelViewMat; use it only outside the fog band. */
    static boolean unfogged(AABB bounds, double x, double y, double z, double start) {
        double radius = Math.sqrt(Math.max(bounds.minX * bounds.minX, bounds.maxX * bounds.maxX)
                + Math.max(bounds.minY * bounds.minY, bounds.maxY * bounds.maxY)
                + Math.max(bounds.minZ * bounds.minZ, bounds.maxZ * bounds.maxZ));
        return Double.isFinite(start) && radius + Math.sqrt(x * x + y * y + z * z) < start;
    }

    static boolean draw(ModelRitualLayout layout, ModelRitualLayout.Bone bone, ModelResourceLocation model,
                        BlockState state, PoseStack pose, MultiBufferSource buffers, int light, int overlay, RenderType type) {
        var mc = Minecraft.getInstance();
        var orientation = new PoseStack();
        ModelRitualRenderer.orient(orientation, layout);
        var transform = new Matrix4f(pose.last().pose()).mul(new Matrix4f(orientation.last().pose()).invert());
        if (!ENABLED || !eligible(bone) || type != Sheets.cutoutBlockSheet()
                || buffers != mc.renderBuffers().bufferSource()
                || buffers.getClass() != MultiBufferSource.BufferSource.class
                || !translationOnly(transform)
                || !unfogged(layout.bounds(), transform.m30(), transform.m31(), transform.m32(), RenderSystem.getShaderFogStart())) {
            fallbacks++;
            return false;
        }
        var key = new Key(model, state, light, overlay);
        var buffer = CACHE.get(key);
        if (buffer == null) {
            try (var memory = new ByteBufferBuilder(65536)) {
                var builder = new BufferBuilder(memory, VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
                // Bake each facing's vertices AND normals, preserving vanilla directional lighting.
                mc.getBlockRenderer().getModelRenderer().renderModel(orientation.last(), builder, state,
                        mc.getModelManager().getModel(model), 1, 1, 1, light, overlay, ModelData.EMPTY, null);
                var mesh = builder.build();
                if (mesh == null) { fallbacks++; return false; }
                long bytes = (long) mesh.drawState().vertexCount() * DefaultVertexFormat.NEW_ENTITY.getVertexSize()
                        + (long) mesh.drawState().indexCount() * mesh.drawState().indexType().bytes;
                if (bytes > BUDGET) { mesh.close(); fallbacks++; return false; }
                buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                try {
                    buffer.bind();
                    buffer.upload(mesh); // upload owns and closes MeshData, including on failure
                } catch (RuntimeException | Error failure) {
                    buffer.close();
                    throw failure;
                } finally { VertexBuffer.unbind(); }
                CACHE.put(key, buffer, bytes);
                uploads++;
            }
        } else hits++;
        // Finish pending immediate geometry before changing shader/VAO state. No active consumer is retained.
        ((MultiBufferSource.BufferSource) buffers).endLastBatch();
        type.setupRenderState();
        try {
            buffer.bind();
            buffer.drawWithShader(new Matrix4f(RenderSystem.getModelViewMatrix()).mul(transform),
                    RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
            draws++;
        } finally {
            VertexBuffer.unbind();
            type.clearRenderState();
        }
        return true;
    }

    static boolean translationOnly(Matrix4f matrix) {
        return Math.abs(matrix.m00() - 1) < 1e-5 && Math.abs(matrix.m11() - 1) < 1e-5 && Math.abs(matrix.m22() - 1) < 1e-5
                && Math.abs(matrix.m01()) < 1e-5 && Math.abs(matrix.m02()) < 1e-5
                && Math.abs(matrix.m10()) < 1e-5 && Math.abs(matrix.m12()) < 1e-5
                && Math.abs(matrix.m20()) < 1e-5 && Math.abs(matrix.m21()) < 1e-5
                && Math.abs(matrix.m03()) < 1e-5 && Math.abs(matrix.m13()) < 1e-5
                && Math.abs(matrix.m23()) < 1e-5 && Math.abs(matrix.m33() - 1) < 1e-5;
    }

    private ModelRitualStaticMeshes() {}
}
