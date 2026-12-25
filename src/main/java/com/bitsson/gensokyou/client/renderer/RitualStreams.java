package com.bitsson.gensokyou.client.renderer;

import com.bitsson.gensokyou.client.VisualPreferences;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.joml.Quaternionfc;

/** 藏阁的蓝青云尾与共鸣塔的紫色灵流。每束只走一小段弧，前端星点领着两道渐细的尾迹。 */
enum RitualStreams {
    VAULT(0x2848D8, 0x22DFFF, 0xCAFFF5),
    RELAY(0x7024DB, 0xD962FF, 0xFFE1FF);

    private final int tail, crest, glint;

    private enum Layer {
        VEIL(1.65F, 1.9F, 128), BAND(.76F, 1, 230), THREAD(.18F, .23F, 230);

        final float radial, vertical;
        final int alpha;

        Layer(float radial, float vertical, int alpha) {
            this.radial = radial;
            this.vertical = vertical;
            this.alpha = alpha;
        }
    }

    private static final Layer[] LAYERS = Layer.values();

    RitualStreams(int tail, int crest, int glint) {
        this.tail = tail;
        this.crest = crest;
        this.glint = glint;
    }

    void render(VertexConsumer out, PoseStack.Pose pose, Quaternionfc camera, double now, float envelope,
                float base, float height, float radius, int tier, boolean distant) {
        var stroke = new RitualGlow.Stroke(out, pose);
        boolean tower = this == RELAY;
        int count = 3 + VisualPreferences.count((tower ? 2 : 1) + tier);
        int steps = distant ? 16 : 32;
        float span = Math.min(.48F, (tower ? 14 : 8) / height);
        float arc = tower ? 3.45F : 2.85F;
        float width = .76F + .13F * tier;
        double clock = now / (145 + height * 3.5);
        for (int i = 0; i < count; i++) {
            float phase = i * 2.399963F;
            float head = (float) ((clock + (double) i / count) % 1) * (1 + span);
            float angle = phase + head * arc / span + (float) ((now * .006) % Mth.TWO_PI);
            // 先画完整底雾，再画实色光带和亮丝。逐段交错会让下一段底雾将亮丝截成虚线。
            for (Layer layer : LAYERS) {
                if (distant && layer == Layer.THREAD) continue;
                for (int j = 0; j <= steps; j++) {
                    float t = j / (float) steps;
                    float h = head - span * (1 - t);
                    float a = angle - arc * (1 - t);
                    float dx = Mth.cos(a), dz = Mth.sin(a);
                    float swell = Mth.sin(t * Mth.PI);
                    float ripple = Mth.sin(a * 2 + phase);
                    float r = radius * (1 + .09F * ripple - h * (tower ? .45F : .21F));
                    float drift = layer == Layer.THREAD ? width * swell * .61F : 0;
                    r += drift * Mth.sin(5 * t + phase);
                    float x = .5F + dx * r, z = .5F + dz * r;
                    float y = base + h * height + width * .32F * ripple + drift * Mth.cos(5 * t + phase);
                    float fade = envelope * Mth.clamp(Math.min(h, 1 - h) * 9, 0, 1);
                    float strength = fade * Math.min(1, t * 1.85F);
                    float half = width * (.08F + swell * (.26F + t * .66F));
                    int color = switch (layer) {
                        case VEIL -> tail;
                        case BAND -> FastColor.ARGB32.lerp(t, tail, crest);
                        case THREAD -> glint;
                    };
                    stroke.section(j == 0, x, y, z, dx * half * layer.radial, half * layer.vertical,
                            dz * half * layer.radial, color, (int) (strength * layer.alpha));
                    if (layer == Layer.BAND && j == steps && fade > .01F) {
                        int red = glint >> 16, green = glint >> 8 & 255, blue = glint & 255;
                        float size = width * (.42F + .09F * ripple);
                        FxGeometry.emitBillboard(out, pose, camera, x, y, z, size, size * .19F,
                                red, green, blue, (int) (fade * 220));
                        FxGeometry.emitBillboard(out, pose, camera, x, y, z, size * .18F, size * 1.3F,
                                red, green, blue, (int) (fade * 245));
                    }
                }
            }
        }
    }
}
