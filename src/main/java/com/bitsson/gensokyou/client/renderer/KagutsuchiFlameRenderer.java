package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.client.VisualPreferences;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.joml.Vector3f;

import java.util.*;

/** Model-surface fire, sampled once per resource reload; no particles, world scans or network ticks. */
final class KagutsuchiFlameRenderer {
    private static final ResourceLocation WHITE = Gensokyou.id("textures/ran/white.png");
    private static final Map<ModelRitualLayout, List<Vector3f>> SURFACES = new IdentityHashMap<>();

    static void clear() { SURFACES.clear(); }

    static void render(ModelRitualLayout layout, double now, float envelope, PoseStack pose, MultiBufferSource buffers) {
        var points = SURFACES.computeIfAbsent(layout, KagutsuchiFlameRenderer::surface);
        var out = buffers.getBuffer(DanmakuRenderTypes.translucent(WHITE));
        float tier = layout.level();
        float phaseOffset = (float) ((now / 1900) % (Math.PI * 2));
        double density = VisualPreferences.density();
        for (int i = 0; i < points.size(); i++) {
            // Hash-based thinning keeps coverage distributed across the whole model at low quality.
            if ((i * 0.61803398875) % 1 > density) continue;
            var p = points.get(i);
            float phase = i * 2.399963F;
            float cycle = (float) ((now / (29 + i % 17) + i * .381966) % 1);
            float life = Mth.sin(cycle * Mth.PI);
            float height = (.9F + tier * .32F) * (.6F + 1.1F * life);
            float width = (.31F + tier * .035F) * (.75F + life * .25F);
            float angle = phase + phaseOffset;
            FlameAuraGeometry.emit(out, pose.last(), p.x, p.y - .04F + cycle * .13F, p.z,
                    height, width, angle, now, phase, 175 * envelope * life);
            // A short, brighter heart makes each root read as fire while leaving the model legible.
            FlameAuraGeometry.emit(out, pose.last(), p.x, p.y - .025F, p.z,
                    height * .42F, width * .52F, angle + Mth.HALF_PI, now, phase + 1.2F,
                    145 * envelope * life);
        }
        // Broad overlapping waves around the central furnace replace the rigid orange flame mesh.
        int crown = VisualPreferences.countMin1(12 + layout.level() * 4);
        float radius = .38F + tier * .24F;
        float hearth = .7F + tier * .6F;
        for (int i = 0; i < crown; i++) {
            float angle = i * 2 * Mth.PI / crown;
            float cycle = (float) ((now / (33 + i % 9) + i * .2718) % 1);
            float life = Mth.sin(cycle * Mth.PI);
            FlameAuraGeometry.emit(out, pose.last(), .5F + Mth.cos(angle) * radius,
                    hearth + cycle * .24F, .5F + Mth.sin(angle) * radius,
                    (2 + tier * .85F) * (.65F + life * .65F), .48F + tier * .14F,
                    angle + Mth.HALF_PI, now, i * 1.7F, 165 * envelope * life);
        }
    }

    private static List<Vector3f> surface(ModelRitualLayout layout) {
        var triangles = new ArrayList<Vector3f[]>();
        // Static body contains the actual floor, sloped roofs, torii, rocks and furnace ledges.
        var id = ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(
                layout.id().getNamespace(), "block/" + layout.id().getPath() + "/body"));
        for (BakedQuad quad : Minecraft.getInstance().getModelManager().getModel(id)
                .getQuads(null, null, RandomSource.create(0))) {
            int[] data = quad.getVertices(); int stride = data.length / 4;
            Vector3f[] vertices = new Vector3f[4];
            for (int v = 0; v < 4; v++) vertices[v] = new Vector3f(Float.intBitsToFloat(data[v * stride]),
                    Float.intBitsToFloat(data[v * stride + 1]), Float.intBitsToFloat(data[v * stride + 2]));
            triangles.add(new Vector3f[]{vertices[0], vertices[1], vertices[2]});
            triangles.add(new Vector3f[]{vertices[0], vertices[2], vertices[3]});
        }
        var points = new ArrayList<Vector3f>();
        var bounds = layout.bounds();
        float spacing = .72F + layout.level() * .045F;
        for (float x = (float) bounds.minX + .35F; x < bounds.maxX - .2; x += spacing) {
            for (float z = (float) bounds.minZ + .35F; z < bounds.maxZ - .2; z += spacing) {
                float floor = Float.POSITIVE_INFINITY, top = Float.NEGATIVE_INFINITY;
                for (Vector3f[] tri : triangles) {
                    float y = height(tri, x, z);
                    if (!Float.isFinite(y) || y < .12F) continue;
                    floor = Math.min(floor, y); top = Math.max(top, y);
                }
                if (Float.isFinite(top)) {
                    points.add(new Vector3f(x, top + .03F, z));
                    if (top - floor > 1.5F) points.add(new Vector3f(x, floor + .03F, z));
                }
            }
        }
        // Interleave rather than row-thin when quality is reduced.
        Collections.shuffle(points, new Random(layout.id().hashCode()));
        return List.copyOf(points);
    }

    private static float height(Vector3f[] triangle, float x, float z) {
        var a = triangle[0]; var b = triangle[1]; var c = triangle[2];
        float det = (b.z - c.z) * (a.x - c.x) + (c.x - b.x) * (a.z - c.z);
        if (Math.abs(det) < .00001F) return Float.NaN;
        float u = ((b.z - c.z) * (x - c.x) + (c.x - b.x) * (z - c.z)) / det;
        float v = ((c.z - a.z) * (x - c.x) + (a.x - c.x) * (z - c.z)) / det;
        if (u < 0 || v < 0 || u + v > 1) return Float.NaN;
        return u * a.y + v * b.y + (1 - u - v) * c.y;
    }
    private KagutsuchiFlameRenderer() {}
}
