package com.bitsson.gensokyou.client.renderer;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;

/** 仪式的柔光笔刷。完整 UV 画光斑，沿 V=0.5 取截面画连续的火舌和流光。 */
public final class RitualGlow extends RenderStateShard {
    public static ShaderInstance shader;

    public static final RenderType SOFT = layer("gensokyou_ritual_glow");
    // 地面底光单独即时结算，不提前冲刷其他仪式的前景批次。
    static final RenderType BASE = layer("gensokyou_ritual_base");

    private static RenderType layer(String name) {
        return RenderType.create(name, DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 4096, false, false,
                RenderType.CompositeState.builder()
                        .setShaderState(new ShaderStateShard(() -> shader))
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setWriteMaskState(COLOR_WRITE)
                        .setCullState(NO_CULL)
                        .createCompositeState(false));
    }

    /** 两段共享端截面，沿曲线转弯时也没有接缝。每批复用，换 consumer 前结束。 */
    static final class Stroke {
        private final VertexConsumer out;
        private final PoseStack.Pose pose;
        private float lx, ly, lz, rx, ry, rz;
        private int color, alpha;

        Stroke(VertexConsumer out, PoseStack.Pose pose) {
            this.out = out;
            this.pose = pose;
        }

        void section(boolean first, float x, float y, float z, float dx, float dy, float dz, int rgb, int a) {
            if (!first) {
                vertex(lx, ly, lz, 0);
                vertex(rx, ry, rz, 1);
            }
            lx = x - dx; ly = y - dy; lz = z - dz;
            rx = x + dx; ry = y + dy; rz = z + dz;
            color = rgb;
            alpha = a;
            if (!first) {
                vertex(rx, ry, rz, 1);
                vertex(lx, ly, lz, 0);
            }
        }

        private void vertex(float x, float y, float z, float u) {
            FxGeometry.vertex(out, pose, x, y, z, u, .5F, color >> 16 & 255, color >> 8 & 255, color & 255, alpha);
        }
    }

    private RitualGlow() { super("gensokyou_ritual_glow", () -> {}, () -> {}); }
}
