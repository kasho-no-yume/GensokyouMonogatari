package com.bitsson.gensokyou.client.renderer;

import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;

/** 同一簇火共用焰根。宽度、卷曲和明暗沿火舌向上传播，焰尖断成渐隐的游丝。 */
enum FlameAuraGeometry {
    HEARTH(0xFFDA60, 0xFF6B17, 0xE12D23),
    FORGE(0xFFE27D, 0xFF841F, 0xEE421C),
    CRYSTAL(0x52FFF0, 0x3885FF, 0xBD53FF);

    private final int root, body, tip;

    FlameAuraGeometry(int root, int body, int tip) {
        this.root = root;
        this.body = body;
        this.tip = tip;
    }

    void emit(RitualGlow.Stroke stroke, float x, float y, float z, float radius, float height,
              int tongues, double now, float seed, float intensity) {
        boolean crystal = this == CRYSTAL;
        int segments = height > 2 ? 16 : 11;
        for (int i = 0; i < tongues; i++) {
            float phase = seed + i * 2.399963F;
            float dx = Mth.cos(phase), dz = Mth.sin(phase);
            float ring = (this == HEARTH ? .52F : .76F) + .18F * Mth.sin(phase * 3.3F);
            float reach = height * (.81F + .19F * Mth.sin(phase * 1.6F));
            float width = radius * (.88F - .22F * ring);
            float flow = (float) ((now * (.17 + .04 * dx)) % Mth.TWO_PI) + phase;
            float curl = (float) ((now * .137) % Mth.TWO_PI) + phase * 1.7F;
            float heat = .5F + .5F * Mth.cos(phase * 2.7F);
            for (int j = 0; j <= segments; j++) {
                float t = j / (float) segments;
                float wave = Mth.sin(7.5F * t - flow);
                float bend = Mth.sin(5.6F * t - curl);
                float billow = .5F + .5F * Mth.sin(12 * t - flow * 2 + bend);
                float distance = radius * (ring * (1 - .64F * t * t) + t * (.28F * bend + .13F * wave));
                float sway = radius * t * (.50F * wave + .18F * bend);
                float neck = 1 - t * (.55F - .45F * wave) * (1.2F - .5F * billow);
                float half = width * (1 - t * t) * (.87F + .22F * bend) * Math.max(.04F, neck);
                float density = (1 - t * t) * (.86F + .14F * billow) * Mth.clamp(neck * 1.45F, 0, 1);
                // 焰根柔入台面，给供物和晶面留出透色空间。
                density *= Math.min(1, (this == FORGE ? 2.65F : 11) * t) * (crystal ? .62F + .38F * t : 1);
                float tint = Mth.clamp(t + .13F * wave - .15F * heat + .08F, 0, 1);
                int color = tint < .38F ? FastColor.ARGB32.lerp(tint / .38F, root, body)
                        : FastColor.ARGB32.lerp((tint - .38F) / .62F, body, tip);
                stroke.section(j == 0, x + dx * distance - dz * sway, y + reach * t,
                        z + dz * distance + dx * sway, -dz * half, 0, dx * half,
                        color, (int) (255 * intensity * density));
            }
        }
    }
}
