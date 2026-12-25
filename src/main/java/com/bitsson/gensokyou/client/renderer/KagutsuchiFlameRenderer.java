package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.client.VisualPreferences;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import org.joml.Vector3f;

import java.util.*;

/** Model-surface fire, sampled once per resource reload; no particles, world scans or network ticks. */
final class KagutsuchiFlameRenderer {
    private record FireBed(List<Vector3f> points, float hearth) {}
    private static final Map<ModelRitualLayout, FireBed> SURFACES = new IdentityHashMap<>();

    static void clear() { SURFACES.clear(); }

    static void render(ModelRitualLayout layout, double now, float envelope, PoseStack pose, MultiBufferSource buffers) {
        var bed = SURFACES.computeIfAbsent(layout, KagutsuchiFlameRenderer::surface);
        var points = bed.points();
        var stroke = new RitualGlow.Stroke(buffers.getBuffer(RitualGlow.SOFT), pose.last());
        float tier = layout.level();
        double density = VisualPreferences.density();
        for (int i = 0; i < points.size(); i++) {
            // Hash-based thinning keeps coverage distributed across the whole model at low quality.
            if ((i * 0.61803398875) % 1 > density) continue;
            var p = points.get(i);
            FlameAuraGeometry.HEARTH.emit(stroke, p.x, p.y - .04F, p.z,
                    .37F + tier * .032F, 1.16F + tier * .25F, 4, now, i * 2.399963F, .61F * envelope);
        }
        FlameAuraGeometry.HEARTH.emit(stroke, .5F, bed.hearth(), .5F, .72F + tier * .31F,
                2.15F + tier * 1.12F, VisualPreferences.countMin1(14 + layout.level() * 3), now, 1.3F, .86F * envelope);
    }

    private static FireBed surface(ModelRitualLayout layout) {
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
        Random random = new Random(layout.id().hashCode());
        for (float sx = (float) bounds.minX + .35F; sx < bounds.maxX - .2; sx += spacing) {
            for (float sz = (float) bounds.minZ + .35F; sz < bounds.maxZ - .2; sz += spacing) {
                float x = sx + (random.nextFloat() - .5F) * spacing * .6F;
                float z = sz + (random.nextFloat() - .5F) * spacing * .6F;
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
        Collections.shuffle(points, random);
        // Use the authored fire pivot, including the raised bowls on the two upper tiers.
        float hearth = (float) layout.bones(true).stream().filter(b -> !ModelRitualAnimations.visible(layout, b))
                .mapToDouble(b -> b.y() / 16).findFirst().orElse(.7 + layout.level() * .6);
        return new FireBed(List.copyOf(points), hearth);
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
