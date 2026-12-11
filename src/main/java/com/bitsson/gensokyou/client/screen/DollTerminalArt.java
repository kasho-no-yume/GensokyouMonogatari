package com.bitsson.gensokyou.client.screen;

import com.bitsson.gensokyou.Gensokyou;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** Desktop components prepared by tools/export_doll_terminal_art.py. */
final class DollTerminalArt {
    private record Sprite(ResourceLocation texture, int width, int height, int[] slices) { }
    private final Map<String, Sprite> sprites = new HashMap<>();

    DollTerminalArt(Minecraft minecraft) {
        var manifest = Gensokyou.id("textures/gui/doll_terminal/desktop/manifest.json");
        try (var reader = minecraft.getResourceManager().openAsReader(manifest)) {
            var assets = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("assets");
            for (var entry : assets.entrySet()) {
                var value = entry.getValue().getAsJsonObject();
                JsonArray size = value.getAsJsonArray("size"), insets = value.getAsJsonArray("slices");
                sprites.put(entry.getKey(), new Sprite(Gensokyou.id("textures/gui/doll_terminal/desktop/" + entry.getKey() + ".png"),
                        size.get(0).getAsInt(), size.get(1).getAsInt(), new int[]{
                        insets.get(0).getAsInt(), insets.get(1).getAsInt(), insets.get(2).getAsInt(), insets.get(3).getAsInt()}));
            }
        } catch (IOException | RuntimeException error) {
            throw new IllegalStateException("Cannot load doll terminal art metadata", error);
        }
    }

    void draw(GuiGraphics graphics, String name, int x, int y, int width, int height) {
        if (width <= 0 || height <= 0) return;
        Sprite sprite = sprite(name);
        blend();
        graphics.blit(sprite.texture(), x, y, width, height, 0, 0,
                sprite.width(), sprite.height(), sprite.width(), sprite.height());
        RenderSystem.disableBlend();
    }

    void draw(GuiGraphics graphics, String name, int x, int y) {
        Sprite sprite = sprite(name);
        draw(graphics, name, x, y, sprite.width(), sprite.height());
    }

    void sliced(GuiGraphics graphics, String name, int x, int y, int width, int height) {
        if (width <= 0 || height <= 0) return;
        Sprite sprite = sprite(name);
        int[] caps = sprite.slices();
        if (caps[0] + caps[1] + caps[2] + caps[3] == 0) {
            draw(graphics, name, x, y, width, height);
            return;
        }
        int left = Math.min(caps[0], width / 2), right = Math.min(caps[2], width - left);
        int top = Math.min(caps[1], height / 2), bottom = Math.min(caps[3], height - top);
        int[] sx = {0, caps[0], sprite.width() - caps[2], sprite.width()};
        int[] sy = {0, caps[1], sprite.height() - caps[3], sprite.height()};
        int[] dx = {x, x + left, x + width - right, x + width};
        int[] dy = {y, y + top, y + height - bottom, y + height};
        blend();
        for (int row = 0; row < 3; row++) for (int col = 0; col < 3; col++) {
            if (dx[col + 1] <= dx[col] || dy[row + 1] <= dy[row]) continue;
            graphics.blit(sprite.texture(), dx[col], dy[row], dx[col + 1] - dx[col], dy[row + 1] - dy[row],
                    sx[col], sy[row], sx[col + 1] - sx[col], sy[row + 1] - sy[row], sprite.width(), sprite.height());
        }
        RenderSystem.disableBlend();
    }

    private Sprite sprite(String name) {
        Sprite sprite = sprites.get(name);
        if (sprite == null) throw new IllegalArgumentException("Unknown doll terminal component: " + name);
        return sprite;
    }

    static void blend() {
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
    }
}
