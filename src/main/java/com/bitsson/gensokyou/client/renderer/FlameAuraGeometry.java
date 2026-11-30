package com.bitsson.gensokyou.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;

/** Soft, curved ribbons in the same visual language as the formed ritual core's aura. */
final class FlameAuraGeometry {
    static void emit(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z,
                     float height, float width, float angle, double now, float phase, float alpha) {
        float dx = Mth.cos(angle), dz = Mth.sin(angle);
        for (int segment = 0; segment < 10; segment++) {
            float t0 = segment / 10F, t1 = (segment + 1) / 10F;
            float sway0 = sway(t0, now, phase) * height;
            float sway1 = sway(t1, now, phase) * height;
            float curl0 = t0 * t0 * width * Mth.sin((float) (now * .055 + phase));
            float curl1 = t1 * t1 * width * Mth.sin((float) (now * .055 + phase));
            float w0 = width * (1 - t0) * (1 - .25F * t0);
            float w1 = width * (1 - t1) * (1 - .25F * t1);
            float a0 = alpha * (1 - t0) * (1 - .5F * t0);
            float a1 = alpha * (1 - t1) * (1 - .5F * t1);
            for (int strip = 0; strip < 4; strip++) {
                float l = strip * .5F - 1, r = l + .5F;
                float al = strip == 0 ? 0 : strip == 3 ? .65F : 1;
                float ar = strip == 3 ? 0 : strip == 0 ? .65F : 1;
                vertex(out, pose, x + dx * (sway0 + w0 * l) - dz * curl0, y + t0 * height,
                        z + dz * (sway0 + w0 * l) + dx * curl0, t0, (int) (a0 * al));
                vertex(out, pose, x + dx * (sway0 + w0 * r) - dz * curl0, y + t0 * height,
                        z + dz * (sway0 + w0 * r) + dx * curl0, t0, (int) (a0 * ar));
                vertex(out, pose, x + dx * (sway1 + w1 * r) - dz * curl1, y + t1 * height,
                        z + dz * (sway1 + w1 * r) + dx * curl1, t1, (int) (a1 * ar));
                vertex(out, pose, x + dx * (sway1 + w1 * l) - dz * curl1, y + t1 * height,
                        z + dz * (sway1 + w1 * l) + dx * curl1, t1, (int) (a1 * al));
            }
        }
    }

    private static float sway(float t, double now, float phase) {
        return t * (.13F * Mth.sin((float) (t * 5.5 - now * .13 + phase))
                + .055F * Mth.sin((float) (t * 12 - now * .21 + phase * 1.7)));
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, float t, int alpha) {
        // Golden roots cool through orange into red tips; alpha carries the soft silhouette.
        FxGeometry.vertex(out, pose, x, y, z, .5F, .5F, 255,
                (int) Mth.lerp(t, 176, 45), (int) Mth.lerp(t, 48, 8), alpha);
    }
    private FlameAuraGeometry() {}
}
